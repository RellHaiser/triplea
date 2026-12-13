package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.FactoryMoves;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.data.FactoryMoveOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The AI and a nation's own facilities in danger (Global War 1936 rule 15.3, the USSR's Factory
 * Movement and Scorched Earth). A land zone is in danger when the attack of the Enemy land units
 * that can reach it (within their movement over land) is greater than the defense of the nation's
 * and its allies' land units there.
 *
 * <ul>
 *   <li>Factory Movement: a factory in danger moves to the zone out of danger farthest from Enemy
 *       land units, fewest Strategic Rail Moves first.
 *   <li>Scorched Earth: the facilities in a zone in danger twice over (Enemy attack more than twice
 *       the defense), except factories it can still move away this Player Turn.
 * </ul>
 */
public final class ProFactoryMoves {

  private ProFactoryMoves() {}

  /** The factory move the AI makes now, or null. */
  public static @Nullable FactoryMoveOption chooseFactoryMove(
      final GamePlayer nation, final List<FactoryMoveOption> options) {
    if (options.isEmpty()) {
      return null;
    }
    final GameData data = nation.getData();
    final Map<Territory, Integer> distance = enemyDistance(data, nation);
    for (final FactoryMoveOption first : options) {
      if (enemyAttack(data, nation, first.getFrom()) <= defense(data, nation, first.getFrom())) {
        continue;
      }
      final FactoryMoveOption best =
          options.stream()
              .filter(o -> o.getFactory().equals(first.getFactory()))
              .filter(o -> enemyAttack(data, nation, o.getTo()) == 0)
              .max(
                  Comparator.<FactoryMoveOption>comparingInt(
                          o -> distance.getOrDefault(o.getTo(), Integer.MAX_VALUE / 2))
                      .thenComparingInt(o -> -o.getRailMoves())
                      .thenComparing(o -> o.getTo().getName(), Comparator.reverseOrder()))
              .orElse(null);
      if (best != null) {
        ProLogger.info(nation.getName() + " moves a factory out of danger: " + best);
        return best;
      }
    }
    return null;
  }

  /** The facilities the AI destroys now, of {@code candidates}. */
  public static Collection<Unit> chooseFacilitiesToDestroy(
      final GamePlayer nation, final Map<Territory, List<Unit>> candidates) {
    final GameData data = nation.getData();
    final Set<Unit> movable = new HashSet<>();
    FactoryMoves.options(data, nation).forEach(o -> movable.add(o.getFactory()));
    final List<Unit> out = new ArrayList<>();
    for (final Map.Entry<Territory, List<Unit>> e : candidates.entrySet()) {
      final Territory t = e.getKey();
      if (enemyAttack(data, nation, t) <= 2 * defense(data, nation, t)) {
        continue;
      }
      for (final Unit u : e.getValue()) {
        if (!movable.contains(u)) {
          out.add(u);
        }
      }
    }
    if (!out.isEmpty()) {
      ProLogger.info(nation.getName() + " destroys its facilities in danger: " + out);
    }
    return out;
  }

  /** The attack of the Enemy land units that can reach {@code zone} over land. */
  static int enemyAttack(final GameData data, final GamePlayer nation, final Territory zone) {
    int attack = 0;
    final Map<Territory, Integer> steps = landSteps(data, zone, 3);
    for (final Map.Entry<Territory, Integer> e : steps.entrySet()) {
      for (final Unit u : e.getKey().getUnits()) {
        if (Matches.unitIsLand().test(u)
            && Matches.unitIsNotInfrastructure().test(u)
            && data.getRelationshipTracker().isAtWar(nation, u.getOwner())
            && u.getUnitAttachment().getMovement(u.getOwner()) >= e.getValue()) {
          attack += u.getUnitAttachment().getAttack(u.getOwner());
        }
      }
    }
    return attack;
  }

  /** The defense of the nation's and its allies' land units in {@code zone}. */
  static int defense(final GameData data, final GamePlayer nation, final Territory zone) {
    int defense = 0;
    for (final Unit u : zone.getUnits()) {
      if (Matches.unitIsLand().test(u)
          && Matches.unitIsNotInfrastructure().test(u)
          && Matches.isUnitAllied(nation).test(u)) {
        defense += u.getUnitAttachment().getDefense(u.getOwner());
      }
    }
    return defense;
  }

  /** The land zones within {@code n} steps over land of {@code zone}, with their distance. */
  private static Map<Territory, Integer> landSteps(
      final GameData data, final Territory zone, final int n) {
    final Map<Territory, Integer> out = new HashMap<>();
    out.put(zone, 0);
    List<Territory> frontier = List.of(zone);
    for (int step = 1; step <= n; step++) {
      final List<Territory> next = new ArrayList<>();
      for (final Territory t : frontier) {
        for (final Territory nb : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
          if (!out.containsKey(nb)) {
            out.put(nb, step);
            next.add(nb);
          }
        }
      }
      frontier = next;
    }
    return out;
  }

  /** Each land zone's distance over land from the nearest Enemy land unit. */
  private static Map<Territory, Integer> enemyDistance(
      final GameData data, final GamePlayer nation) {
    final Map<Territory, Integer> out = new HashMap<>();
    List<Territory> frontier = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isWater()
          && t.anyUnitsMatch(
              Matches.unitIsLand()
                  .and(Matches.unitIsNotInfrastructure())
                  .and(u -> data.getRelationshipTracker().isAtWar(nation, u.getOwner())))) {
        out.put(t, 0);
        frontier.add(t);
      }
    }
    for (int step = 1; !frontier.isEmpty(); step++) {
      final List<Territory> next = new ArrayList<>();
      for (final Territory t : frontier) {
        for (final Territory nb : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
          if (!out.containsKey(nb)) {
            out.put(nb, step);
            next.add(nb);
          }
        }
      }
      frontier = next;
    }
    return out;
  }
}
