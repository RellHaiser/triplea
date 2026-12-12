package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.ProData;
import games.strategy.triplea.ai.pro.data.ProTerritory;
import games.strategy.triplea.ai.pro.data.ProTerritoryManager;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.AbstractMoveDelegate;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.ConvoyLines;
import games.strategy.triplea.delegate.ConvoyRaids;
import games.strategy.triplea.delegate.EscortsAndRaiders;
import games.strategy.triplea.delegate.EscortsAndRaiders.Role;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.battle.IBattle;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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
 * Convoy raiding ({@link ConvoyRaids}) for the AI: after its other combat moves, submarines,
 * Battlecruisers and aircraft on patrol ({@link ProAirPatrol}) that attack nothing raid the enemy
 * convoy lines in reach, where the PUs they should take are worth the danger. A Battlecruiser goes
 * as a raider.
 */
@UtilityClass
public final class ProConvoyRaids {

  /** How much of a ship's value the enemy's chance of winning a battle there costs. */
  private static final double DANGER = 0.35;

  /** A raid on {@code lines}, and what it should gain. */
  private record Raid(Territory sea, List<String> lines, double gain, double loss) {}

  public static void raid(
      final ProData proData,
      final ProOddsCalculator calc,
      final GameData data,
      final GamePlayer player,
      final IMoveDelegate moveDel) {
    if (!ConvoyRaids.inUse(data)) {
      return;
    }
    final Map<Territory, List<ConvoyLines.Line>> targets = new LinkedHashMap<>();
    for (final Territory sea : data.getMap().getTerritories()) {
      final List<ConvoyLines.Line> lines =
          sea.isWater() ? ConvoyRaids.targets(data, player, sea) : List.of();
      if (lines.stream().anyMatch(line -> ConvoyRaids.left(line) > 0)) {
        targets.put(sea, lines);
      }
    }
    final Map<Unit, Map<Territory, Route>> reach = reach(data, player, targets.keySet());
    if (reach.isEmpty()) {
      return;
    }
    final Set<Territory> places = new LinkedHashSet<>();
    reach.values().forEach(routes -> places.addAll(routes.keySet()));
    final ProTerritoryManager territoryManager = new ProTerritoryManager(calc, proData);
    territoryManager.populateEnemyAttackOptions(List.of(), places);

    // what the raids planned so far should take from each line
    final Map<String, Double> planned = new HashMap<>();
    final Map<Territory, Integer> submarines = new HashMap<>();
    final List<Unit> ships = new ArrayList<>(reach.keySet());
    ships.sort(Comparator.comparingInt((Unit u) -> -u.getUnitAttachment().getConvoyRaid()));
    for (final Unit ship : ships) {
      final Map<Territory, Route> routes = reach.get(ship);
      final Map<Territory, Double> danger = new HashMap<>();
      final List<Raid> raids = new ArrayList<>();
      routes.forEach(
          (sea, route) -> {
            final double lost =
                danger.computeIfAbsent(
                    sea, s -> danger(proData, calc, data, player, territoryManager, s, ship));
            best(data, player, ship, sea, targets.get(sea), planned, submarines, lost, proData)
                .ifPresent(raids::add);
          });
      raids.sort(
          Comparator.comparingDouble((Raid r) -> -r.gain())
              .thenComparingInt(r -> routes.get(r.sea()).numberOfSteps())
              .thenComparing(r -> r.sea().getName()));
      for (final Raid raid : raids) {
        if (perform(data, player, moveDel, ship, routes.get(raid.sea()), raid)) {
          raid.lines().forEach(l -> planned.merge(l, raid.loss(), Double::sum));
          submarines.merge(raid.sea(), ConvoyRaids.isSubmarine(ship) ? 1 : 0, Integer::sum);
          break;
        }
      }
    }
  }

