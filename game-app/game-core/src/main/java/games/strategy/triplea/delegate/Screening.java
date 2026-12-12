package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.battle.ReactionCombat;
import games.strategy.triplea.delegate.move.validation.AirMovementValidator;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.StreamSupport;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.CollectionUtils;

/**
 * Screening (e.g. Global War 1936 rules 9.3, 9.4.2 and 11.3), on when the game sequence has steps
 * with the property continuingMove: move steps between a player's combat movement and its battles.
 *
 * <ul>
 *   <li>Enemy surface warships and aircraft stop surface ships in their sea zone, and enemy
 *       fighters (canIntercept) stop aircraft, over land and sea: they cannot fly on, in combat or
 *       non-combat movement.
 *   <li>The owner may hold some of the units there back as a continuing force (Unit property
 *       continuing; {@link games.strategy.triplea.delegate.remote.IMoveDelegate#continuingForce}).
 *       The others are the screening force. Submarines need none.
 *   <li>The screening battles come at the start of the continuing move ({@link
 *       games.strategy.triplea.delegate.battle.BattleDelegate#fightScreening}), before all others.
 *   <li>Won: none of what stops the continuing force is left in the zone, whatever is left of the
 *       screening force. Enemy submarines there may engage the ships ({@link ReactionCombat}). Then
 *       it goes on with the movement it has left: it may attack, pick up and land troops, and be
 *       divided again, for which the step is repeated.
 *   <li>Lost: ships go back to the sea zone they came from and move no more; aircraft land in
 *       non-combat movement.
 *   <li>Troops land from a sea zone only when it has no enemy surface ships or aircraft, so past
 *       them only from a continuing force.
 * </ul>
 */
@UtilityClass
public final class Screening {

  /** Added to the states below while the unit is held back, until the screening battle. */
  private static final int DESIGNATED = 1;

  /** The screening battle was won, and the unit is still there. */
  private static final int WON = 2;

  /** It was won, and the unit has moved on. */
  private static final int MOVED_ON = 4;

  /** It was lost. */
  private static final int RETREATED = 8;

  public static boolean inUse(final GameState data) {
    return StreamSupport.stream(data.getSequence().spliterator(), false)
        .anyMatch(Screening::isContinuingMove);
  }

  private static boolean isContinuingMove(final GameStep step) {
    return Boolean.parseBoolean(
        step.getProperties().getProperty(GameStep.PropertyKeys.CONTINUING_MOVE));
  }

  /** Whether this is the step in which the screening battles come, and the moves after them. */
  public static boolean isContinuingMove(final GameState data) {
    return data.getSequence().size() > 0 && isContinuingMove(data.getSequence().getStep());
  }

  /** Whether {@code unit} is held back for the coming screening battle in its zone. */
  public static boolean isDesignated(final Unit unit) {
    return (unit.getContinuing() & DESIGNATED) != 0;
  }

  /** Whether a screening battle let {@code unit} move on, in the current continuing move. */
  public static boolean mayMoveOn(final Unit unit) {
    return unit.getContinuing() == WON || unit.getContinuing() == MOVED_ON;
  }

  /** Whether {@code unit} is in a continuing force that waits for its battle or may move on. */
  public static boolean isContinuing(final Unit unit) {
    return isDesignated(unit) || mayMoveOn(unit);
  }

  /** Whether {@code unit} takes no part in battles where it is. */
  public static boolean isHeldBack(final Unit unit) {
    return unit.getContinuing() != 0 && unit.getContinuing() != MOVED_ON;
  }

  private static boolean isSurfaceShip(final Unit unit) {
    return unit.getUnitAttachment().isSea() && !AirPatrol.isSubmarine(unit);
  }

