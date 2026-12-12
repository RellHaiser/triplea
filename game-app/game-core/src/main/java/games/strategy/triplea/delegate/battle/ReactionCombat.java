package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.delegate.AbstractMoveDelegate;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.EscortsAndRaiders;
import games.strategy.triplea.delegate.GameStepPropertiesHelper;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.Screening;
import games.strategy.triplea.delegate.TerritoryEffectHelper;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.CollectionUtils;
import org.triplea.java.collections.IntegerMap;

/**
 * Single rounds of combat during movement (e.g. Global War 1936 rules 9.3.1, 9.4 and 11.4), on with
 * Maritime Air Patrols ({@link AirPatrol}). In each sea zone a move enters, enemies there may
 * engage it:
 *
 * <ul>
 *   <li>Submarines that have not submerged engage surface ships: one round against all the moving
 *       player's units in the sea zone, except those already in a battle there. Every one of them
 *       can hit the submarines, which then submerge.
 *   <li>Aircraft on patrol, and those on carriers, engage submarines that move without surface
 *       ships, with up to one destroyer for each aircraft: one round. The destroyers cannot hit
 *       those that are huntedByAircraftOnly.
 *   <li>Aircraft on patrol engage surface ships and aircraft in combat movement: one round. They
 *       must when the ships have aircraft with an attack value with them. When a fighter
 *       (canIntercept) is among those that engage surface ships, the move ends there instead, with
 *       a normal battle in the combat phase.
 * </ul>
 *
 * <p>What survives a round may move on, with its movement unaffected. Where surface ships enter a
 * sea zone with enemy surface warships that they must fight, there is no single round: all defend
 * in the combat phase.
 *
 * <p>For the round the units are put in the sea zone where they are engaged, and then back where
 * they started, so that the move that follows is an ordinary one.
 *
 * <p>An AI engages when the hits it expects to make are worth more than those it expects to take,
 * and moves on after a round.
 */
@UtilityClass
public final class ReactionCombat {

  private static final String CANT_UNDO = "Enemy units engaged it";

  /** What is left of a move: no units when all are lost. */
  public record Outcome(@Nullable MoveDescription move, Set<Unit> participants) {
    public String reasonCantUndo() {
      return CANT_UNDO;
    }
  }

  /** The units on the move, and how the engagements so far changed it. */
  private static final class Mover {
    final IDelegateBridge bridge;
    final GameData data;
    final GamePlayer player;
    final boolean nonCombat;
    final Territory start;
    final String into;
    List<Unit> units;
    final Set<Unit> participants = new HashSet<>();

    Mover(
        final IDelegateBridge bridge,
        final GamePlayer player,
        final Territory start,
        final Collection<Unit> units,
        final String into) {
      this.bridge = bridge;
      this.data = bridge.getData();
      this.player = player;
      this.nonCombat = GameStepPropertiesHelper.isNonCombatMove(data, false);
      this.start = start;
      this.into = into;
      this.units = new ArrayList<>(units);
    }

    List<Unit> units(final Predicate<Unit> match) {
      return CollectionUtils.getMatches(units, match);
    }
  }

  /**
   * Lets the enemies along the route of a valid move engage it.
   *
   * @return null when none did
   */
  public static @Nullable Outcome resolve(
      final IDelegateBridge bridge, final GamePlayer player, final MoveDescription description) {
    final GameData data = bridge.getData();
    if (!AirPatrol.inUse(data)) {
      return null;
    }
    final Route route = description.getRoute();
    final Mover mover =
        new Mover(bridge, player, route.getStart(), description.getUnits(), " moving into ");
    final List<Territory> steps = new ArrayList<>();
    boolean engaged = false;
    for (final Territory sea : route.getSteps()) {
      steps.add(sea);
      if (!sea.isWater()) {
        continue;
      }
      final boolean ships = !mover.units(ReactionCombat::isSurfaceShip).isEmpty();
      if (ships && mustFight(player, sea)) {
        // a raider may be caught here; any other move ends here
        break;
      }
      final boolean fought = engage(mover, sea);
      engaged |= fought;
      if (mover.units.isEmpty()) {
        return new Outcome(null, mover.participants);
      }
      final boolean stopped =
          !mover.units(ReactionCombat::isSurfaceShip).isEmpty()
              && AirPatrol.isEngaged(player, sea, mover.units);
      if (!sea.equals(route.getEnd())
          && (stopped || (fought && !movesOn(mover, sea, route.getEnd())))) {
        return new Outcome(
            description(description, mover, new Route(route.getStart(), steps)),
            mover.participants);
      }
      engaged |= stopped;
    }
    return engaged ? new Outcome(description(description, mover, route), mover.participants) : null;
  }

