package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.ProData;
import games.strategy.triplea.ai.pro.data.ProBattleResult;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.NarrowCrossings;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Narrow crossings ({@link NarrowCrossings}) for the AI.
 *
 * <ul>
 *   <li>Combat movement, after the planned attacks: units that may assault across a crossing
 *       (Marines) attack the territory across when the battle calculator gives them a good chance
 *       on their own, unless their own territory is on a front that needs them; one takes an empty
 *       territory.
 *   <li>Non-combat movement, before the moves are planned: unmoved units that may cross go across
 *       to a territory of the player's on a front that needs defenders, from a territory that does
 *       not; a territory with a capital or a factory, or one with no land route to an enemy, keeps
 *       one.
 * </ul>
 *
 * <p>The AI's threat estimates do not yet count attacks across narrow crossings.
 */
@UtilityClass
public final class ProNarrowCrossing {

  /** The battle calculator's win chance an attack across needs. */
  private static final double WIN = 70;

  /** Attacks across narrow crossings; returns whether any unit moved. */
  public static boolean attack(
      final ProData proData,
      final ProOddsCalculator calc,
      final GameData data,
      final GamePlayer player,
      final IMoveDelegate moveDel) {
    if (!NarrowCrossings.inUse(data)) {
      return false;
    }
    final Map<Territory, Integer> distance = ProStrategicRail.enemyDistances(data, player);
    final Map<Territory, Integer> need = ProStrategicRail.frontNeeds(data, player, distance);
    boolean moved = false;
    for (final NarrowCrossings.Crossing c : bothWays(data)) {
      final Territory to = c.to();
      if (need.containsKey(c.from())
          || !data.getRelationshipTracker().isAtWar(player, to.getOwner())
          || to.anyUnitsMatch(u -> u.getUnitAttachment().getCoastalDefenseShots() > 0)
          || !NarrowCrossings.blockers(data, c, player).isEmpty()) {
        continue;
      }
      final int left = NarrowCrossings.left(data, c, moveDel.getMovesMade());
      final List<Unit> ready = ready(c, player, true);
      if (left < 1 || ready.isEmpty()) {
        continue;
      }
      final List<Unit> attackers = ready.subList(0, Math.min(left, ready.size()));
      final List<Unit> defenders = to.getMatches(Matches.enemyUnit(player));
      if (defenders.stream().anyMatch(Matches.unitIsNotInfrastructure())) {
        final ProBattleResult result =
            calc.calculateBattleResults(proData, to, attackers, defenders, Set.of());
        if (result.getWinPercentage() < WIN || result.getTuvSwing() <= 0) {
          continue;
        }
      }
      final List<Unit> going =
          defenders.stream().anyMatch(Matches.unitIsNotInfrastructure())
              ? attackers
              : attackers.subList(0, 1);
      if (perform(moveDel, c, going)) {
        moved = true;
      }
    }
    return moved;
  }

  /** Non-combat moves across narrow crossings; returns whether any unit moved. */
  public static boolean move(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    if (!NarrowCrossings.inUse(data)) {
      return false;
    }
    final Map<Territory, Integer> distance = ProStrategicRail.enemyDistances(data, player);
    final Map<Territory, Integer> need = ProStrategicRail.frontNeeds(data, player, distance);
    if (need.isEmpty()) {
      return false;
    }
    boolean moved = false;
    for (final NarrowCrossings.Crossing c : bothWays(data)) {
      final int wanted = need.getOrDefault(c.to(), 0);
      if (wanted < 1 || need.containsKey(c.from())) {
        continue;
      }
      final List<Unit> ready = ready(c, player, false);
      final boolean keepsOne =
          ProStrategicRail.keepsOne(c.from()) || !distance.containsKey(c.from());
      final int count =
          Math.min(
              Math.min(wanted, NarrowCrossings.left(data, c, moveDel.getMovesMade())),
              ready.size() - (keepsOne ? 1 : 0));
      if (count < 1) {
        continue;
      }
      if (perform(moveDel, c, ready.subList(0, count))) {
        need.merge(c.to(), -count, Integer::sum);
        if (need.get(c.to()) <= 0) {
          need.remove(c.to());
        }
        moved = true;
      }
    }
    return moved;
  }

  private static List<NarrowCrossings.Crossing> bothWays(final GameData data) {
    final List<NarrowCrossings.Crossing> out = new ArrayList<>();
    for (final NarrowCrossings.Crossing c : NarrowCrossings.all(data)) {
      out.add(c);
      out.add(c.reversed());
    }
    return out;
  }

  /** The player's units in the crossing's first territory that may cross it now, weakest first. */
  private static List<Unit> ready(
      final NarrowCrossings.Crossing c, final GamePlayer player, final boolean combat) {
    final List<Unit> out =
        new ArrayList<>(
            c.from()
                .getMatches(
                    u ->
                        u.isOwnedBy(player)
                            && NarrowCrossings.canCross(u, combat)
                            && u.getAlreadyMoved().signum() == 0
                            && u.hasMovementLeft()
                            && u.getTransportedBy() == null));
    out.sort(
        (a, b) ->
            Integer.compare(
                a.getUnitAttachment().getDefense(player),
                b.getUnitAttachment().getDefense(player)));
    return out;
  }

  private static boolean perform(
      final IMoveDelegate moveDel, final NarrowCrossings.Crossing c, final List<Unit> units) {
    final Optional<String> error =
        moveDel.performMove(new MoveDescription(List.copyOf(units), NarrowCrossings.route(c)));
    if (error.isPresent()) {
      ProLogger.warn(
          "Could not cross from " + c.from() + " to " + c.to() + " with " + units + ": " + error);
      return false;
    }
    ProLogger.info("Crossed the narrow crossing from " + c.from() + " to " + c.to() + ": " + units);
    return true;
  }
}