  /** Where each ship free to raid can go; a route without steps where it is. */
  private static Map<Unit, Map<Territory, Route>> reach(
      final GameData data, final GamePlayer player, final Set<Territory> targets) {
    final Map<Unit, Map<Territory, Route>> reach = new LinkedHashMap<>();
    if (targets.isEmpty()) {
      return reach;
    }
    for (final Territory from : data.getMap().getTerritories()) {
      if (!from.isWater()) {
        continue;
      }
      final IBattle battle =
          AbstractMoveDelegate.getBattleTracker(data).getPendingBattle(from, BattleType.NORMAL);
      for (final Unit ship :
          from.getMatches(
              Matches.unitIsOwnedBy(player)
                  .and(u -> ConvoyRaids.shipError(data, player, u, from) == null))) {
        if (battle != null && battle.getAttackingUnits().contains(ship)) {
          continue;
        }
        final Map<Territory, Route> routes = new LinkedHashMap<>();
        if (targets.contains(from)) {
          routes.put(from, new Route(from));
        }
        if (mayLeave(player, ship, from)) {
          for (final Territory to : targets) {
            if (!to.equals(from) && mayEnter(player, ship, to)) {
              data.getMap()
                  .getRouteForUnit(
                      from,
                      to,
                      // submarines may ignore enemy ships
                      ConvoyRaids.isSubmarine(ship) && AirPatrol.inUse(data)
                          ? ProMatches.territoryCanMoveSeaUnits(player, true)
                          : ProMatches.territoryCanMoveSeaUnitsThrough(player, true),
                      ship,
                      player)
                  .filter(r -> r.getMovementCost(ship).compareTo(ship.getMovementLeft()) <= 0)
                  .ifPresent(r -> routes.put(to, r));
            }
          }
        }
        if (!routes.isEmpty()) {
          reach.put(ship, routes);
        }
      }
    }
    return reach;
  }

  /** A Battlecruiser does not leave transports; a ship that has moved stays. */
  private static boolean mayLeave(final GamePlayer player, final Unit ship, final Territory from) {
    return !ship.hasMoved()
        && ProMatches.unitCanBeMovedAndIsOwned(player).test(ship)
        && (ConvoyRaids.isSubmarine(ship)
            || !from.anyUnitsMatch(Matches.isUnitAllied(player).and(Matches.unitIsSeaTransport())));
  }

  /** Submarines go anywhere; a Battlecruiser only where it need not fight. */
  private static boolean mayEnter(final GamePlayer player, final Unit ship, final Territory to) {
    if (ConvoyRaids.isSubmarine(ship)) {
      return true;
    }
    final Set<Unit> ignorable = EscortsAndRaiders.ignorable(to, player);
    return ship.getUnitAttachment().isCanBeRaider()
        && !to.anyUnitsMatch(Matches.enemyUnit(player).and(u -> !ignorable.contains(u)));
  }

  /** The chance that enemies sink {@code ship} in {@code sea} on their turns. */
  private static double danger(
      final ProData proData,
      final ProOddsCalculator calc,
      final GameData data,
      final GamePlayer player,
      final ProTerritoryManager territoryManager,
      final Territory sea,
      final Unit ship) {
    if (ConvoyRaids.isAircraft(ship)) {
      return 0; // it can return before the enemies' turns
    }
    if (ConvoyRaids.isSubmarine(ship) && AirPatrol.inUse(data)) {
      // only aircraft on patrol make it fight
      final int submarines =
          sea.getMatches(Matches.isUnitAllied(player).and(AirPatrol::isSubmarine)).size();
      return ProAirPatrol.danger(
          data, player, sea, submarines + (sea.getUnitCollection().contains(ship) ? 0 : 1));
    }
    double best = 0;
    for (final ProTerritory enemy : territoryManager.getEnemyAttackOptions().getAll(sea)) {
      final Set<Unit> attackers = new HashSet<>(enemy.getMaxUnits());
      if (attackers.isEmpty()
          || !ProPorts.isThreat(player, CollectionUtils.getAny(attackers).getOwner())) {
        continue;
      }
      final Set<Unit> defenders = new HashSet<>(Set.of(ship));
      if (!ship.getUnitAttachment().isCanBeRaider() || sea.getUnitCollection().contains(ship)) {
        defenders.addAll(sea.getMatches(Matches.isUnitAllied(player)));
      }
      final double wins =
          calc.calculateBattleResults(proData, sea, attackers, defenders, Set.of())
                  .getWinPercentage()
              / 100;
      best =
          Math.max(
              best,
              ship.getUnitAttachment().isCanBeRaider()
                  ? wins * (1 - EscortsAndRaiders.chanceToSlip(data, ship, attackers))
                  : wins);
    }
    return best;
  }