  /**
   * After a screening battle in {@code sea} ({@link games.strategy.triplea.delegate.Screening}),
   * enemy submarines there may engage the continuing force, without the screening force.
   */
  public static void engageContinuingForce(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Territory sea,
      final List<Unit> units) {
    if (!AirPatrol.inUse(bridge.getData())) {
      return;
    }
    final Mover mover = new Mover(bridge, player, sea, units, " in ");
    final List<Unit> submarines =
        engaging(
            mover,
            sea,
            sea.getMatches(
                Matches.enemyUnit(player).and(u -> AirPatrol.isSubmarine(u) && !u.getSubmerged())),
            units,
            false);
    if (!submarines.isEmpty()) {
      fight(mover, sea, units, submarines);
      submerge(bridge, sea, submarines);
    }
  }

  private static MoveDescription description(
      final MoveDescription original, final Mover mover, final Route route) {
    return new MoveDescription(
        mover.units,
        route,
        original.getUnitsToSeaTransports(),
        original.getAirTransportsDependents());
  }

  private static boolean isSurfaceShip(final Unit unit) {
    return unit.getUnitAttachment().isSea() && !AirPatrol.isSubmarine(unit);
  }

  /** Whether {@code player}'s surface ships have to fight surface warships in {@code sea}. */
  private static boolean mustFight(final GamePlayer player, final Territory sea) {
    final Set<Unit> ignorable = EscortsAndRaiders.ignorable(sea, player);
    return sea.anyUnitsMatch(
        Matches.enemyUnit(player)
            .and(u -> u.getUnitAttachment().isSurfaceWarship() && !ignorable.contains(u)));
  }

  /** Returns whether there was a round of combat in {@code sea}. */
  private static boolean engage(final Mover mover, final Territory sea) {
    final Predicate<Unit> enemy = Matches.enemyUnit(mover.player);
    boolean fought = false;
    if (!mover.units(ReactionCombat::isSurfaceShip).isEmpty()) {
      final List<Unit> submarines =
          engaging(
              mover,
              sea,
              sea.getMatches(enemy.and(u -> AirPatrol.isSubmarine(u) && !u.getSubmerged())),
              withThoseThere(mover, sea),
              false);
      if (!submarines.isEmpty()) {
        fight(mover, sea, withThoseThere(mover, sea), submarines);
        fought = true;
        submerge(mover.bridge, sea, submarines);
      }
      if (mover.units(ReactionCombat::isSurfaceShip).isEmpty()) {
        return engageOthers(mover, sea) || fought;
      }
      if (mover.nonCombat) {
        // surface ships stay out of enemy patrols' sea zones in non-combat movement
        return fought;
      }
      final List<Unit> attackers = withThoseThere(mover, sea);
      final boolean mustEngage =
          attackers.stream()
              .anyMatch(
                  u ->
                      u.getUnitAttachment().isAir()
                          && u.getUnitAttachment().getAttack(u.getOwner()) > 0);
      return patrolsFight(
              mover,
              sea,
              attackers,
              engaging(mover, sea, patrols(mover, sea), attackers, mustEngage))
          || fought;
    }
    return engageOthers(mover, sea);
  }

