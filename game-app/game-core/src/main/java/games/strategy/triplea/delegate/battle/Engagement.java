package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.ConvoyRaids;
import games.strategy.triplea.delegate.EscortsAndRaiders;
import games.strategy.triplea.delegate.EscortsAndRaiders.Role;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.Screening;
import games.strategy.triplea.formatter.MyFormatter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.CollectionUtils;

/**
 * Who fights whom at sea with {@link EscortsAndRaiders} (e.g. Global War 1936 rules 9.4.4, 9.4.5
 * and "Sharing Sea Zones"), settled when the battles are set up, at the start of combat:
 *
 * <ul>
 *   <li>Escorts and ships that raid convoys ({@link ConvoyRaids}) do not attack, and a raider does
 *       not join other units' attacks.
 *   <li>Units that share a sea zone with enemies, where none moved in to attack, fight only if
 *       their owner chooses to. After unloading troops into combat from there they must.
 *   <li>The attacker chooses whether to engage the escorts, all or none, and each raider. An
 *       engaged raider makes a Battlecruiser die roll; if it wins, its owner may let it slip away:
 *       it stays in the sea zone, out of the battle.
 *   <li>With Maritime Air Patrols ({@link AirPatrol}, rules 9.3.1 and 10.7): the attacker chooses
 *       whether its aircraft on patrol attack. Defending ones may decline when no attacking
 *       aircraft has an attack value, unless they engaged the attackers as they moved in ({@link
 *       ReactionCombat}). Defending submarines may decline when no attacking aircraft is on patrol,
 *       staying in the sea zone; if they join, every attacker can hit them. Those that may decline
 *       do when no other unit defends: they had their choice during movement. Submarines that moved
 *       in by themselves need not attack.
 * </ul>
 *
 * <p>An AI engages when some of its units moved in to attack, or when its attack values add up to
 * at least the enemy's defense values. An AI's raider always slips away when it can. Its aircraft
 * on patrol attack what they can hit when they and those that moved in are the stronger side; its
 * aircraft and submarines that may decline do, unless the defense is the stronger side.
 */
@UtilityClass
final class Engagement {

  static boolean inUse(final GameData data, final Territory t) {
    return t.isWater()
        && (EscortsAndRaiders.inUse(data) || ConvoyRaids.inUse(data) || AirPatrol.inUse(data));
  }

  /** Whether combat is being set up, rather than a change of relations in another phase. */
  static boolean isCombat(final GameData data) {
    return GameStep.isBattleStepName(data.getSequence().getStep().getName())
        || Screening.isContinuingMove(data);
  }

  /** {@code present}, the player's units in the sea zone, without those that do not attack. */
  static List<Unit> attackers(
      final IDelegateBridge bridge,
      final BattleTracker tracker,
      final Territory t,
      final List<Unit> present) {
    final IBattle battle = tracker.getPendingBattle(t, IBattle.BattleType.NORMAL);
    if (battle instanceof MustFightBattle mustFight) {
      mustFight.leaveOut(
          CollectionUtils.getMatches(
              battle.getAttackingUnits(),
              // an aircraft on patrol may have been removed for want of a landing spot
              u -> ConvoyRaids.isRaiding(u) || !t.getUnitCollection().contains(u)));
    }
    final List<Unit> moved = battle == null ? List.of() : List.copyOf(battle.getAttackingUnits());
    if (moved.stream().anyMatch(EscortsAndRaiders::isRaider) && moved.size() == 1) {
      return new ArrayList<>(moved);
    }
    final List<Unit> out =
        CollectionUtils.getMatches(present, u -> !u.isEscort() && !ConvoyRaids.isRaiding(u));
    final List<Unit> raiders = CollectionUtils.getMatches(out, EscortsAndRaiders::isRaider);
    if (!raiders.isEmpty()) {
      out.removeAll(raiders);
      if (out.stream().allMatch(Matches.unitIsInfrastructure())) {
        out.add(raiders.get(0));
      }
    }
    if (battle instanceof MustFightBattle mustFight) {
      mustFight.leaveOut(
          CollectionUtils.getMatches(moved, u -> !out.contains(u) && isDesignated(u)));
    }
    if (battle instanceof MustFightBattle mustFight
        && AirPatrol.inUse(bridge.getData())
        && isCombat(bridge.getData())) {
      // submarines that moved in by themselves may ignore the enemies
      final List<Unit> movedIn = List.copyOf(battle.getAttackingUnits());
      if (!movedIn.isEmpty()
          && movedIn.stream().allMatch(AirPatrol::isSubmarine)
          && !bridge.getGamePlayer().isAi()
          && !bridge.getRemotePlayer().selectAttackUnits(t)) {
        mustFight.leaveOut(movedIn);
        out.removeAll(movedIn);
      }
    }
    final List<Unit> patrols = CollectionUtils.getMatches(out, AirPatrol::isOnPatrol);
    if (!patrols.isEmpty()
        && isCombat(bridge.getData())
        && !patrolsAttack(bridge, t, patrols, moved)) {
      out.removeAll(patrols);
      if (battle instanceof MustFightBattle mustFight) {
        mustFight.leaveOut(patrols);
      }
    }
    return out;
  }

