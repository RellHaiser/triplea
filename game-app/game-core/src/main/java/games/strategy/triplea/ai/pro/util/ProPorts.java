package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.AllianceTracker;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.ProData;
import games.strategy.triplea.ai.pro.data.ProBattleResult;
import games.strategy.triplea.ai.pro.data.ProTerritory;
import games.strategy.triplea.ai.pro.data.ProTerritoryManager;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.ShipRepairs;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.CollectionUtils;

/**
 * Ships in port ({@link InPort}) for the AI. Its ships leave port at the start of combat movement,
 * before the moves are planned, so that the plans see them at sea; those shut in by enemy ships
 * break out when they would win. After non-combat movement, ships in a sea zone the enemy would win
 * go in port, where the land zone looks safe.
 */
@UtilityClass
public final class ProPorts {

  /** The least chance of winning for ships to break out of port. */
  private static final double BREAK_OUT = 80;

  /** The enemy's chance of winning a sea battle from which ships go in port. */
  private static final double THREATENED = 40;

  /** The enemy's chance of taking a land zone up to which ships go in port there. */
  private static final double SAFE = 20;

  /**
   * Ships in port, other than those kept there for repairs, leave for a sea zone without enemies;
   * returns whether any did.
   */
  public static boolean leave(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    if (!InPort.inUse(data)) {
      return false;
    }
    boolean left = false;
    for (final Territory land : data.getMap().getTerritories()) {
      for (final Map.Entry<Unit, List<Unit>> entry : inPort(data, player, land).entrySet()) {
        final Optional<Territory> sea =
            InPort.seas(data, entry.getKey(), land).stream()
                .filter(s -> enemies(player, s).isEmpty())
                .max(
                    Comparator.comparingInt(
                            (Territory s) -> s.getMatches(Matches.isUnitAllied(player)).size())
                        .thenComparing(Territory::getName, Comparator.reverseOrder()));
        if (sea.isPresent() && perform(moveDel, entry.getValue(), land, sea.get())) {
          left = true;
        }
      }
    }
    return left;
  }

  /** Warships shut in port by enemy ships attack them when they would win. */
  public static void breakOut(
      final ProData proData,
      final ProOddsCalculator calc,
      final GameData data,
      final GamePlayer player,
      final IMoveDelegate moveDel) {
    if (!InPort.inUse(data)) {
      return;
    }
    for (final Territory land : data.getMap().getTerritories()) {
      for (final Map.Entry<Unit, List<Unit>> entry : inPort(data, player, land).entrySet()) {
        final List<Unit> warships =
            entry.getValue().stream()
                .filter(Matches.unitIsSeaTransport().negate())
                .filter(Matches.unitHasAttackValueOfAtLeast(1))
                .toList();
        if (warships.isEmpty()) {
          continue;
        }
        for (final Territory sea : InPort.seas(data, entry.getKey(), land)) {
          final List<Unit> enemies = enemies(player, sea);
          if (enemies.isEmpty()) {
            continue;
          }
          final ProBattleResult result =
              calc.calculateBattleResults(proData, sea, warships, enemies, Set.of());
          if (result.getWinPercentage() >= BREAK_OUT
              && result.getTuvSwing() > 0
              && perform(moveDel, warships, land, sea)) {
            break;
          }
        }
      }
    }
  }

