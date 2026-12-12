package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.AbstractMoveDelegate;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.ConvoyLines;
import games.strategy.triplea.delegate.ConvoyRaids;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Maritime Air Patrol ({@link AirPatrol}) for the AI. After its other combat moves, the aircraft
 * left over hunt enemy submarines that nothing protects, and raid enemy convoy lines that no
 * aircraft protects; seaplanes protect its alliance's lines. All but the last return in non-combat
 * movement.
 */
@UtilityClass
public final class ProAirPatrol {

  /** The attack strength it sends against each submarine, in dice sides. */
  private static final double ATTACK = 0.8;

  /** The PUs a convoy raid should take to be worth the flight. */
  private static final double LEAST_RAID = 0.75;

  /** How near enemy aircraft keep seaplanes from staying over a sea zone. */
  private static final int AIRCRAFT_RANGE = 2;

  /** The longest patrol range there is. */
  private static final int MOST_RANGE = 3;

  /** The end of combat movement. */
  public static void patrol(
      final GameData data,
      final GamePlayer player,
      final IntegerMap<UnitType> values,
      final IMoveDelegate moveDel) {
    if (!AirPatrol.inUse(data)) {
      return;
    }
    final Map<Unit, Territory> available = new LinkedHashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u :
          t.getMatches(
              ProMatches.unitCanBeMovedAndIsOwned(player)
                  .and(Matches.unitHasNotMoved())
                  .and(u -> AirPatrol.range(u) > 0 && !u.getWasInCombat()))) {
        if (!attacks(data, t, u)) {
          available.put(u, t);
        }
      }
    }
    if (available.isEmpty()) {
      return;
    }
    final List<Territory> seas =
        data.getMap().getTerritories().stream().filter(Territory::isWater).toList();
    for (final Territory sea : seas) {
      hunt(data, player, sea, available, moveDel);
    }
    for (final Territory sea : seas) {
      raid(data, player, sea, available, values, moveDel);
    }
    seas.stream()
        .filter(sea -> isWorthProtecting(data, player, sea))
        .filter(sea -> !sea.anyUnitsMatch(u -> isProtector(player, u)))
        .sorted(Comparator.comparingInt(sea -> -friendlyValue(data, player, sea)))
        .forEach(
            sea ->
                inRange(data, sea, available).stream()
                    .filter(ProAirPatrol::isSeaplane)
                    .findFirst()
                    .ifPresent(u -> send(data, player, sea, List.of(u), available, moveDel)));
  }

  private static boolean attacks(final GameData data, final Territory t, final Unit unit) {
    return AbstractMoveDelegate.getBattleTracker(data).getPendingBattles(t).stream()
        .anyMatch(b -> b.getAttackingUnits().contains(unit));
  }

  private static boolean isSeaplane(final Unit unit) {
    return unit.getUnitAttachment().isHitsOnlySubsAndTransports();
  }

  private static boolean isProtector(final GamePlayer player, final Unit unit) {
    return AirPatrol.isOnPatrol(unit) && Matches.isUnitAllied(player).test(unit);
  }

  /** The aircraft in range of {@code sea}, seaplanes first. */
  private static List<Unit> inRange(
      final GameData data, final Territory sea, final Map<Unit, Territory> available) {
    return available.keySet().stream()
        .filter(u -> data.getMap().getDistance(available.get(u), sea) <= AirPatrol.range(u))
        .filter(u -> AirPatrol.hasLandingSpot(data, u, sea, AirPatrol.range(u)))
        .sorted(
            Comparator.comparing((Unit u) -> !isSeaplane(u))
                .thenComparing(u -> -u.getUnitAttachment().getAttack(u.getOwner()))
                .thenComparing(u -> u.getId().toString()))
        .toList();
  }

  /** Aircraft attack the submarines in {@code sea} when no other enemy there could fight. */
  private static void hunt(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final Map<Unit, Territory> available,
      final IMoveDelegate moveDel) {
    final List<Unit> enemies =
        sea.getMatches(Matches.enemyUnit(player).and(Matches.unitIsNotInfrastructure()));
    final List<Unit> submarines = enemies.stream().filter(AirPatrol::isSubmarine).toList();
    if (submarines.isEmpty()
        || enemies.stream()
            .anyMatch(
                u ->
                    !AirPatrol.isSubmarine(u)
                        && (AirPatrol.isOnPatrol(u)
                            || u.getUnitAttachment().getDefense(u.getOwner()) > 0))
        || !ProPortAttacks.scramblers(data, player, sea).isEmpty()) {
      return;
    }
    final double wanted = submarines.size() * ATTACK * data.getDiceSides();
    double attack = 0;
    for (final Unit u : sea.getMatches(u -> u.isOwnedBy(player) && AirPatrol.isOnPatrol(u))) {
      attack += attack(u, submarines);
    }
    final List<Unit> hunters = new ArrayList<>();
    for (final Unit u : inRange(data, sea, available)) {
      if (attack >= wanted) {
        break;
      }
      hunters.add(u);
      attack += attack(u, submarines);
    }
    send(data, player, sea, hunters, available, moveDel);
  }

  private static int attack(final Unit unit, final Collection<Unit> submarines) {
    return unit.getUnitAttachment().getAttack(unit.getOwner())
        + AirPatrol.attackBonus(unit, submarines);
  }

  /** Aircraft go where the PUs their convoy raids should take are worth the escorts' fire. */
  private static void raid(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final Map<Unit, Territory> available,
      final IntegerMap<UnitType> values,
      final IMoveDelegate moveDel) {
    final List<ConvoyLines.Line> lines =
        ConvoyRaids.targets(data, player, sea).stream()
            .filter(line -> ConvoyRaids.left(line) > 0)
            .toList();
    if (lines.isEmpty()
        || !ConvoyRaids.aircraft(data, player, sea, lines).isEmpty()
        || sea.anyUnitsMatch(
            Matches.enemyUnit(player)
                .and(Matches.unitIsAir())
                .and(u -> u.getUnitAttachment().getDefense(u.getOwner()) > 0))) {
      return;
    }
    final double shotDown =
        ConvoyRaids.escorts(data, player, sea, lines).stream()
            .mapToDouble(
                u -> (double) u.getUnitAttachment().getDefense(u.getOwner()) / data.getDiceSides())
            .sum();
    double left = lines.stream().mapToInt(ConvoyRaids::left).sum();
    final int defense = ConvoyRaids.defenseBonus(data, player, sea, lines);
    final List<Unit> raiders = new ArrayList<>();
    for (final Unit u : inRange(data, sea, available)) {
      if (u.getUnitAttachment().getConvoyRaid() <= 0) {
        continue;
      }
      final double loss =
          ConvoyRaids.expectedLoss(ConvoyRaids.attackBonus(data, u, 0), defense, left);
      // the escorts' hits are shared by all that raid; count them against the first
      final double risk = raiders.isEmpty() ? shotDown * values.getInt(u.getType()) : 0;
      if (loss - risk < LEAST_RAID) {
        break;
      }
      raiders.add(u);
      left -= loss;
    }
    send(data, player, sea, raiders, available, moveDel);
    final List<Unit> there =
        raiders.stream()
            .filter(u -> AirPatrol.isOnPatrol(u) && sea.getUnitCollection().contains(u))
            .toList();
    if (!there.isEmpty()) {
      final List<String> names =
          lines.stream()
              .sorted(Comparator.comparingInt((ConvoyLines.Line line) -> -ConvoyRaids.left(line)))
              .map(ConvoyLines.Line::name)
              .toList();
      moveDel
          .raidConvoys(there, names)
          .ifPresent(error -> ProLogger.warn("Could not raid convoys in " + sea + ": " + error));
    }
  }

  /** Whether seaplanes should stay over {@code sea} to protect its alliance's convoy lines. */
  private static boolean isWorthProtecting(
      final GameData data, final GamePlayer player, final Territory sea) {
    return ProEscorts.hasFriendlyLine(data, player, sea)
        && ProEscorts.hasSubmarinesNear(data, player, sea)
        && !sea.anyUnitsMatch(
            Matches.enemyUnit(player)
                .and(Matches.unitIsNotInfrastructure())
                .and(u -> !AirPatrol.isSubmarine(u)))
        && data.getMap().getNeighbors(sea, AIRCRAFT_RANGE).stream()
            .noneMatch(
                t ->
                    t.anyUnitsMatch(
                        Matches.enemyUnit(player)
                            .and(Matches.unitIsAir())
                            .and(u -> u.getUnitAttachment().getAttack(u.getOwner()) > 0)));
  }

  private static int friendlyValue(
      final GameData data, final GamePlayer player, final Territory sea) {
    return ConvoyLines.in(data, sea).stream()
        .filter(
            line -> line.isOpen() && (line.owner().equals(player) || line.owner().isAllied(player)))
        .mapToInt(ConvoyLines.Line::value)
        .sum();
  }

  /** Moves {@code aircraft} to {@code sea} and puts them on patrol there. */
  private static void send(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final List<Unit> aircraft,
      final Map<Unit, Territory> available,
      final IMoveDelegate moveDel) {
    for (final Unit u : aircraft) {
      final Territory from = available.remove(u);
      if (!from.equals(sea)) {
        final Optional<Route> route =
            route(data, player, u, from, sea, true)
                .filter(r -> r.numberOfSteps() <= AirPatrol.range(u));
        if (route.isEmpty()) {
          continue;
        }
        final Optional<String> error =
            moveDel.performMove(new MoveDescription(List.of(u), route.get()));
        if (error.isPresent()) {
          ProLogger.warn("Could not move " + u + " to patrol " + sea + ": " + error.get());
          continue;
        }
      }
      moveDel
          .patrol(List.of(u), true)
          .ifPresent(error -> ProLogger.warn("Could not put " + u + " on patrol: " + error));
    }
  }

  private static Optional<Route> route(
      final GameData data,
      final GamePlayer player,
      final Unit aircraft,
      final Territory from,
      final Territory to,
      final boolean combatMove) {
    return data.getMap()
        .getRouteForUnit(
            from,
            to,
            ProMatches.territoryCanMoveAirUnits(data, player, combatMove),
            aircraft,
            player);
  }

  /**
   * The start of non-combat movement: patrols return, except seaplanes that protect convoy lines
   * and could land on land.
   */
  public static void land(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    if (!AirPatrol.inUse(data)) {
      return;
    }
    final Predicate<Territory> land =
        Matches.airCanLandOnThisAlliedNonConqueredLandTerritory(player);
    for (final Territory sea : data.getMap().getTerritories()) {
      for (final Unit u : sea.getMatches(u -> u.isOwnedBy(player) && AirPatrol.isOnPatrol(u))) {
        final int range = AirPatrol.range(u);
        // where most friends are first, then on the carriers
        final List<Territory> places =
            data.getMap().getNeighbors(sea, range).stream()
                .filter(t -> land.test(t) || t.anyUnitsMatch(Matches.unitIsCarrier()))
                .sorted(
                    Comparator.comparing(Territory::isWater)
                        .thenComparing(t -> -t.getMatches(Matches.isUnitAllied(player)).size())
                        .thenComparing(Territory::getName))
                .toList();
        if (isSeaplane(u)
            && isWorthProtecting(data, player, sea)
            && places.stream().anyMatch(land)) {
          continue;
        }
        if (places.stream()
            .noneMatch(
                t ->
                    route(data, player, u, sea, t, false)
                        .filter(
                            r -> moveDel.performMove(new MoveDescription(List.of(u), r)).isEmpty())
                        .isPresent())) {
          if (sea.anyUnitsMatch(Matches.unitIsCarrier().and(Matches.isUnitAllied(player)))) {
            moveDel.patrol(List.of(u), false);
          } else {
            ProLogger.warn("Could not land " + u + " on patrol in " + sea);
          }
        }
      }
    }
  }

  /**
   * The chance that enemy aircraft on patrol sink one of {@code submarines} in {@code sea} on their
   * next turns.
   */
  static double danger(
      final GameData data, final GamePlayer player, final Territory sea, final int submarines) {
    double attack = 0;
    for (final Territory t : data.getMap().getNeighbors(sea, MOST_RANGE)) {
      for (final Unit u :
          t.getMatches(Matches.unitIsAir().and(x -> ProPorts.isThreat(player, x.getOwner())))) {
        if (data.getMap().getDistance(t, sea) <= AirPatrol.range(u)) {
          attack += u.getUnitAttachment().getAttack(u.getOwner());
        }
      }
    }
    for (final Unit u :
        sea.getMatches(u -> AirPatrol.isOnPatrol(u) && ProPorts.isThreat(player, u.getOwner()))) {
      attack += u.getUnitAttachment().getAttack(u.getOwner());
    }
    return Math.min(1, attack / data.getDiceSides() / Math.max(1, submarines));
  }
}