  /** Whether the player's {@code patrols} in {@code t} attack the enemies there. */
  private static boolean patrolsAttack(
      final IDelegateBridge bridge,
      final Territory t,
      final List<Unit> patrols,
      final List<Unit> moved) {
    final GamePlayer player = bridge.getGamePlayer();
    final List<Unit> enemies =
        t.getMatches(Matches.enemyUnit(player).and(Matches.unitIsNotInfrastructure()));
    if (enemies.isEmpty()) {
      return false;
    }
    if (!player.isAi()) {
      return bridge
          .getRemotePlayer()
          .acceptAction(
              enemies.get(0).getOwner(),
              "Attack the enemies in "
                  + t.getName()
                  + " ("
                  + MyFormatter.unitsToText(enemies)
                  + ") with your aircraft on Maritime Air Patrol ("
                  + MyFormatter.unitsToTextNoOwner(patrols)
                  + ")?",
              false);
    }
    if (!canHitAny(patrols, enemies)) {
      return false;
    }
    // submarines cannot hit the aircraft
    final List<Unit> dangers = CollectionUtils.getMatches(enemies, u -> !AirPatrol.isSubmarine(u));
    final Set<Unit> together = new HashSet<>(patrols);
    together.addAll(moved);
    return dangers.isEmpty() || isFavoured(together, dangers);
  }

  /** Whether one of {@code aircraft} can hit one of {@code enemies}. */
  private static boolean canHitAny(
      final Collection<Unit> aircraft, final Collection<Unit> enemies) {
    return aircraft.stream()
        .anyMatch(
            u ->
                canAttack(u)
                    && (!u.getUnitAttachment().isHitsOnlySubsAndTransports()
                        || enemies.stream().anyMatch(AirPatrol::isSubmarine)
                        || enemies.stream().allMatch(Matches.unitIsSeaTransport())));
  }

  private static boolean isDesignated(final Unit unit) {
    return EscortsAndRaiders.role(unit) != Role.NONE;
  }

  /**
   * Whether {@code attackers}, who share {@code t} with {@code enemies}, attack them. When only
   * those on patrol do, whose owner has already chosen to, the others are removed.
   */
  static boolean attacks(
      final IDelegateBridge bridge,
      final Territory t,
      final Collection<Unit> attackers,
      final Collection<Unit> enemies) {
    if (!isCombat(bridge.getData())) {
      return false;
    }
    final boolean patrols = attackers.stream().anyMatch(AirPatrol::isOnPatrol);
    if (attackers.stream().anyMatch(u -> !AirPatrol.isOnPatrol(u))
        && othersAttack(bridge, t, attackers, enemies)) {
      return true;
    }
    attackers.removeIf(u -> !AirPatrol.isOnPatrol(u));
    return patrols;
  }

  private static boolean othersAttack(
      final IDelegateBridge bridge,
      final Territory t,
      final Collection<Unit> attackers,
      final Collection<Unit> enemies) {
    final Set<Unit> ignorable =
        new HashSet<>(EscortsAndRaiders.ignorable(t, bridge.getGamePlayer()));
    if (AirPatrol.inUse(bridge.getData())) {
      // an amphibious assault may be made past them
      ignorable.addAll(CollectionUtils.getMatches(enemies, AirPatrol::isSubmarine));
    }
    final List<Unit> others = CollectionUtils.getMatches(enemies, u -> !ignorable.contains(u));
    if (!others.isEmpty()
        && attackers.stream()
            .flatMap(u -> u.getUnloaded().stream())
            .anyMatch(Unit::getWasUnloadedInCombatPhase)) {
      return true;
    }
    if (attackers.stream().noneMatch(u -> canAttack(u) && !AirPatrol.isOnPatrol(u))) {
      return false;
    }
    final List<Unit> fighting =
        CollectionUtils.getMatches(
            others.isEmpty() ? enemies : others, u -> !willDecline(u, attackers));
    if (AirPatrol.inUse(bridge.getData()) && fighting.isEmpty()) {
      // nothing here but aircraft on patrol and submarines, which do not fight alone
      return false;
    }
    return bridge.getGamePlayer().isAi()
        ? isFavoured(attackers, fighting)
        : bridge.getRemotePlayer().selectAttackUnits(t);
  }

