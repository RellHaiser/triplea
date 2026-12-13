package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.delegate.Abilities.Ability;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Land zones outside a nation's Home Country that count as Home Country for some purposes (e.g.
 * Global War 1936 rule 15.5, Great Britain's Canadian Industrial Capacity: "Great Britain may
 * receive Lend-lease from USA in Canada. Great Britain may build Major Dockyards and Major
 * Shipyards as well as Medium and Major Factories in Canada").
 *
 * <p>Abilities ({@link Abilities}) of kind:
 *
 * <ul>
 *   <li>"lendLeaseAlso": Lend-lease from {@code from} to the nation may also be delivered to {@code
 *       zones} (rule 12.4: it stops in the first of these or of its Home Country reached).
 *   <li>"buildAlso": the nation may also place {@code units}, which may otherwise be placed only in
 *       its Home Country (UnitAttachment homeCountryPlacement "inside"), in {@code zones}.
 * </ul>
 */
@UtilityClass
public final class HomeCountryAlso {
  static final String LEND_LEASE = "lendLeaseAlso";
  static final String BUILD = "buildAlso";

  /** The land zones besides its Home Country where {@code recipient} receives {@code sender}'s. */
  public static Set<Territory> lendLeaseZones(
      final GameState data, final GamePlayer sender, final GamePlayer recipient) {
    final Set<Territory> out = new LinkedHashSet<>();
    for (final Ability a : Abilities.of(recipient, LEND_LEASE)) {
      if (sender.getName().equals(a.get("from"))) {
        a.list("zones").stream()
            .map(n -> data.getMap().getTerritoryOrNull(n))
            .filter(Objects::nonNull)
            .forEach(out::add);
      }
    }
    return out;
  }

  /** Whether {@code player} may place {@code type}, a Home Country unit, in {@code zone}. */
  public static boolean buildAllowed(
      final GamePlayer player, final UnitType type, final Territory zone) {
    return Abilities.of(player, BUILD).stream()
        .anyMatch(
            a ->
                a.list("units").contains(type.getName())
                    && a.list("zones").contains(zone.getName()));
  }
}
