package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.StrategicRail;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;

/**
 * Strategic Rail Movement ({@link StrategicRail}) for the AI. At the start of non-combat movement,
 * before the moves are planned, idle land units far from the enemy go by rail to the player's land
 * zones on the front that most need defenders, within the turn's capacity. The planner then moves
 * the rest with the railed units already in place.
 */
@UtilityClass
public final class ProStrategicRail {

  /** Land zones at least this many land steps from an enemy's are behind the front. */
  static final int REAR = 3;

  /** Makes the rail moves; returns whether any unit moved. */
  public static boolean move(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    if (!StrategicRail.inUse(data)) {
      return false;
    }
    final Map<Territory, Integer> distance = enemyDistances(data, player);
    final Map<Territory, Integer> need = frontNeeds(data, player, distance);
    if (need.isEmpty()) {
      return false;
    }
    final Map<Unit, Territory> idle = idleRearUnits(data, player, distance);
    boolean moved = false;
    while (!need.isEmpty() && !idle.isEmpty()) {
      final Territory target =
          need.entrySet().stream()
              .max(
                  Map.Entry.<Territory, Integer>comparingByValue()
                      .thenComparingInt(e -> production(e.getKey())))
              .orElseThrow()
              .getKey();
      final List<Unit> nearest = new ArrayList<>(idle.keySet());
      nearest.sort(
          Comparator.comparingInt(
              u -> {
                final int d = data.getMap().getDistance(idle.get(u), target);
                return d < 0 ? Integer.MAX_VALUE : d;
              }));
      boolean railed = false;
      for (final Unit u : nearest) {
        final Optional<Route> route =
            StrategicRail.route(
                data, player, List.of(u), idle.get(u), target, moveDel.getMovesMade());
        if (route.isEmpty()) {
          continue;
        }
        final Optional<String> error =
            moveDel.performMove(new MoveDescription(List.of(u), route.get()));
        if (error.isPresent()) {
          ProLogger.warn("Could not move " + u + " by rail over " + route.get() + ": " + error);
          continue;
        }
        ProLogger.info("Moved " + u + " by rail over " + route.get());
        idle.remove(u);
        need.merge(target, -1, Integer::sum);
        if (need.get(target) <= 0) {
          need.remove(target);
        }
        railed = true;
        moved = true;
        break;
      }
      if (!railed) {
        need.remove(target);
      }
    }
    return moved;
  }

  static Predicate<Unit> fighting() {
    return Matches.unitIsLand().and(Matches.unitIsNotInfrastructure());
  }

  /** Land steps from each land zone to the nearest land zone of a player at war with us. */
  static Map<Territory, Integer> enemyDistances(final GameData data, final GamePlayer player) {
    final Map<Territory, Integer> out = new HashMap<>();
    final Deque<Territory> queue = new ArrayDeque<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isWater() && player.isAtWar(t.getOwner())) {
        out.put(t, 0);
        queue.add(t);
      }
    }
    while (!queue.isEmpty()) {
      final Territory t = queue.poll();
      for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
        if (!out.containsKey(n) && !Matches.territoryIsImpassable().test(n)) {
          out.put(n, out.get(t) + 1);
          queue.add(n);
        }
      }
    }
    return out;
  }

  /**
   * The player's land zones beside an enemy's, and how many more defenders each needs: the enemy
   * land units beside it, less the allied land units in it.
   */
  static Map<Territory, Integer> frontNeeds(
      final GameData data, final GamePlayer player, final Map<Territory, Integer> distance) {
    final Map<Territory, Integer> out = new LinkedHashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() || !t.isOwnedBy(player) || distance.getOrDefault(t, -1) != 1) {
        continue;
      }
      int enemies = 0;
      for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
        if (distance.getOrDefault(n, -1) == 0) {
          enemies += n.getUnitCollection().countMatches(Matches.enemyUnit(player).and(fighting()));
        }
      }
      final int defenders =
          t.getUnitCollection().countMatches(Matches.alliedUnit(player).and(fighting()));
      if (enemies > defenders) {
        out.put(t, enemies - defenders);
      }
    }
    return out;
  }

  /**
   * The player's land units that may move by rail, in land zones behind the front; a zone with a
   * capital or a factory keeps one.
   */
  private static Map<Unit, Territory> idleRearUnits(
      final GameData data, final GamePlayer player, final Map<Territory, Integer> distance) {
    final Map<Unit, Territory> out = new LinkedHashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      final int d = distance.getOrDefault(t, Integer.MAX_VALUE);
      if (t.isWater() || !t.isOwnedBy(player) || d < REAR) {
        continue;
      }
      final List<Unit> units =
          t.getMatches(
              fighting()
                  .and(Matches.unitIsOwnedBy(player))
                  .and(u -> StrategicRail.canMoveByRail(u, player)));
      units.stream().skip(keepsOne(t) ? 1 : 0).forEach(u -> out.put(u, t));
    }
    return out;
  }

  /** A zone with a capital or a factory keeps one defender. */
  static boolean keepsOne(final Territory t) {
    return t.getUnitCollection().anyMatch(Matches.unitCanProduceUnits())
        || TerritoryAttachment.get(t).map(ta -> ta.getCapital() != null).orElse(false);
  }

  static int production(final Territory t) {
    return TerritoryAttachment.get(t).map(TerritoryAttachment::getProduction).orElse(0);
  }
}