  /** Whether {@code defender} may decline to fight {@code attackers}. */
  private static boolean willDecline(final Unit defender, final Collection<Unit> attackers) {
    return AirPatrol.isOnPatrol(defender)
        ? !AirPatrol.isEngaged(defender)
            && attackers.stream().noneMatch(u -> Matches.unitIsAir().test(u) && canAttack(u))
        : AirPatrol.isSubmarine(defender)
            && AirPatrol.inUse(defender.getData())
            && attackers.stream().noneMatch(AirPatrol::isOnPatrol);
  }

  private static boolean canAttack(final Unit unit) {
    return unit.getUnitAttachment().getAttack(unit.getOwner()) > 0;
  }

  private static boolean isFavoured(
      final Collection<Unit> attackers, final Collection<Unit> defenders) {
    return isFavoured(attackers, defenders, false);
  }

  /** Whether the attack values reach the defense values, or with {@code defense} the reverse. */
  private static boolean isFavoured(
      final Collection<Unit> attackers,
      final Collection<Unit> defenders,
      final boolean defenseIsFavoured) {
    final int attack =
        attackers.stream().mapToInt(u -> u.getUnitAttachment().getAttack(u.getOwner())).sum();
    final int defense =
        defenders.stream().mapToInt(u -> u.getUnitAttachment().getDefense(u.getOwner())).sum();
    return defenseIsFavoured ? defense > 0 && defense >= attack : attack > 0 && attack >= defense;
  }

  /** Settles which enemies take part in {@code battle}; returns whether none is left to fight. */
  static boolean settle(final IDelegateBridge bridge, final MustFightBattle battle) {
    if (!isCombat(bridge.getData())) {
      return false;
    }
    final Set<Unit> ignored = ignoredShips(bridge, battle);
    ignored.addAll(declining(bridge, battle, ignored));
    if (ignored.isEmpty()) {
      return false;
    }
    battle.setNotEngaged(ignored);
    return battle.getDefendingUnits().stream().allMatch(Matches.unitIsInfrastructure());
  }

  /** The defending aircraft on patrol and submarines that decline to fight. */
  private static Set<Unit> declining(
      final IDelegateBridge bridge, final MustFightBattle battle, final Set<Unit> ignored) {
    final Set<Unit> out = new HashSet<>();
    final Collection<Unit> attackers = battle.getAttackingUnits();
    final List<Unit> defenders =
        CollectionUtils.getMatches(
            battle.getDefendingUnits(),
            Matches.unitIsNotInfrastructure().and(u -> !ignored.contains(u)));
    final List<Unit> mayDecline =
        CollectionUtils.getMatches(defenders, u -> willDecline(u, attackers));
    // submarines choose first: aircraft on patrol do not fight alone
    final List<Unit> submarines =
        CollectionUtils.getMatches(mayDecline, u -> !AirPatrol.isOnPatrol(u));
    final List<Unit> aircraft = CollectionUtils.getMatches(mayDecline, AirPatrol::isOnPatrol);
    final boolean anyShips = attackers.stream().anyMatch(Matches.unitIsSea());
    for (final List<Unit> units : List.of(submarines, aircraft)) {
      final Map<GamePlayer, List<Unit>> byOwner =
          units.stream()
              .collect(
                  Collectors.groupingBy(Unit::getOwner, LinkedHashMap::new, Collectors.toList()));
      byOwner.forEach(
          (owner, own) -> {
            final List<Unit> sure = new ArrayList<>(defenders);
            sure.removeAll(out);
            final boolean canJoin =
                units == submarines
                    ? anyShips
                        && defenders.stream()
                            .anyMatch(u -> !AirPatrol.isSubmarine(u) && !aircraft.contains(u))
                    : sure.stream().anyMatch(u -> !aircraft.contains(u));
            if (!canJoin || !joins(bridge, battle, owner, own, sure)) {
              out.addAll(own);
              bridge
                  .getHistoryWriter()
                  .startEvent(
                      MyFormatter.unitsToText(own)
                          + " in "
                          + battle.getTerritory().getName()
                          + (own.size() > 1 ? " decline combat" : " declines combat"),
                      new ArrayList<>(own));
            }
          });
    }
    return out;
  }