  /** Engages submarines, and aircraft, that move without surface ships. */
  private static boolean engageOthers(final Mover mover, final Territory sea) {
    boolean fought = false;
    final List<Unit> submarines = mover.units(AirPatrol::isSubmarine);
    if (!submarines.isEmpty()) {
      final List<Unit> hunters =
          engaging(
              mover,
              sea,
              sea.getMatches(
                  Matches.enemyUnit(mover.player)
                      .and(Matches.unitIsAir())
                      .and(AirPatrol::actsOnDefense)),
              submarines,
              false);
      if (!hunters.isEmpty()) {
        hunters.addAll(pairedDestroyers(mover, sea, submarines, hunters));
        fight(mover, sea, submarines, hunters);
        fought = true;
      }
    }
    final List<Unit> aircraft = mover.units(Matches.unitIsAir());
    if (!mover.nonCombat && !aircraft.isEmpty()) {
      fought |=
          patrolsFight(
              mover, sea, aircraft, engaging(mover, sea, patrols(mover, sea), aircraft, false));
    }
    return fought;
  }

  private static List<Unit> patrols(final Mover mover, final Territory sea) {
    return sea.getMatches(
        Matches.enemyUnit(mover.player)
            .and(AirPatrol::isOnPatrol)
            .and(u -> !AirPatrol.isEngaged(u))
            // with screening, fighters stop aircraft and fight them in the combat phase only
            .and(
                u ->
                    !Matches.unitCanIntercept().test(u)
                        || !Screening.inUse(mover.data)
                        || !mover.units(ReactionCombat::isSurfaceShip).isEmpty()));
  }

  /** Whether a fighter among {@code aircraft} ends the move of the ships in {@code targets}. */
  private static boolean fightersStop(final List<Unit> aircraft, final List<Unit> targets) {
    return aircraft.stream().anyMatch(Matches.unitCanIntercept())
        && targets.stream().anyMatch(ReactionCombat::isSurfaceShip);
  }

  /** One round, or with fighters a normal battle later; returns whether there was a round. */
  private static boolean patrolsFight(
      final Mover mover,
      final Territory sea,
      final List<Unit> attackers,
      final List<Unit> patrols) {
    if (patrols.isEmpty()) {
      return false;
    }
    if (fightersStop(patrols, attackers)) {
      final CompositeChange change = new CompositeChange();
      patrols.forEach(u -> change.add(AirPatrol.engage(u)));
      mover.bridge.addChange(change);
      return false;
    }
    fight(mover, sea, attackers, patrols);
    return true;
  }

  /** The ships and aircraft on the move, and the player's others in {@code sea}. */
  private static List<Unit> withThoseThere(final Mover mover, final Territory sea) {
    final List<Unit> out = mover.units(ReactionCombat::fights);
    final IBattle battle =
        AbstractMoveDelegate.getBattleTracker(mover.data).getPendingBattle(sea, BattleType.NORMAL);
    out.addAll(
        sea.getMatches(
            Matches.unitIsOwnedBy(mover.player)
                .and(ReactionCombat::fights)
                .and(u -> !u.getSubmerged())
                .and(u -> battle == null || !battle.getAttackingUnits().contains(u))));
    return out;
  }

  private static boolean fights(final Unit unit) {
    return unit.getUnitAttachment().isSea() || unit.getUnitAttachment().isAir();
  }

  /** Those of {@code units} whose owners choose to engage {@code targets} in {@code sea}. */
  private static List<Unit> engaging(
      final Mover mover,
      final Territory sea,
      final List<Unit> units,
      final List<Unit> targets,
      final boolean mustEngage) {
    final List<Unit> out = new ArrayList<>();
    if (units.isEmpty()) {
      return out;
    }
    final Map<GamePlayer, List<Unit>> byOwner =
        units.stream()
            .collect(
                Collectors.groupingBy(Unit::getOwner, LinkedHashMap::new, Collectors.toList()));
    byOwner.forEach(
        (owner, own) -> {
          if (mustEngage
              || (owner.isAi()
                  ? isWorthIt(mover, own, targets)
                  : asksToEngage(mover, sea, owner, own, targets))) {
            out.addAll(own);
          }
        });
    if (!out.isEmpty()) {
      mover
          .bridge
          .getHistoryWriter()
          .startEvent(
              MyFormatter.unitsToText(out)
                  + (out.size() > 1 ? " engage " : " engages ")
                  + MyFormatter.unitsToText(targets)
                  + mover.into
                  + sea.getName(),
              new ArrayList<>(out));
    }
    return out;
  }

