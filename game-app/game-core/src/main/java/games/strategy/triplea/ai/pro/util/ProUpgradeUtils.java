package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.ai.pro.data.ProPurchaseOption;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.PlacementLimits;
import games.strategy.triplea.delegate.SupplyPaths;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Which upgrades (e.g. Global War 1936 rule 8.4: bought, then used in the place step to turn a unit
 * into another type where it stands) the AI buys with PUs left over.
 *
 * <p>Upgrades of units come first, those adding the most defence per PU first (militia to infantry
 * before infantry to motorized infantry), as many as there are units to upgrade. Factory upgrades
 * come after them; other facilities (ports, dockyards, shipyards) are not upgraded.
 */
public final class ProUpgradeUtils {
  private ProUpgradeUtils() {}

  /** The upgrades of units among {@code options}, in the order to buy them. */
  public static List<ProPurchaseOption> unitUpgrades(
      final List<ProPurchaseOption> options, final GamePlayer player) {
    return options.stream()
        .filter(o -> isUsable(o) && !target(o).getUnitAttachment().isInfrastructure())
        .sorted(
            Comparator.comparingDouble((ProPurchaseOption o) -> -defenceGainPerPu(o, player))
                .thenComparing(o -> o.getUnitType().getName()))
        .toList();
  }

  /** The upgrades of factories among {@code options}, cheapest first. */
  public static List<ProPurchaseOption> factoryUpgrades(final List<ProPurchaseOption> options) {
    return options.stream()
        .filter(
            o ->
                isUsable(o)
                    && target(o).getUnitAttachment().isInfrastructure()
                    && target(o).getUnitAttachment().canProduceUnits())
        .sorted(
            Comparator.comparingInt(ProPurchaseOption::getCost)
                .thenComparing(o -> o.getUnitType().getName()))
        .toList();
  }

  /**
   * How many more upgrades of type {@code token} {@code player} could use now: one per unit there
   * is to upgrade in a land territory matching {@code where} and in its Supply Paths (when the game
   * has them, e.g. Global War 1936 rule 12.3), at most its limit per turn, less those it already
   * holds.
   */
  public static int wanted(
      final GameData data,
      final GamePlayer player,
      final UnitType token,
      final Predicate<Territory> where) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    final SupplyPaths.Supply supply = SupplyPaths.inUse(data) ? SupplyPaths.of(data, player) : null;
    int sources = 0;
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isWater() && where.test(t) && (supply == null || supply.reaches(t))) {
        sources +=
            PlacementLimits.upgradeSources(token, t, player, t.getUnits(), !tracker.wasConquered(t))
                .size();
      }
    }
    final int held = player.getUnitCollection().countMatches(Matches.unitIsOfType(token));
    int wanted = sources - held;
    final int perTurn = token.getUnitAttachment().getMaxBuiltPerTurn();
    if (perTurn >= 0) {
      wanted = Math.min(wanted, perTurn - held);
    }
    return Math.max(0, wanted);
  }

  private static boolean isUsable(final ProPurchaseOption o) {
    return o.getQuantity() == 1 && o.getCost() > 0 && target(o) != null;
  }

  private static UnitType target(final ProPurchaseOption o) {
    return o.getUnitType().getUnitAttachment().getUpgradesTo();
  }

  /** How much defence an upgrade adds per PU it costs (a little more the cheaper it is). */
  private static double defenceGainPerPu(final ProPurchaseOption o, final GamePlayer player) {
    final UnitAttachment token = o.getUnitType().getUnitAttachment();
    final int to = target(o).getUnitAttachment().getDefense(player);
    final int from =
        token.getUpgradesFrom().stream()
            .mapToInt(type -> type.getUnitAttachment().getDefense(player))
            .min()
            .orElse(to);
    return (Math.max(to - from, 0) + 0.001) / o.getCost();
  }
}