  /** The enemies in {@code sea} that stop {@code player}'s surface ships. */
  public static List<Unit> shipBlockers(final Territory sea, final GamePlayer player) {
    if (!sea.isWater()) {
      return List.of();
    }
    final List<Unit> enemies =
        sea.getMatches(Matches.enemyUnit(player).and(Matches.unitIsSubmerged().negate()));
    if (enemies.isEmpty()) {
      return enemies;
    }
    final Set<Unit> ignorable = EscortsAndRaiders.ignorable(sea, player);
    return CollectionUtils.getMatches(
        enemies,
        u ->
            AirPatrol.isOnPatrol(u)
                ? AirPatrol.isEngaged(u)
                : !ignorable.contains(u)
                    && (u.getUnitAttachment().isSurfaceWarship() || u.getUnitAttachment().isAir()));
  }

  /** The enemies in {@code sea} that keep {@code player}'s troops from landing from there. */
  public static List<Unit> landingBlockers(final Territory sea, final GamePlayer player) {
    if (!sea.isWater()) {
      return List.of();
    }
    final List<Unit> out = new ArrayList<>(shipBlockers(sea, player));
    sea.getMatches(Matches.enemyUnit(player).and(Screening::isSurfaceShip)).stream()
        .filter(u -> !out.contains(u) && EscortsAndRaiders.role(u) == EscortsAndRaiders.Role.NONE)
        .forEach(out::add);
    return out;
  }

  /** The enemies in {@code t} that keep {@code player}'s aircraft from flying on. */
  public static List<Unit> flightBlockers(final Territory t, final GamePlayer player) {
    return t.getMatches(Matches.unitCanIntercept().and(Matches.enemyUnit(player)));
  }

  /** The zones that {@code player}'s aircraft may fly over, as far as enemy fighters go. */
  public static Predicate<Territory> aircraftMayPass(final GamePlayer player) {
    if (!inUse(player.getData())) {
      return t -> true;
    }
    final Predicate<Unit> blocks = Matches.unitCanIntercept().and(Matches.enemyUnit(player));
    return t -> !t.anyUnitsMatch(blocks);
  }

  /** Why {@code player} cannot hold back {@code unit} in {@code t}, or stop; null if it can. */
  public static @Nullable String designateError(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final Territory t,
      final boolean continuing) {
    if (!inUse(data)) {
      return "There is no screening in this game";
    }
    if (!unit.isOwnedBy(player)) {
      return "Only your own units can be in your continuing force";
    }
    if (continuing == isDesignated(unit)) {
      return null;
    }
    if (!GameStepPropertiesHelper.isCombatMove(data, true)) {
      return "Continuing forces are chosen in combat movement";
    }
    if (!continuing) {
      return null;
    }
    final String name = unit.getType().getName();
    if (isContinuingMove(data) && unit.getContinuing() != MOVED_ON) {
      return "Only units that moved on after a screening battle can be held back again";
    }
    if (Matches.unitIsLand().test(unit)) {
      return "Land units go with their transports";
    }
    if (AirPatrol.isSubmarine(unit)) {
      return "Submarines need no screening force";
    }
    if (unit.getInPort() != null) {
      return name + " is in port";
    }
    if (AirPatrol.isOnPatrol(unit)) {
      return "Aircraft on Maritime Air Patrol cannot be in a continuing force";
    }
    if (EscortsAndRaiders.role(unit) != EscortsAndRaiders.Role.NONE
        || ConvoyRaids.isRaiding(unit)) {
      return "Escorts and raiders cannot be in a continuing force";
    }
    if (AbstractMoveDelegate.getBattleTracker(data).getBombingAttackers(t).contains(unit)) {
      return "Aircraft on a raid cannot be in a continuing force";
    }
    return landingBlockers(t, player).isEmpty()
            && (!unit.getUnitAttachment().isAir() || flightBlockers(t, player).isEmpty())
        ? "No enemies in " + t.getName() + " stop " + name
        : null;
  }

  /** {@code unit} is held back, or no longer. */
  static Change designate(final Unit unit, final boolean continuing) {
    return set(
        unit, continuing ? unit.getContinuing() | DESIGNATED : unit.getContinuing() & ~DESIGNATED);
  }

