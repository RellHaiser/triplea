package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.ICondition;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.ui.ObjectiveDummyDelegateBridge;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Units a player places without a factory by a right of its own, not of the unit type (e.g. Global
 * War 1936 rules 1.12, 15.2, 15.7):
 *
 * <ul>
 *   <li>Decentralized Production (PlayerAttachment decentralizedProduction): these types in any
 *       land zone of its Home Country held since the start of the Player Turn, while {@link
 *       Evolution#decentralized}. Types placed without a factory anyway keep their own limits.
 *   <li>Comintern Brothers (railroadProduction, railroadProductionWith): these types in a land zone
 *       it possesses that a railroad joins to a land zone of railroadProductionWith.
 *   <li>Roads (roadProduction): these types in a land zone it possesses while a condition holds
 *       (the Burma Road open: Artillery and Anti-aircraft Artillery in Yunnan).
 * </ul>
 *
 * <p>The types of the last two may be bought only while there is such a land zone, or the player
 * has a factory. Roads also join land zones for Lend-lease (PlayerAttachment supplyRoads; {@link
 * #openRoads}). APPROX: railroads are not damaged (they come with strategic bombing).
 */
@UtilityClass
public final class SpecialProduction {

  /** Whether {@code player} places {@code type} by Decentralized Production now. */
  public static boolean decentralized(final GamePlayer player, final UnitType type) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null
        && pa.getDecentralizedProduction().contains(type.getName())
        && Evolution.decentralized(player.getData(), player);
  }

  /** The land zones where {@code player} may place {@code type} by a railroad or a road now. */
  public static Set<Territory> sites(final GamePlayer player, final UnitType type) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null) {
      return Set.of();
    }
    final GameData data = player.getData();
    final Set<Territory> out = new LinkedHashSet<>();
    if (pa.getRailroadProduction().contains(type.getName())) {
      final GamePlayer with =
          pa.getRailroadProductionWith() == null
              ? null
              : data.getPlayerList().getPlayerId(pa.getRailroadProductionWith());
      if (with != null) {
        for (final Territory t : data.getMap().getTerritoriesOwnedBy(player)) {
          if (!t.isWater()
              && TerritoryAttachment.get(t)
                  .map(ta -> ta.getRailroads().stream().anyMatch(n -> n.isOwnedBy(with)))
                  .orElse(false)) {
            out.add(t);
          }
        }
      }
    }
    for (final String road : pa.getRoadProduction()) {
      final String[] s = road.split(":");
      if (s.length < 3 || !List.of(s).subList(2, s.length).contains(type.getName())) {
        continue;
      }
      final Territory t = data.getMap().getTerritoryOrNull(s[0]);
      if (t != null && t.isOwnedBy(player) && holds(data, player, s[1])) {
        out.add(t);
      }
    }
    return out;
  }

  /** Whether {@code player} places {@code type} without a factory somewhere now. */
  public static boolean placedWithoutFactory(final GamePlayer player, final UnitType type) {
    return decentralized(player, type) || !sites(player, type).isEmpty();
  }

  /**
   * Whether {@code player} may place {@code type} in {@code to} without a factory by its rights.
   */
  public static boolean placedWithoutFactory(
      final GamePlayer player, final UnitType type, final Territory to) {
    return !to.isWater()
        && ((decentralized(player, type) && PlayerAttachment.isHomeCountry(player, to))
            || sites(player, type).contains(to));
  }

  /**
   * How many {@code type} {@code player} may place in {@code to} by its rights: none or no limit.
   */
  public static int capacity(
      final GamePlayer player,
      final UnitType type,
      final Territory to,
      final boolean heldSinceTurnStart) {
    if (to.isWater() || !to.isOwnedBy(player)) {
      return 0;
    }
    if (decentralized(player, type)
        && heldSinceTurnStart
        && PlayerAttachment.isHomeCountry(player, to)) {
      return Integer.MAX_VALUE;
    }
    return sites(player, type).contains(to) ? Integer.MAX_VALUE : 0;
  }

  /** Why {@code player} may not buy {@code type} now, if it may not. */
  public static Optional<String> purchaseError(final GamePlayer player, final UnitType type) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null) {
      return Optional.empty();
    }
    final boolean restricted =
        pa.getRailroadProduction().contains(type.getName())
            || pa.getRoadProduction().stream()
                .map(r -> List.of(r.split(":")))
                .anyMatch(s -> s.size() >= 3 && s.subList(2, s.size()).contains(type.getName()));
    if (!restricted
        || !sites(player, type).isEmpty()
        || player.getData().getMap().getTerritories().stream()
            .anyMatch(Matches.territoryHasOwnedIsFactoryOrCanProduceUnits(player))) {
      return Optional.empty();
    }
    return Optional.of(
        player.getName().replace('_', ' ')
            + " has no factory and no land zone where it may place "
            + type.getName());
  }

  /**
   * The roads open now for Lend-lease Supply Paths (rule 1.12), from each land zone to those it
   * joins.
   */
  public static Map<Territory, Set<Territory>> openRoads(final GameData data) {
    final Map<Territory, Set<Territory>> out = new HashMap<>();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa == null) {
        continue;
      }
      for (final String road : pa.getSupplyRoads()) {
        final String[] s = road.split(":");
        if (s.length != 3) {
          continue;
        }
        final Territory a = data.getMap().getTerritoryOrNull(s[0]);
        final Territory b = data.getMap().getTerritoryOrNull(s[1]);
        if (a != null && b != null && holds(data, p, s[2])) {
          out.computeIfAbsent(a, k -> new HashSet<>()).add(b);
          out.computeIfAbsent(b, k -> new HashSet<>()).add(a);
        }
      }
    }
    return out;
  }

  /** Whether {@code player}'s condition {@code name} holds now. */
  static boolean holds(final GameData data, final GamePlayer player, final String name) {
    if (!(player.getAttachment(name) instanceof RulesAttachment ra)) {
      return false;
    }
    final Map<ICondition, Boolean> tested =
        RulesAttachment.testAllConditionsRecursive(
            RulesAttachment.getAllConditionsRecursive(new HashSet<>(List.of(ra)), null),
            null,
            new ObjectiveDummyDelegateBridge(data));
    return Boolean.TRUE.equals(tested.get(ra));
  }
}