  private static boolean asksToEngage(
      final Mover mover,
      final Territory sea,
      final GamePlayer owner,
      final List<Unit> units,
      final List<Unit> targets) {
    final boolean submarines = AirPatrol.isSubmarine(units.get(0));
    final boolean fightersStopIt = fightersStop(units, targets);
    return mover
        .bridge
        .getRemotePlayer(owner)
        .acceptAction(
            mover.player,
            mover.player.getName()
                + (mover.start.equals(sea) ? " goes on after the battle in " : " moves into ")
                + sea.getName()
                + " ("
                + MyFormatter.unitsToTextNoOwner(targets)
                + "). Engage with your "
                + MyFormatter.unitsToTextNoOwner(units)
                + "? "
                + (submarines
                    ? "It is one round of combat, in which all of these can hit your submarines."
                        + " Then your submarines submerge."
                    : fightersStopIt
                        ? "The move ends there, and there is a battle in the Combat Phase."
                        : "It is one round of combat. What survives may move on."),
            false);
  }

  /** The destroyers that join {@code hunters} against {@code submarines}. */
  private static List<Unit> pairedDestroyers(
      final Mover mover,
      final Territory sea,
      final List<Unit> submarines,
      final List<Unit> hunters) {
    final List<Unit> out = new ArrayList<>();
    final List<Unit> targets =
        CollectionUtils.getMatches(
            submarines, u -> !u.getUnitAttachment().isHuntedByAircraftOnly());
    if (targets.isEmpty()) {
      return out;
    }
    hunters.stream()
        .collect(Collectors.groupingBy(Unit::getOwner, LinkedHashMap::new, Collectors.toList()))
        .forEach(
            (owner, own) -> {
              final List<Unit> destroyers =
                  sea
                      .getMatches(Matches.unitIsOwnedBy(owner).and(Matches.unitIsDestroyer()))
                      .stream()
                      .limit(own.size())
                      .toList();
              if (!destroyers.isEmpty()
                  && (owner.isAi()
                      ? isWorthIt(mover, destroyers, targets)
                      : mover
                          .bridge
                          .getRemotePlayer(owner)
                          .acceptAction(
                              mover.player,
                              "Pair "
                                  + MyFormatter.unitsToTextNoOwner(destroyers)
                                  + " in "
                                  + sea.getName()
                                  + " with your aircraft against "
                                  + MyFormatter.unitsToTextNoOwner(targets)
                                  + "? The submarines can hit Destroyers, but not aircraft.",
                              false))) {
                out.addAll(destroyers);
              }
            });
    return out;
  }

  /** Whether {@code units} should make hits worth more than those they should take. */
  private static boolean isWorthIt(
      final Mover mover, final List<Unit> units, final List<Unit> targets) {
    final double made =
        expectedLoss(mover, units, targets, u -> u.getUnitAttachment().getDefense(u.getOwner()));
    return made > 0
        && made
            > expectedLoss(
                mover, targets, units, u -> u.getUnitAttachment().getAttack(u.getOwner()));
  }

  /** The PUs that {@code firing} should cost the owner of {@code targets} in one round. */
  private static double expectedLoss(
      final Mover mover,
      final List<Unit> firing,
      final List<Unit> targets,
      final ToIntFunction<Unit> strength) {
    final List<Unit> canBeHit =
        CollectionUtils.getMatches(targets, t -> firing.stream().anyMatch(f -> canHit(f, t)));
    if (canBeHit.isEmpty()) {
      return 0;
    }
    final double hits =
        firing.stream()
                .filter(f -> canBeHit.stream().anyMatch(t -> canHit(f, t)))
                .mapToInt(strength)
                .sum()
            / (double) mover.data.getDiceSides();
    final double value =
        canBeHit.stream()
            .mapToDouble(
                t ->
                    (double) value(mover, t)
                        / Math.max(1, t.getUnitAttachment().getHitPoints() - t.getHits()))
            .min()
            .orElse(0);
    return Math.min(hits, canBeHit.size()) * value;
  }