  private static Change set(final Unit unit, final int value) {
    return ChangeFactory.unitPropertyChange(unit, value, Unit.PropertyName.CONTINUING);
  }

  /** {@code units} have moved. */
  static Change moved(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    units.stream()
        .filter(u -> u.getContinuing() != 0)
        .forEach(u -> change.add(set(u, mayMoveOn(u) ? MOVED_ON : 0)));
    return change;
  }

  /** A move of {@code units} was undone: they are not held back where it took them. */
  static Change undone(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    units.stream().filter(Screening::isDesignated).forEach(u -> change.add(designate(u, false)));
    return change;
  }

  /** The end of a Player Turn. */
  static Change endTurn(final GameState data) {
    final CompositeChange change = new CompositeChange();
    data.getUnits().getUnits().stream()
        .filter(u -> u.getContinuing() != 0)
        .forEach(u -> change.add(set(u, 0)));
    return change;
  }

  /** The zones where {@code player} has held back units, by name. */
  public static List<Territory> zones(final GameState data, final GamePlayer player) {
    return data.getMap().getTerritories().stream()
        .filter(t -> t.anyUnitsMatch(u -> isDesignated(u) && u.isOwnedBy(player)))
        .sorted(Comparator.comparing(Territory::getName))
        .toList();
  }

  /** Whether a ship or an aircraft of {@code player} may move on now. */
  static boolean anyMayMoveOn(final GameState data, final GamePlayer player) {
    return data.getMap().getTerritories().stream()
        .anyMatch(t -> t.anyUnitsMatch(u -> mayMoveOn(u) && u.isOwnedBy(player)));
  }

  /**
   * Why screening keeps one of {@code units} from making this move; null when it does not.
   *
   * @param moves the moves made in this step
   */
  public static @Nullable String moveError(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route,
      final Map<Unit, Unit> unitsToSeaTransports,
      final boolean nonCombat,
      final List<UndoableMove> moves) {
    if (!inUse(data)) {
      return null;
    }
    if (isContinuingMove(data)
        && (InPort.isPortMove(units, route)
            || units.stream().anyMatch(u -> !goesOn(u, units, route, unitsToSeaTransports)))) {
      return "Only a continuing force whose screening battle was won can move now, and troops it"
          + " picks up";
    }
    if (!nonCombat && units.stream().anyMatch(Screening::isDesignated)) {
      return "Take the units out of the continuing force before moving them";
    }
    final Territory start = route.getStart();
    if (!nonCombat
        && units.stream().anyMatch(u -> isSurfaceShip(u) && movedTo(u, start, moves))
        && !shipBlockers(start, player).isEmpty()) {
      return "Enemies in "
          + start.getName()
          + " stop the ships. They fight there, or move on after a screening battle";
    }
    if (units.stream().allMatch(Matches.unitIsAir())) {
      if (units.stream().anyMatch(u -> movedTo(u, start, moves))
          && !flightBlockers(start, player).isEmpty()) {
        return "Enemy Fighters in " + start.getName() + " stop the aircraft";
      }
      for (final Territory t : route.getMiddleSteps()) {
        if (!flightBlockers(t, player).isEmpty()) {
          return "Aircraft cannot fly over enemy Fighters in " + t.getName();
        }
      }
    }
    if (!nonCombat && route.isSeaUnload() && !units.stream().allMatch(Matches.unitIsAir())) {
      final List<Unit> blockers = landingBlockers(start, player);
      if (!blockers.isEmpty()) {
        return "Troops cannot land from "
            + start.getName()
            + " past "
            + MyFormatter.unitsToText(blockers)
            + ". Hold the transports back as a continuing force, and land after the screening"
            + " battle";
      }
    }
    return null;
  }