  /** The best raid in {@code sea}: on all lines, or on those of one owner. */
  private static Optional<Raid> best(
      final GameData data,
      final GamePlayer player,
      final Unit ship,
      final Territory sea,
      final List<ConvoyLines.Line> targets,
      final Map<String, Double> planned,
      final Map<Territory, Integer> submarines,
      final double danger,
      final ProData proData) {
    final double value = proData.getUnitValueMap().getInt(ship.getType());
    final int raiding = submarines.getOrDefault(sea, 0);
    final List<List<ConvoyLines.Line>> choices = new ArrayList<>();
    choices.add(targets);
    targets.stream()
        .map(ConvoyLines.Line::owner)
        .distinct()
        .forEach(o -> choices.add(targets.stream().filter(l -> l.owner().equals(o)).toList()));
    return choices.stream()
        .map(
            choice -> {
              final List<ConvoyLines.Line> lines =
                  choice.stream()
                      .filter(l -> ConvoyRaids.left(l) > 0)
                      .sorted(Comparator.comparingInt((ConvoyLines.Line l) -> -ConvoyRaids.left(l)))
                      .toList();
              if (lines.isEmpty()
                  || (ConvoyRaids.isAircraft(ship)
                      && !ConvoyRaids.aircraft(data, player, sea, lines).isEmpty())) {
                return new Raid(sea, List.of(), 0, 0);
              }
              final double left =
                  lines.stream()
                      .mapToDouble(
                          l ->
                              Math.max(
                                  0, ConvoyRaids.left(l) - planned.getOrDefault(l.name(), 0.0)))
                      .sum();
              final double loss =
                  ConvoyRaids.expectedLoss(
                      ConvoyRaids.attackBonus(data, ship, raiding + 1),
                      ConvoyRaids.defenseBonus(data, player, sea, lines),
                      left);
              final double sunk =
                  ConvoyRaids.isSubmarine(ship)
                      ? chanceSunk(data, player, sea, lines, raiding + 1)
                      : ConvoyRaids.isAircraft(ship)
                          ? byEscorts(data, player, sea, lines, aircraft(player, sea))
                          : 0;
              return new Raid(
                  sea,
                  lines.stream().map(ConvoyLines.Line::name).toList(),
                  loss - (sunk + (1 - sunk) * danger * DANGER) * value,
                  // what each line is expected to lose
                  loss / lines.size());
            })
        .filter(r -> r.gain() > 0)
        .max(Comparator.comparingDouble(Raid::gain));
  }

  /** The chance that the defensive rolls sink one of {@code submarines} raiding. */
  private static double chanceSunk(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final List<ConvoyLines.Line> lines,
      final int submarines) {
    return Math.min(
        1,
        byEscorts(data, player, sea, lines, submarines)
            + ConvoyRaids.defenseRoll(data, lines) / (double) data.getDiceSides());
  }

  /** The chance that the escorts hit one of {@code raiders}. */
  private static double byEscorts(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final List<ConvoyLines.Line> lines,
      final int raiders) {
    return Math.min(
        1,
        ConvoyRaids.escorts(data, player, sea, lines).stream()
                .mapToDouble(u -> u.getUnitAttachment().getDefense(u.getOwner()))
                .sum()
            / data.getDiceSides()
            / raiders);
  }

  /** How many aircraft {@code player} has on patrol in {@code sea}. */
  private static int aircraft(final GamePlayer player, final Territory sea) {
    return Math.max(1, sea.getMatches(u -> u.isOwnedBy(player) && AirPatrol.isOnPatrol(u)).size());
  }

  private static boolean perform(
      final GameData data,
      final GamePlayer player,
      final IMoveDelegate moveDel,
      final Unit ship,
      final Route route,
      final Raid raid) {
    final List<Unit> ships = List.of(ship);
    if (route.hasSteps()) {
      final boolean raider = ship.getUnitAttachment().isCanBeRaider();
      if (raider && moveDel.designate(ships, Role.RAIDER).isPresent()) {
        return false;
      }
      final Optional<String> error = moveDel.performMove(new MoveDescription(ships, route));
      if (error.isPresent()) {
        ProLogger.warn("Could not move " + ship + " to raid convoys: " + error.get());
        if (raider) {
          moveDel.designate(ships, Role.NONE);
        }
        return false;
      }
      if (!raid.sea().getUnitCollection().contains(ship)) {
        return true; // caught or sunk on the way
      }
    }
    if (ConvoyRaids.shipError(data, player, ship, raid.sea()) != null) {
      return route.hasSteps();
    }
    final Optional<String> error = moveDel.raidConvoys(ships, raid.lines());
    if (error.isPresent()) {
      ProLogger.warn("Could not raid convoys with " + ship + ": " + error.get());
    }
    return route.hasSteps() || error.isEmpty();
  }
}
