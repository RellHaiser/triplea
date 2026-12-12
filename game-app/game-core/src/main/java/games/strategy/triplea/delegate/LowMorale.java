package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.DependentBattle;
import games.strategy.triplea.delegate.power.calculator.CombatValue;
import games.strategy.triplea.delegate.power.calculator.PowerStrengthAndRolls;
import games.strategy.triplea.delegate.power.calculator.UnitPowerStrengthAndRolls;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Low Morale (e.g. Global War 1936 rule 15.7, KMT), for a player with PlayerAttachment lowMorale
 * (unit types) and lowMoraleRoll, until it is a Major Power:
 *
 * <ul>
 *   <li>In every round of a battle it attacks, each such unit whose attack die shows lowMoraleRoll
 *       or more goes back to the land zone it attacked from, before the defender's hits are
 *       assigned: it cannot be a casualty (the user's reading, 2026-12-11).
 *   <li>Into a land zone without defending units, the units roll at the move, in each such zone
 *       they enter; one that rolls lowMoraleRoll or more stops in the zone before it. A zone none
 *       reach is not taken. Such a move cannot be undone (the user's reading).
 *   <li>Attacking the land zones it shared under a treaty that has ended (rule 6.6: "If KMT breaks
 *       the truce"), such units there are eliminated on lowMoraleRoll or more.
 * </ul>
 *
 * <p>APPROX: units that landed from the sea, or attack where they stood, do not go back; with Low
 * Luck the units roll a die of their own. The attack die is each unit's first die.
 */
@UtilityClass
public final class LowMorale {

  /** Whether {@code player} suffers Low Morale now. */
  public static boolean applies(final @Nullable GamePlayer player) {
    if (player == null || player.isNull()) {
      return false;
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null
        && !pa.getLowMorale().isEmpty()
        && pa.getLowMoraleRoll() > 0
        && !pa.isMajorPower();
  }

  /** Whether {@code unit} suffers Low Morale now. */
  public static boolean subject(final Unit unit) {
    return applies(unit.getOwner())
        && PlayerAttachment.get(unit.getOwner()).getLowMorale().contains(unit.getType().getName());
  }

  private static boolean fails(final GamePlayer player, final int zeroBasedDie) {
    return zeroBasedDie + 1 >= PlayerAttachment.get(player).getLowMoraleRoll();
  }

  private static String name(final GamePlayer player) {
    return player.getName().replace('_', ' ');
  }

  /**
   * After the attacker's dice in a battle round: the units that rolled lowMoraleRoll or more go
   * back to the land zones they attacked from.
   */
  public static void afterAttackRoll(
      final IDelegateBridge bridge,
      final BattleState battle,
      final Collection<Unit> firing,
      final DiceRoll dice,
      final CombatValue combatValue) {
    final GamePlayer attacker = battle.getPlayer(BattleState.Side.OFFENSE);
    if (!applies(attacker) || !(battle instanceof DependentBattle dependent)) {
      return;
    }
    final Collection<Unit> alive =
        battle.filterUnits(BattleState.UnitBattleFilter.ALIVE, BattleState.Side.OFFENSE);
    final List<Unit> subjects =
        firing.stream().filter(u -> subject(u) && alive.contains(u)).toList();
    if (subjects.isEmpty()) {
      return;
    }
    final GameData data = bridge.getData();
    final Map<Unit, Integer> rolled = new HashMap<>();
    final boolean lowLuck =
        Properties.getLowLuck(data.getProperties()) || Properties.getSameLuck(data.getProperties());
    if (!lowLuck) {
      // the dice follow the active units, each its rolls in turn
      int index = 0;
      for (final UnitPowerStrengthAndRolls u :
          PowerStrengthAndRolls.build(firing, combatValue).getActiveUnits()) {
        if (index < dice.getRolls().size() && subjects.contains(u.getUnit())) {
          rolled.put(u.getUnit(), dice.getRolls().get(index).getValue());
        }
        index += u.getRolls();
      }
    }
    final List<Unit> unrolled = subjects.stream().filter(u -> !rolled.containsKey(u)).toList();
    if (!unrolled.isEmpty()) {
      final int[] own =
          bridge.getRandom(
              data.getDiceSides(),
              unrolled.size(),
              attacker,
              DiceType.COMBAT,
              name(attacker) + " Low Morale in " + battle.getBattleSite().getName());
      for (int i = 0; i < own.length; i++) {
        rolled.put(unrolled.get(i), own[i]);
      }
    }
    if (battle.getStatus().isHeadless()) {
      // the battle calculator's units are in no land zone: they only leave the battle
      final Set<Unit> amphibious = battle.getAmphibiousAttackers();
      final List<Unit> gone =
          subjects.stream()
              .filter(u -> fails(attacker, rolled.get(u)) && !amphibious.contains(u))
              .toList();
      if (!gone.isEmpty()) {
        battle.retreatUnits(BattleState.Side.OFFENSE, gone);
      }
      return;
    }
    final Map<Territory, List<Unit>> back = new LinkedHashMap<>();
    for (final Unit u : subjects) {
      if (!fails(attacker, rolled.get(u))) {
        continue;
      }
      final Territory from = origin(dependent, u);
      if (from != null && !from.isWater() && !from.equals(battle.getBattleSite())) {
        back.computeIfAbsent(from, k -> new ArrayList<>()).add(u);
      }
    }
    if (back.isEmpty()) {
      return;
    }
    final CompositeChange change = new CompositeChange();
    for (final Map.Entry<Territory, List<Unit>> e : back.entrySet()) {
      change.add(ChangeFactory.moveUnits(battle.getBattleSite(), e.getKey(), e.getValue()));
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              "Low Morale: "
                  + MyFormatter.unitsToTextNoOwner(e.getValue())
                  + " rolled "
                  + PlayerAttachment.get(attacker).getLowMoraleRoll()
                  + " or more and go back to "
                  + e.getKey().getName(),
              new ArrayList<>(e.getValue()));
      battle.retreatUnits(BattleState.Side.OFFENSE, e.getValue());
    }
    bridge.addChange(change);
  }

  private static @Nullable Territory origin(final DependentBattle battle, final Unit unit) {
    for (final Map.Entry<Territory, Collection<Unit>> e : battle.getAttackingFromMap().entrySet()) {
      if (e.getValue().contains(unit)) {
        return e.getKey();
      }
    }
    return null;
  }

  /**
   * What Low Morale did to a move: whether any dice were rolled, and the units that stop, by the
   * index in the route of the zone they stop in.
   */
  public record MoveOutcome(boolean rolled, Map<Integer, List<Unit>> stops) {}

  /**
   * A combat move by {@code player}: in each land zone without defending units it enters, its units
   * suffering Low Morale roll.
   */
  public static MoveOutcome atMove(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final MoveDescription move,
      final Set<GamePlayer> newEnemies) {
    final Map<Integer, List<Unit>> stops = new TreeMap<>();
    final Route route = move.getRoute();
    if (!applies(player) || route.getStart().isWater()) {
      return new MoveOutcome(false, stops);
    }
    boolean rolled = false;
    final List<Unit> left =
        new ArrayList<>(
            move.getUnits().stream()
                .filter(u -> subject(u) && u.getTransportedBy() == null)
                .toList());
    final GameData data = bridge.getData();
    final List<Territory> all = route.getAllTerritories();
    for (int i = 1; i < all.size() && !left.isEmpty(); i++) {
      final Territory t = all.get(i);
      if (!attacksEmpty(data, player, t, newEnemies)) {
        continue;
      }
      final int[] dice =
          bridge.getRandom(
              data.getDiceSides(),
              left.size(),
              player,
              DiceType.COMBAT,
              name(player) + " Low Morale attacking " + t.getName());
      rolled = true;
      final List<Unit> stopped = new ArrayList<>();
      for (int d = 0; d < dice.length; d++) {
        if (fails(player, dice[d])) {
          stopped.add(left.get(d));
        }
      }
      bridge
          .getHistoryWriter()
          .startEvent(
              String.format(
                  "%s Low Morale attacking %s, without defending units: %s%s",
                  name(player),
                  t.getName(),
                  MyFormatter.asDice(dice),
                  stopped.isEmpty()
                      ? ""
                      : "; "
                          + MyFormatter.unitsToTextNoOwner(stopped)
                          + " stay in "
                          + all.get(i - 1).getName()),
              stopped.isEmpty() ? null : new ArrayList<>(stopped));
      if (!stopped.isEmpty()) {
        stops.put(i - 1, stopped);
        left.removeAll(stopped);
      }
    }
    return new MoveOutcome(rolled, stops);
  }

  /** Whether moving into {@code t} attacks it, with no units there to defend it. */
  private static boolean attacksEmpty(
      final GameState data,
      final GamePlayer player,
      final Territory t,
      final Set<GamePlayer> newEnemies) {
    if (t.isWater()) {
      return false;
    }
    final GamePlayer owner = t.getOwner();
    final boolean attacked =
        owner == null || owner.isNull() || player.isAtWar(owner) || newEnemies.contains(owner);
    return attacked
        && !t.anyUnitsMatch(
            u ->
                !u.getUnitAttachment().isInfrastructure()
                    && (player.isAtWar(u.getOwner()) || newEnemies.contains(u.getOwner())));
  }

  /**
   * Rule 6.6: {@code player} attacks a land zone it shared under a treaty that has ended; its units
   * there suffering Low Morale that roll lowMoraleRoll or more are eliminated. Returns the units
   * left to attack.
   */
  public static List<Unit> atSharedZone(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Territory zone,
      final List<Unit> attackers) {
    if (!applies(player)) {
      return attackers;
    }
    final List<Unit> subjects = attackers.stream().filter(LowMorale::subject).toList();
    if (subjects.isEmpty()) {
      return attackers;
    }
    final int[] dice =
        bridge.getRandom(
            bridge.getData().getDiceSides(),
            subjects.size(),
            player,
            DiceType.COMBAT,
            name(player) + " Low Morale breaking the truce in " + zone.getName());
    final List<Unit> lost = new ArrayList<>();
    for (int d = 0; d < dice.length; d++) {
      if (fails(player, dice[d])) {
        lost.add(subjects.get(d));
      }
    }
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            "Low Morale: "
                + MyFormatter.asDice(dice)
                + (lost.isEmpty()
                    ? ""
                    : "; " + MyFormatter.unitsToTextNoOwner(lost) + " are eliminated"),
            lost.isEmpty() ? null : new ArrayList<>(lost));
    if (lost.isEmpty()) {
      return attackers;
    }
    bridge.addChange(ChangeFactory.removeUnits(zone, lost));
    final List<Unit> out = new ArrayList<>(attackers);
    out.removeAll(lost);
    return out;
  }
}
