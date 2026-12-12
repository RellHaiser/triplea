package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.move.validation.AirMovementValidator;
import games.strategy.triplea.formatter.MyFormatter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Maritime Air Patrol (e.g. Global War 1936 rules 9.3.1 and 10.7), on when a unit type has
 * UnitAttachment patrolRange: aircraft that stay over a sea zone, without a carrier, until their
 * owner ends the patrol.
 *
 * <ul>
 *   <li>Range: patrolRange and the owner's technologies' patrolRangeBonus, and their
 *       patrolRangeBonusFromBase when the aircraft started its movement with the bonus of a base.
 *   <li>Starting (Unit property patrol; {@link
 *       games.strategy.triplea.delegate.remote.IMoveDelegate#patrol}): in combat movement, an
 *       aircraft over a sea zone that has moved no more than its range, with a landing spot within
 *       its range. Until the end of the phase its owner can take it off again.
 *   <li>It does not move in combat movement. In non-combat movement, the turn it started included,
 *       it can land with its range as its movement, which ends the patrol.
 *   <li>Elimination: at the end of each movement and combat phase an aircraft on patrol, of any
 *       player, without a landing spot within its range is removed. Landing spots are land zones
 *       where it can land, not captured this turn, and room on friendly carriers.
 *   <li>Battles: {@link games.strategy.triplea.delegate.battle.Engagement} and {@link
 *       games.strategy.triplea.delegate.battle.steps.fire.general.FiringGroupSplitterGeneral}.
 *       Submarines defending submerge after the first round, until the end of the attacker's turn,
 *       and those attacking never do.
 *   <li>It raids convoys and protects them ({@link ConvoyRaids}), interdicts ({@link
 *       Interdiction}), closes narrow crossings ({@link NarrowCrossings}) and keeps enemy surface
 *       ships out of its sea zone in non-combat movement.
 *   <li>It engages units that move into its sea zone: {@link
 *       games.strategy.triplea.delegate.battle.ReactionCombat}.
 * </ul>
 */
@UtilityClass
public final class AirPatrol {

  /** The bits of Unit property patrol. */
  private static final int ON_PATROL = 1;

  private static final int FROM_BASE = 2;
  private static final int NEW = 4;
  private static final int ENGAGED = 8;

  public static boolean inUse(final GameState data) {
    return data.getUnitTypeList().stream()
        .anyMatch(t -> t.getUnitAttachment().getPatrolRange() > 0);
  }

  public static boolean isOnPatrol(final Unit unit) {
    return unit.getPatrol() != 0;
  }

  /** Whether the patrol started in the current combat movement, so that it can be taken back. */
  public static boolean isNew(final Unit unit) {
    return (unit.getPatrol() & NEW) != 0;
  }

  /** Whether the patrol engaged enemies this turn that it will fight in the combat phase. */
  public static boolean isEngaged(final Unit unit) {
    return (unit.getPatrol() & ENGAGED) != 0;
  }

  /** Whether enemy patrols in {@code sea} that are engaged stop some of {@code player}'s units. */
  public static boolean isEngaged(
      final GamePlayer player, final Territory sea, final Collection<Unit> units) {
    return units.stream().anyMatch(u -> !isSubmarine(u))
        && sea.anyUnitsMatch(Matches.enemyUnit(player).and(AirPatrol::isEngaged));
  }

  /** {@code unit}, on patrol, will fight the enemies it engaged in the combat phase. */
  public static Change engage(final Unit unit) {
    return ChangeFactory.unitPropertyChange(
        unit, unit.getPatrol() | ENGAGED, Unit.PropertyName.PATROL);
  }

  /** Whether {@code unit}, over a sea zone, is on patrol or a carrier's, which acts as if it is. */
  public static boolean actsOnDefense(final Unit unit) {
    return isOnPatrol(unit)
        || (unit.getUnitAttachment().getPatrolRange() > 0
            && Matches.unitCanLandOnCarrier().test(unit));
  }

  public static boolean isSubmarine(final Unit unit) {
    final UnitAttachment ua = unit.getUnitAttachment();
    return ua.isSea() && ua.getCanEvade();
  }

  /** How far {@code unit} patrols, and how far it can be from a landing spot; 0: it cannot. */
  public static int range(final Unit unit) {
    final int range = unit.getUnitAttachment().getPatrolRange();
    if (range == 0) {
      return 0;
    }
    final TechTracker technology = unit.getData().getTechTracker();
    final boolean fromBase =
        isOnPatrol(unit) ? (unit.getPatrol() & FROM_BASE) != 0 : unit.getBonusMovement() > 0;
    return range
        + technology.getPatrolRangeBonus(unit.getOwner(), unit.getType())
        + (fromBase ? technology.getPatrolRangeBonusFromBase(unit.getOwner(), unit.getType()) : 0);
  }

  /** The bonus to the attack of {@code unit} against {@code enemies}, or 0. */
  public static int attackBonus(final Unit unit, final Collection<Unit> enemies) {
    return isOnPatrol(unit) && enemies.stream().anyMatch(AirPatrol::isSubmarine)
        ? unit.getData().getTechTracker().getPatrolAttackBonus(unit.getOwner(), unit.getType())
        : 0;
  }

  /** The least defense a technology gives {@code unit} against attacking submarines. */
  public static int defenseAgainstSubmarines(final Unit unit) {
    final GameData data = unit.getData();
    return data == null
        ? 0
        : data.getTechTracker().getDefenseAgainstSubmarines(unit.getOwner(), unit.getType());
  }

  /** Why {@code player} cannot put {@code unit} on or off patrol in {@code sea}; null if it can. */
  public static @Nullable String patrolError(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final Territory sea,
      final boolean onPatrol) {
    if (!inUse(data)) {
      return "There is no Maritime Air Patrol in this game";
    }
    if (!unit.isOwnedBy(player)) {
      return "Only your own aircraft can be put on Maritime Air Patrol";
    }
    if (onPatrol == isOnPatrol(unit)) {
      return null;
    }
    final boolean combatMove = GameStepPropertiesHelper.isCombatMove(data);
    if (!onPatrol) {
      return combatMove && !isNew(unit)
          ? "Aircraft end their Maritime Air Patrol in non-combat movement"
          : null;
    }
    if (!combatMove) {
      return "Maritime Air Patrols start in combat movement";
    }
    if (Screening.isDesignated(unit)
        || (Screening.isContinuingMove(data) && !Screening.mayMoveOn(unit))) {
      return "Only aircraft that can move now can go on Maritime Air Patrol";
    }
    final int range = range(unit);
    final String name = unit.getType().getName();
    if (range == 0) {
      return name + " cannot go on Maritime Air Patrol";
    }
    if (!sea.isWater()) {
      return "Only aircraft over a sea zone can go on Maritime Air Patrol";
    }
    if (unit.getAlreadyMoved().compareTo(BigDecimal.valueOf(range)) > 0) {
      return name + " moved more than its Maritime Air Patrol range of " + range;
    }
    if (AbstractMoveDelegate.getBattleTracker(data).getBombingAttackers(sea).contains(unit)) {
      return "Aircraft that attack ships in port cannot go on Maritime Air Patrol";
    }
    return hasLandingSpot(data, unit, sea, range)
        ? null
        : name + " has no landing spot within its Maritime Air Patrol range of " + range;
  }

  /** {@code unit} goes on or off patrol. */
  static Change patrol(final Unit unit, final boolean onPatrol) {
    final int value =
        onPatrol ? ON_PATROL | NEW | (unit.getBonusMovement() > 0 ? FROM_BASE : 0) : 0;
    return ChangeFactory.unitPropertyChange(unit, value, Unit.PropertyName.PATROL);
  }

  /** {@code units} have moved: their patrols are over. */
  static Change moved(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    units.stream().filter(AirPatrol::isOnPatrol).forEach(u -> change.add(patrol(u, false)));
    return change;
  }

  /** A move of {@code units} was undone: the patrols they started after it are off. */
  static Change undone(final Collection<Unit> units) {
    return moved(units.stream().filter(AirPatrol::isNew).toList());
  }

  /** Why {@code unit} cannot move now because it is on patrol; null when it can. */
  public static @Nullable String moveError(final Unit unit, final boolean nonCombat) {
    if (!isOnPatrol(unit) || nonCombat) {
      return null;
    }
    return isNew(unit)
        ? "Take the aircraft off Maritime Air Patrol before moving it on"
        : "Aircraft on Maritime Air Patrol move in non-combat movement";
  }

  /** The end of {@code player}'s combat movement: its patrols have their range to return with. */
  static void endCombatMovement(final IDelegateBridge bridge, final GamePlayer player) {
    final CompositeChange change = new CompositeChange();
    for (final Territory sea : bridge.getData().getMap().getTerritories()) {
      for (final Unit u : sea.getMatches(u -> u.isOwnedBy(player) && isOnPatrol(u))) {
        if (isNew(u)) {
          change.add(
              ChangeFactory.unitPropertyChange(u, u.getPatrol() & ~NEW, Unit.PropertyName.PATROL));
        }
        final BigDecimal moved =
            u.getAlreadyMoved().add(u.getMovementLeft()).subtract(BigDecimal.valueOf(range(u)));
        change.add(ChangeFactory.unitPropertyChange(u, moved, Unit.PropertyName.ALREADY_MOVED));
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
    removeStranded(bridge);
  }

  /** Where {@code unit}'s owner's aircraft may fly, within {@code range} of {@code sea}. */
  private static Set<Territory> inRange(
      final GameState data, final Unit unit, final Territory sea, final int range) {
    final boolean overNeutrals =
        Properties.getNeutralFlyoverAllowed(data.getProperties())
            && !Properties.getNeutralsImpassable(data.getProperties());
    final Set<Territory> out =
        new HashSet<>(
            data.getMap()
                .getNeighbors(sea, range, Matches.airCanFlyOver(unit.getOwner(), overNeutrals)));
    out.add(sea);
    return out;
  }

  /** The free room on the carriers in {@code sea} that {@code unit} may land on. */
  private static int room(final Territory sea, final Unit unit) {
    final Collection<Unit> friendly =
        sea.getMatches(
            Matches.sharesCarriersWith(unit.getOwner()).and(u -> !isOnPatrol(u) && u != unit));
    return AirMovementValidator.hasCarrierFor(unit, friendly)
        ? AirMovementValidator.carrierCapacity(friendly, sea)
            - AirMovementValidator.carrierCost(friendly)
        : 0;
  }

  /** Whether {@code unit}, over {@code sea}, has a landing spot within {@code range}. */
  public static boolean hasLandingSpot(
      final GameState data, final Unit unit, final Territory sea, final int range) {
    final Predicate<Territory> land =
        Matches.airCanLandOnThisAlliedNonConqueredLandTerritory(unit.getOwner());
    final int cost = AirMovementValidator.carrierCost(unit);
    return inRange(data, unit, sea, range).stream()
        .anyMatch(t -> land.test(t) || (cost > 0 && t.isWater() && room(t, unit) >= cost));
  }

  /** The aircraft on patrol owned by {@code owners} that have no landing spot within range. */
  public static Map<Territory, List<Unit>> stranded(
      final GameState data, final Predicate<GamePlayer> owners) {
    record Aircraft(Unit unit, Territory sea, int cost, List<Territory> carriers) {}

    final List<Aircraft> needCarriers = new ArrayList<>();
    final Map<Territory, List<Unit>> out = new LinkedHashMap<>();
    for (final Territory sea : data.getMap().getTerritories()) {
      for (final Unit u : sea.getMatches(AirPatrol::isOnPatrol)) {
        final Set<Territory> inRange = inRange(data, u, sea, range(u));
        if (inRange.stream()
            .anyMatch(Matches.airCanLandOnThisAlliedNonConqueredLandTerritory(u.getOwner()))) {
          continue;
        }
        final int cost = AirMovementValidator.carrierCost(u);
        final List<Territory> carriers =
            cost <= 0
                ? List.of()
                : inRange.stream().filter(t -> t.isWater() && room(t, u) >= cost).toList();
        needCarriers.add(new Aircraft(u, sea, cost, carriers));
      }
    }
    // those with the fewest carriers to go to choose first, then the largest
    needCarriers.sort(
        Comparator.comparingInt((Aircraft a) -> a.carriers().size()).thenComparing(a -> -a.cost()));
    final Map<Territory, Integer> taken = new HashMap<>();
    for (final Aircraft a : needCarriers) {
      final Territory carrier =
          a.carriers().stream()
              .filter(t -> room(t, a.unit()) - taken.getOrDefault(t, 0) >= a.cost())
              .findFirst()
              .orElse(null);
      if (carrier != null) {
        taken.merge(carrier, a.cost(), Integer::sum);
      } else if (owners.test(a.unit().getOwner())) {
        out.computeIfAbsent(a.sea(), t -> new ArrayList<>()).add(a.unit());
      }
    }
    return out;
  }

  /** Removes every player's aircraft on patrol that are too far from a landing spot. */
  public static void removeStranded(final IDelegateBridge bridge) {
    if (!inUse(bridge.getData())) {
      return;
    }
    stranded(bridge.getData(), p -> true)
        .forEach(
            (sea, units) -> {
              bridge
                  .getHistoryWriter()
                  .startEvent(
                      MyFormatter.unitsToText(units)
                          + " on Maritime Air Patrol in "
                          + sea.getName()
                          + " had no landing spot within range and "
                          + (units.size() > 1 ? "were" : "was")
                          + " removed",
                      new ArrayList<>(units));
              bridge.addChange(ChangeFactory.removeUnits(sea, units));
            });
  }

  /** The end of a Player Turn: submarines that submerged surface, and engagements are over. */
  static Change surface(final GameState data) {
    final CompositeChange change = new CompositeChange();
    if (inUse(data)) {
      data.getUnits().getUnits().stream()
          .filter(Unit::getSubmerged)
          .forEach(
              u ->
                  change.add(
                      ChangeFactory.unitPropertyChange(u, false, Unit.PropertyName.SUBMERGED)));
      data.getUnits().getUnits().stream()
          .filter(AirPatrol::isEngaged)
          .forEach(
              u ->
                  change.add(
                      ChangeFactory.unitPropertyChange(
                          u, u.getPatrol() & ~ENGAGED, Unit.PropertyName.PATROL)));
    }
    return change;
  }
}