  private static boolean goesOn(
      final Unit unit,
      final Collection<Unit> units,
      final Route route,
      final Map<Unit, Unit> unitsToSeaTransports) {
    if (mayMoveOn(unit)) {
      return true;
    }
    final Unit transport = unit.getTransportedBy();
    if (transport != null) {
      return mayMoveOn(transport);
    }
    if (Matches.unitIsLand().test(unit)) {
      // without a transport yet, the move is refused later
      final Unit loadsOn = unitsToSeaTransports.get(unit);
      return route.isSeaLoad()
          && (loadsOn == null
              ? route.getEnd().anyUnitsMatch(Screening::mayMoveOn)
              : mayMoveOn(loadsOn));
    }
    // an ally's aircraft on a carrier
    return unit.getUnitAttachment().isAir()
        && units.stream()
            .anyMatch(
                u ->
                    Matches.unitIsCarrier().test(u)
                        && mayMoveOn(u)
                        && !u.isOwnedBy(unit.getOwner()));
  }

  /** Whether {@code unit} moved to {@code t}, where it is, in this step or a continuing move. */
  private static boolean movedTo(
      final Unit unit, final Territory t, final List<UndoableMove> moves) {
    return unit.getContinuing() == MOVED_ON
        || AbstractMoveDelegate.getRouteUsedToMoveInto(moves, unit, t).isPresent();
  }

  /** After the battles: whether the continuing force in {@code t} moves on or goes back. */
  public static void settle(
      final IDelegateBridge bridge, final BattleTracker tracker, final Territory t) {
    final GamePlayer player = bridge.getGamePlayer();
    // those that moved on from an earlier screening battle and fought in this one are done
    final CompositeChange fought = new CompositeChange();
    t.getMatches(u -> u.getContinuing() == MOVED_ON && u.isOwnedBy(player))
        .forEach(u -> fought.add(set(u, 0)));
    if (!fought.isEmpty()) {
      bridge.addChange(fought);
    }
    final List<Unit> force = t.getMatches(u -> isDesignated(u) && u.isOwnedBy(player));
    if (force.isEmpty()) {
      return;
    }
    final List<Unit> ships = CollectionUtils.getMatches(force, Matches.unitIsSea());
    final boolean won =
        (ships.isEmpty() ? flightBlockers(t, player) : shipBlockers(t, player)).isEmpty();
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + (won ? " won" : " lost")
                + " the screening battle in "
                + t.getName()
                + ": "
                + MyFormatter.unitsToTextNoOwner(force)
                + (won ? " may move on" : force.size() > 1 ? " retreat" : " retreats"),
            force);
    final CompositeChange change = new CompositeChange();
    force.forEach(u -> change.add(set(u, won ? WON : RETREATED)));
    if (!won) {
      change.add(retreat(tracker, player, t, force, ships));
    }
    bridge.addChange(change);
    if (won && !ships.isEmpty()) {
      ReactionCombat.engageContinuingForce(bridge, player, t, force);
    }
  }

  /** The ships go back where they came from, with what is aboard. */
  private static Change retreat(
      final BattleTracker tracker,
      final GamePlayer player,
      final Territory t,
      final List<Unit> force,
      final List<Unit> ships) {
    final CompositeChange change = new CompositeChange();
    final Map<Territory, List<Unit>> byOrigin = new LinkedHashMap<>();
    for (final Unit ship : ships) {
      final Territory from = tracker.getCameFrom(ship);
      if (from != null && from.isWater() && shipBlockers(from, player).isEmpty()) {
        byOrigin.computeIfAbsent(from, k -> new ArrayList<>()).add(ship);
      }
    }
    byOrigin.forEach(
        (from, group) -> {
          final Set<Unit> going = new HashSet<>(group);
          group.forEach(ship -> going.addAll(ship.getTransporting(t)));
          final List<Unit> aircraft =
              CollectionUtils.getMatches(
                  force,
                  Matches.unitIsAir()
                      .and(Matches.unitCanLandOnCarrier())
                      .and(u -> from.equals(tracker.getCameFrom(u))));
          going.addAll(AirMovementValidator.whatAirCanLandOnTheseCarriers(group, aircraft, t));
          change.add(ChangeFactory.moveUnits(t, from, going));
        });
    change.add(ChangeFactory.markNoMovementChange(ships));
    return change;
  }
}