  private static boolean canHit(final Unit firing, final Unit target) {
    return !firing.getUnitAttachment().getCanNotTarget().contains(target.getType())
        && (!firing.getUnitAttachment().isHitsOnlySubsAndTransports()
            || AirPatrol.isSubmarine(target)
            || Matches.unitIsSeaTransport().test(target));
  }

  /** What {@code unit} and its cargo cost. */
  private static int value(final Mover mover, final Unit unit) {
    final IntegerMap<UnitType> costs = mover.bridge.getCostsForTuv(unit.getOwner());
    return costs.getInt(unit.getType())
        + unit.getTransporting().stream().mapToInt(u -> costs.getInt(u.getType())).sum();
  }

  private static boolean movesOn(final Mover mover, final Territory sea, final Territory end) {
    return mover.player.isAi()
        || mover
            .bridge
            .getRemotePlayer(mover.player)
            .acceptAction(
                mover.player,
                "Enemies engaged your units in "
                    + sea.getName()
                    + ". Move what is left ("
                    + MyFormatter.unitsToTextNoOwner(mover.units)
                    + ") on to "
                    + end.getName()
                    + "? Otherwise it stops in "
                    + sea.getName()
                    + ".",
                false);
  }

  /** One round of {@code attackers} against {@code defenders}; updates the units on the move. */
  private static void fight(
      final Mover mover,
      final Territory sea,
      final List<Unit> attackers,
      final List<Unit> defenders) {
    final GamePlayer defender = defenders.get(0).getOwner();
    final Map<Unit, Unit> facilities = new HashMap<>();
    mover.units.stream()
        .filter(u -> u.getInPort() != null)
        .forEach(u -> facilities.put(u, u.getInPort()));
    final boolean moves = !mover.start.equals(sea);
    if (moves) {
      final CompositeChange there = new CompositeChange();
      there.add(InPort.leave(facilities.keySet()));
      there.add(ChangeFactory.moveUnits(mover.start, sea, mover.units));
      mover.bridge.addChange(there);
    }

    // apart from the turn's own battles
    final BattleTracker tracker = new BattleTracker();
    final MustFightBattle battle = new MustFightBattle(sea, mover.player, mover.data, tracker);
    battle.setUnits(
        defenders, attackers, List.of(), defender, TerritoryEffectHelper.getEffects(sea));
    battle.setReaction();
    tracker
        .getBattleRecords()
        .addBattle(mover.player, battle.getBattleId(), sea, battle.getBattleType());
    battle.fight(mover.bridge);

    mover.participants.addAll(mover.units);
    mover.participants.addAll(attackers);
    final List<Unit> left = new ArrayList<>();
    final CompositeChange inPort = new CompositeChange();
    for (final Unit u : mover.units) {
      final Unit now = battle.getTransformed(u);
      if (sea.getUnitCollection().contains(now)) {
        left.add(now);
        if (facilities.containsKey(u)) {
          inPort.add(InPort.inPort(now, facilities.get(u)));
        }
      }
    }
    mover.units = left;
    if (left.isEmpty() || !moves) {
      return;
    }
    mover.bridge.addChange(
        new CompositeChange(ChangeFactory.moveUnits(sea, mover.start, left), inPort));
  }

  private static void submerge(
      final IDelegateBridge bridge, final Territory sea, final List<Unit> submarines) {
    final CompositeChange change = new CompositeChange();
    final List<Unit> left =
        CollectionUtils.getMatches(
            submarines, u -> sea.getUnitCollection().contains(u) && !u.getSubmerged());
    left.forEach(
        u -> change.add(ChangeFactory.unitPropertyChange(u, true, Unit.PropertyName.SUBMERGED)));
    if (!left.isEmpty()) {
      bridge.addChange(change);
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              MyFormatter.unitsToText(left) + (left.size() > 1 ? " submerge" : " submerges"), left);
    }
  }
}