  /** Whether {@code units}, which may decline, join the other {@code defenders}. */
  private static boolean joins(
      final IDelegateBridge bridge,
      final MustFightBattle battle,
      final GamePlayer owner,
      final List<Unit> units,
      final List<Unit> defenders) {
    final Collection<Unit> attackers = battle.getAttackingUnits();
    if (owner.isAi()) {
      return (!AirPatrol.isOnPatrol(units.get(0)) || canHitAny(units, attackers))
          && isFavoured(attackers, defenders, true);
    }
    return bridge
        .getRemotePlayer(owner)
        .acceptAction(
            battle.getAttacker(),
            battle.getAttacker().getName()
                + " attacks in "
                + battle.getTerritory().getName()
                + " with "
                + MyFormatter.unitsToTextNoOwner(attackers)
                + ". Join the battle with your "
                + MyFormatter.unitsToTextNoOwner(units)
                + "? They may decline it."
                + (AirPatrol.isOnPatrol(units.get(0))
                    ? ""
                    : " If they join, all attacking units can hit them, and after the first round"
                        + " they submerge."),
            false);
  }

  /** The escorts and raiders among the defenders that stay out, and their carriers' aircraft. */
  private static Set<Unit> ignoredShips(
      final IDelegateBridge bridge, final MustFightBattle battle) {
    final Territory t = battle.getTerritory();
    final GamePlayer attacker = battle.getAttacker();
    final List<Unit> enemies =
        CollectionUtils.getMatches(
            battle.getDefendingUnits(), u -> EscortsAndRaiders.role(u) != Role.NONE);
    if (enemies.isEmpty()) {
      return new HashSet<>();
    }
    final Collection<Unit> attackers = battle.getAttackingUnits();
    final boolean movedIn =
        attackers.stream().anyMatch(u -> u.getAlreadyMoved().compareTo(BigDecimal.ZERO) > 0);
    bridge
        .getHistoryWriter()
        .startEvent(
            attacker.getName() + " meets escorts or raiders in " + t.getName(),
            new ArrayList<>(enemies));
    final Set<Unit> ignored = new HashSet<>();
    final List<Unit> escorts = CollectionUtils.getMatches(enemies, Unit::isEscort);
    if (!escorts.isEmpty()
        && !engages(
            bridge,
            attackers,
            movedIn,
            escorts,
            "Engage the escorts in "
                + t.getName()
                + " ("
                + MyFormatter.unitsToText(escorts)
                + ")?")) {
      ignored.addAll(escorts);
      bridge
          .getHistoryWriter()
          .addChildToEvent(attacker.getName() + " ignores the escorts", new ArrayList<>(escorts));
    }
    for (final Unit raider : CollectionUtils.getMatches(enemies, EscortsAndRaiders::isRaider)) {
      final String name = raider.getOwner().getName() + " raider";
      if (!engages(
          bridge,
          attackers,
          movedIn,
          List.of(raider),
          "Engage the " + name + " in " + t.getName() + "?")) {
        ignored.add(raider);
        bridge
            .getHistoryWriter()
            .addChildToEvent(attacker.getName() + " ignores the " + name, List.of(raider));
      } else if (EscortsAndRaiders.raiderWinsRoll(bridge, raider, attacker, attackers, t)
          && slipsAway(bridge, raider, t)) {
        ignored.add(raider);
        bridge.getHistoryWriter().addChildToEvent("The " + name + " slips away", List.of(raider));
      }
    }
    ignored.addAll(EscortsAndRaiders.aircraftOf(battle.getDefendingUnits(), ignored));
    return ignored;
  }

  private static boolean engages(
      final IDelegateBridge bridge,
      final Collection<Unit> attackers,
      final boolean movedIn,
      final Collection<Unit> ships,
      final String question) {
    if (attackers.stream().noneMatch(Engagement::canAttack)) {
      return false;
    }
    final GamePlayer player = bridge.getGamePlayer();
    return player.isAi()
        ? movedIn || isFavoured(attackers, ships)
        : bridge
            .getRemotePlayer()
            .acceptAction(ships.iterator().next().getOwner(), question, false);
  }

  private static boolean slipsAway(
      final IDelegateBridge bridge, final Unit raider, final Territory t) {
    final GamePlayer owner = raider.getOwner();
    return owner.isAi()
        || bridge
            .getRemotePlayer(owner)
            .acceptAction(
                bridge.getGamePlayer(),
                "Your raider in "
                    + t.getName()
                    + " won the Battlecruiser die roll against "
                    + bridge.getGamePlayer().getName()
                    + ". Let it slip away?",
                false);
  }
}
