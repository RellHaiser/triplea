package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.delegate.ConvoyRaids;
import games.strategy.triplea.delegate.EscortsAndRaiders;
import games.strategy.triplea.delegate.EscortsAndRaiders.Role;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.formatter.MyFormatter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
 * </ul>
 *
 * <p>An AI engages when some of its units moved in to attack, or when its attack values add up to
 * at least the enemy's defense values. An AI's raider always slips away when it can.
 */
@UtilityClass
final class Engagement {

  static boolean inUse(final GameData data, final Territory t) {
    return t.isWater() && (EscortsAndRaiders.inUse(data) || ConvoyRaids.inUse(data));
  }

  /** Whether combat is being set up, rather than a change of relations in another phase. */
  static boolean isCombat(final GameData data) {
    return GameStep.isBattleStepName(data.getSequence().getStep().getName());
  }

  /** {@code present}, the player's units in the sea zone, without those that do not attack. */
  static List<Unit> attackers(
      final BattleTracker tracker, final Territory t, final List<Unit> present) {
    final IBattle battle = tracker.getPendingBattle(t, IBattle.BattleType.NORMAL);
    if (battle instanceof MustFightBattle mustFight) {
      mustFight.leaveOut(
          CollectionUtils.getMatches(battle.getAttackingUnits(), ConvoyRaids::isRaiding));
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
    return out;
  }

  private static boolean isDesignated(final Unit unit) {
    return EscortsAndRaiders.role(unit) != Role.NONE;
  }

  /** Whether {@code attackers}, who share {@code t} with {@code enemies}, attack them. */
  static boolean attacks(
      final IDelegateBridge bridge,
      final Territory t,
      final Collection<Unit> attackers,
      final Collection<Unit> enemies) {
    if (!isCombat(bridge.getData())) {
      return false;
    }
    final Set<Unit> ignorable = EscortsAndRaiders.ignorable(t, bridge.getGamePlayer());
    final List<Unit> others = CollectionUtils.getMatches(enemies, u -> !ignorable.contains(u));
    if (!others.isEmpty()
        && attackers.stream()
            .flatMap(u -> u.getUnloaded().stream())
            .anyMatch(Unit::getWasUnloadedInCombatPhase)) {
      return true;
    }
    if (attackers.stream().noneMatch(Engagement::canAttack)) {
      return false;
    }
    return bridge.getGamePlayer().isAi()
        ? isFavoured(attackers, others.isEmpty() ? enemies : others)
        : bridge.getRemotePlayer().selectAttackUnits(t);
  }

  private static boolean canAttack(final Unit unit) {
    return unit.getUnitAttachment().getAttack(unit.getOwner()) > 0;
  }

  private static boolean isFavoured(
      final Collection<Unit> attackers, final Collection<Unit> defenders) {
    final int attack =
        attackers.stream().mapToInt(u -> u.getUnitAttachment().getAttack(u.getOwner())).sum();
    final int defense =
        defenders.stream().mapToInt(u -> u.getUnitAttachment().getDefense(u.getOwner())).sum();
    return attack > 0 && attack >= defense;
  }

  /**
   * Settles which escorts and raiders take part in {@code battle}; returns whether no enemy is left
   * to fight.
   */
  static boolean settle(final IDelegateBridge bridge, final MustFightBattle battle) {
    final Territory t = battle.getTerritory();
    final GamePlayer attacker = battle.getAttacker();
    final List<Unit> enemies =
        CollectionUtils.getMatches(
            battle.getDefendingUnits(), u -> EscortsAndRaiders.role(u) != Role.NONE);
    if (enemies.isEmpty() || !isCombat(bridge.getData())) {
      return false;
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
    battle.setNotEngaged(ignored);
    return battle.getDefendingUnits().stream().allMatch(Matches.unitIsInfrastructure());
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
