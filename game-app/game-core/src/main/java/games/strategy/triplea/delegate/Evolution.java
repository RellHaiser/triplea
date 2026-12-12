package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.ProductionFrontier;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Minor Powers that evolve to Major Powers (e.g. Global War 1936 rule 14.3.1, KMT and CCP), on with
 * the property "Evolution To Major Power":
 *
 * <ul>
 *   <li>A player with PlayerAttachment evolvesAt evolves as soon as the IPP values of the land
 *       zones it possesses add up to that much: checked at the start and end of every step, and at
 *       the end of every Combat Phase after the nations attacked have Aligned.
 *   <li>It chooses a Capital among those land zones (none that is another player's Capital) and
 *       gets a factory there at no cost: evolutionFactories, a larger one in a city.
 *   <li>It is a Major Power from then on (PlayerAttachment majorPower, with alignsInAlliance and
 *       navalSupply): it Aligns in its alliance, sends Lend-lease and so on. It buys from its
 *       evolutionFrontier, and its movement is no longer restricted (RulesAttachment
 *       movementRestrictionTerritories).
 *   <li>Decentralized Production (PlayerAttachment decentralizedProduction) ends, but not for the
 *       rest of a Player Turn of its own in which it evolved (evolvedInOwnTurn).
 *   <li>Treaties that end with a Major Power (RelationshipTypeAttachment endsWithMajorPower, the
 *       Chinese Truce) end: see {@link Treaties#majorPowerEvolved}.
 * </ul>
 */
@UtilityClass
public final class Evolution {

  public static boolean inUse(final GameState data) {
    return Properties.getEvolution(data.getProperties());
  }

  /** Whether {@code player} may still evolve. */
  private static boolean evolves(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.getEvolvesAt() > 0 && !pa.isMajorPower();
  }

  /** The IPP values of the land zones {@code player} possesses. */
  public static int ipp(final GameState data, final GamePlayer player) {
    return data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && t.isOwnedBy(player))
        .mapToInt(TerritoryAttachment::getProduction)
        .sum();
  }

  /** Whether {@code player} has evolved to a Major Power during the game. */
  public static boolean hasEvolved(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.getEvolvesAt() > 0 && pa.isMajorPower();
  }

  /**
   * Whether {@code player} has Decentralized Production now: until it evolves, and for the rest of
   * a Player Turn of its own in which it evolved.
   */
  public static boolean decentralized(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || pa.getDecentralizedProduction().isEmpty()) {
      return false;
    }
    if (!pa.isMajorPower()) {
      return true;
    }
    final GameStep step = data.getSequence().getStep();
    return pa.getEvolvedInOwnTurn() == data.getSequence().getRound()
        && step != null
        && player.equals(step.getPlayerId());
  }

  /** Evolves the players that have reached their evolvesAt. */
  public static void update(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    if (!inUse(data)) {
      return;
    }
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      if (!evolves(p) || Eliminations.isEliminated(data, p)) {
        continue;
      }
      final int ipp = ipp(data, p);
      if (ipp >= PlayerAttachment.get(p).getEvolvesAt()) {
        evolve(bridge, p, ipp);
      }
    }
  }

  /** The land zones {@code player} may choose as its Capital. */
  public static List<Territory> capitalOptions(final GameState data, final GamePlayer player) {
    return data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && t.isOwnedBy(player))
        .filter(t -> TerritoryAttachment.get(t).map(ta -> !ta.isCapital()).orElse(true))
        .sorted(
            Comparator.comparingInt((Territory t) -> -TerritoryAttachment.getProduction(t))
                .thenComparing(Territory::getName))
        .toList();
  }

  /** The factory type {@code player} gets in {@code capital}, if any. */
  public static Optional<UnitType> factory(
      final GameState data, final GamePlayer player, final Territory capital) {
    final List<String> spec = PlayerAttachment.get(player).getEvolutionFactories();
    if (spec.isEmpty()) {
      return Optional.empty();
    }
    final boolean special =
        spec.size() >= 2
            && TerritoryAttachment.get(capital)
                .map(
                    ta ->
                        ta.getTerritoryEffect().stream()
                            .anyMatch(e -> e.getName().equals(spec.get(1))))
                .orElse(false);
    final String name = special || spec.size() < 3 ? spec.get(0) : spec.get(2);
    return Optional.ofNullable(data.getUnitTypeList().getUnitType(name).orElse(null));
  }

  private static void evolve(final IDelegateBridge bridge, final GamePlayer player, final int ipp) {
    final GameData data = bridge.getData();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final List<Territory> options = capitalOptions(data, player);
    bridge
        .getHistoryWriter()
        .startEvent(
            name(player) + "'s land zones are worth " + ipp + " IPP: it evolves to a Major Power");
    final CompositeChange change = new CompositeChange();
    @Nullable Territory capital = null;
    if (!options.isEmpty()) {
      final Player remote = bridge.getRemotePlayer(player);
      final Territory chosen =
          remote == null
              ? null
              : remote.chooseCivilWarZone(
                  player,
                  CivilWarChoice.CAPITAL,
                  name(player) + " evolves to a Major Power. Which land zone becomes its Capital?",
                  options);
      capital = chosen != null && options.contains(chosen) ? chosen : options.get(0);
      final TerritoryAttachment ta = TerritoryAttachment.get(capital).orElse(null);
      if (ta != null) {
        change.add(ChangeFactory.attachmentPropertyChange(ta, player.getName(), "capital"));
      }
    }
    change.add(ChangeFactory.attachmentPropertyChange(pa, true, "majorPower"));
    if (pa.getRetainCapitalProduceNumber() < 1) {
      // "May collect income without a Capital while a Minor Power."
      change.add(ChangeFactory.attachmentPropertyChange(pa, 1, "retainCapitalProduceNumber"));
    }
    change.add(ChangeFactory.attachmentPropertyChange(pa, true, "alignsInAlliance"));
    if (SupplyPaths.inUse(data)) {
      change.add(ChangeFactory.attachmentPropertyChange(pa, true, "navalSupply"));
    }
    final GameStep step = data.getSequence().getStep();
    if (step != null && player.equals(step.getPlayerId())) {
      change.add(
          ChangeFactory.attachmentPropertyChange(
              pa, data.getSequence().getRound(), "evolvedInOwnTurn"));
    }
    final String frontierName = pa.getEvolutionFrontier();
    if (frontierName != null) {
      final ProductionFrontier frontier =
          data.getProductionFrontierList().getProductionFrontier(frontierName);
      if (frontier != null) {
        change.add(ChangeFactory.changeProductionFrontier(player, frontier));
      }
    }
    final RulesAttachment ra = player.getRulesAttachment();
    if (ra != null && ra.getMovementRestrictionTerritories() != null) {
      change.add(ChangeFactory.attachmentPropertyReset(ra, "movementRestrictionTerritories"));
    }
    List<Unit> factory = List.of();
    if (capital != null && !capital.anyUnitsMatch(Matches.unitCanProduceUnits())) {
      factory =
          factory(data, player, capital).map(type -> type.create(1, player)).orElse(List.of());
      if (!factory.isEmpty()) {
        change.add(ChangeFactory.addUnits(capital, factory));
      }
    }
    bridge.addChange(change);
    if (capital != null) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              "Its Capital is "
                  + capital.getName()
                  + (factory.isEmpty()
                      ? ""
                      : ", with a free " + MyFormatter.unitsToTextNoOwner(factory)),
              capital);
    }
    Treaties.majorPowerEvolved(bridge, player);
  }

  private static String name(final GamePlayer player) {
    return player.getName().replace('_', ' ');
  }
}