  /** Ships in threatened sea zones go in port where they can; returns whether any did. */
  public static boolean enter(
      final ProData proData,
      final ProOddsCalculator calc,
      final GameData data,
      final GamePlayer player,
      final IMoveDelegate moveDel) {
    if (!InPort.inUse(data)) {
      return false;
    }
    // where each ship may go in port, by sea zone
    final Map<Territory, Map<Territory, List<Unit>>> options = new LinkedHashMap<>();
    final Set<Territory> places = new LinkedHashSet<>();
    for (final Territory sea : data.getMap().getTerritories()) {
      // a fleet with aircraft aboard stays together
      if (!sea.isWater()
          || sea.anyUnitsMatch(
              Matches.isUnitAllied(player)
                  .and(Matches.unitIsAir())
                  .and(Matches.unitCanLandOnCarrier()))) {
        continue;
      }
      for (final Unit ship : sea.getMatches(Matches.unitIsOwnedBy(player))) {
        for (final Territory land : InPort.ports(data, player, ship, sea)) {
          options
              .computeIfAbsent(sea, k -> new LinkedHashMap<>())
              .computeIfAbsent(land, k -> new ArrayList<>())
              .add(ship);
          places.add(sea);
          places.add(land);
        }
      }
    }
    if (options.isEmpty()) {
      return false;
    }
    final ProTerritoryManager territoryManager = new ProTerritoryManager(calc, proData);
    territoryManager.populateEnemyAttackOptions(List.of(), places);
    boolean entered = false;
    for (final Map.Entry<Territory, Map<Territory, List<Unit>>> entry : options.entrySet()) {
      final Territory sea = entry.getKey();
      if (enemyWins(proData, calc, player, territoryManager, sea) < THREATENED) {
        continue;
      }
      final Set<Unit> gone = new HashSet<>();
      for (final Map.Entry<Territory, List<Unit>> port : entry.getValue().entrySet()) {
        final List<Unit> ships = port.getValue().stream().filter(u -> !gone.contains(u)).toList();
        if (ships.isEmpty()
            || enemyWins(proData, calc, player, territoryManager, port.getKey()) > SAFE) {
          continue;
        }
        if (perform(moveDel, ships, sea, port.getKey())) {
          gone.addAll(ships);
          entered = true;
        }
      }
    }
    return entered;
  }

  /**
   * The chance, in percent, of winning a battle in {@code t} with all it can bring, of the player
   * at war with {@code player} or of another alliance that has the best one.
   */
  private static double enemyWins(
      final ProData proData,
      final ProOddsCalculator calc,
      final GamePlayer player,
      final ProTerritoryManager territoryManager,
      final Territory t) {
    double best = 0;
    for (final ProTerritory enemy : territoryManager.getEnemyAttackOptions().getAll(t)) {
      final Set<Unit> attackers = new HashSet<>(enemy.getMaxUnits());
      attackers.addAll(enemy.getMaxAmphibUnits());
      if (attackers.isEmpty() || !isThreat(player, CollectionUtils.getAny(attackers).getOwner())) {
        continue;
      }
      best =
          Math.max(
              best,
              calc.calculateBattleResults(
                      proData,
                      t,
                      attackers,
                      t.getMatches(Matches.isUnitAllied(player)),
                      enemy.getMaxBombardUnits())
                  .getWinPercentage());
    }
    return best;
  }

  private static boolean isThreat(final GamePlayer player, final GamePlayer other) {
    final GameData data = player.getData();
    if (data.getRelationshipTracker().isAtWar(player, other)) {
      return true;
    }
    // (a player in no alliance is listed under its own name, which is not one of the alliances)
    final AllianceTracker tracker = data.getAllianceTracker();
    final Collection<String> alliances = tracker.getAlliancesPlayerIsIn(other);
    return tracker.getAlliances().containsAll(alliances)
        && Collections.disjoint(alliances, tracker.getAlliancesPlayerIsIn(player));
  }

  /** {@code player}'s ships in port in {@code land} free to leave, by facility. */
  private static Map<Unit, List<Unit>> inPort(
      final GameData data, final GamePlayer player, final Territory land) {
    final Map<Unit, List<Unit>> out = new LinkedHashMap<>();
    if (land.isWater()) {
      return out;
    }
    final List<Unit> ships =
        land.getMatches(
            Matches.unitIsOwnedBy(player).and(Matches.unitIsSea()).and(InPort::isInPort));
    if (ships.isEmpty()) {
      return out;
    }
    final Set<Unit> heldForRepair = ShipRepairs.heldForRepair(data, player);
    ships.stream()
        .filter(u -> !heldForRepair.contains(u) && !InPort.isKept(u))
        .forEach(u -> out.computeIfAbsent(u.getInPort(), k -> new ArrayList<>()).add(u));
    return out;
  }

  private static List<Unit> enemies(final GamePlayer player, final Territory sea) {
    return sea.getMatches(Matches.enemyUnit(player).and(Matches.unitIsSubmerged().negate()));
  }

  private static boolean perform(
      final IMoveDelegate moveDel,
      final Collection<Unit> ships,
      final Territory from,
      final Territory to) {
    final List<Unit> units = InPort.withCargo(ships, from);
    final Optional<String> error =
        moveDel.performMove(new MoveDescription(units, new Route(from, to)));
    if (error.isPresent()) {
      ProLogger.warn("Could not move " + units + " from " + from + " to " + to + ": " + error);
    }
    return error.isEmpty();
  }
}
