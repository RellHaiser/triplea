package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.battle.IBattle;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.CollectionUtils;

/**
 * Warships designated as escorts or raiders (e.g. Global War 1936 rules 9.4.4 and 9.4.5), on when a
 * unit type has UnitAttachment canBeRaider (Battlecruisers). Their owner designates them in combat
 * movement ({@link games.strategy.triplea.delegate.remote.IMoveDelegate#designate}).
 *
 * <ul>
 *   <li>Escort (Unit property escort): any surface warship at sea that does not attack, after its
 *       movement. It attacks no one and bombards nothing. It stays one until it moves, goes in port
 *       or is taken off, at any time in its owner's turn.
 *   <li>Raider (Unit property raider): a unit with canBeRaider at sea, before or after its
 *       movement. It is taken off only at the beginning of combat movement, before any move (or
 *       while it has not moved since it was designated), so a raider cannot go in port. It has no
 *       Naval Supply penalty ({@link FacilityMovement}) and interdicts ({@link Interdiction}).
 *   <li>Enemies may ignore both when moving into or through their sea zone, in either movement
 *       phase, and when attacking other units there ({@link
 *       games.strategy.triplea.delegate.battle.Engagement}); with every carrier there ignored, its
 *       aircraft are too.
 *   <li>A raider slips through sea zones with enemy warships in combat movement: in each a
 *       Battlecruiser die roll, when it moves in. When it loses, its move ends there, and they
 *       fight.
 *   <li>A raider attacks naval units alone.
 *   <li>The Battlecruiser die roll: each side rolls a die, the higher total wins, and a tie is
 *       rolled again. The raider adds 6, its opponent 1 for each surface warship and 4 for each
 *       aircraft with an attack value in the sea zone; each adds its technology's raiderRollBonus
 *       (Radar).
 * </ul>
 */
@UtilityClass
public final class EscortsAndRaiders {

  /** What a ship is designated as. */
  public enum Role {
    NONE,
    ESCORT,
    RAIDER
  }

  /** The values of Unit property raider. */
  private static final int NEW_RAIDER = 1;

  private static final int RAIDER = 2;

  private static final int RAIDER_BONUS = 6;
  private static final int WARSHIP_BONUS = 1;
  private static final int AIRCRAFT_BONUS = 4;

  /** Ties are rolled again; with dice that never differ (tests), the raider loses. */
  private static final int MOST_ROLLS = 50;

  public static boolean inUse(final GameState data) {
    return data.getUnitTypeList().stream().anyMatch(t -> t.getUnitAttachment().isCanBeRaider());
  }

  public static boolean isRaider(final Unit unit) {
    return unit.getRaider() > 0;
  }

  public static Role role(final Unit unit) {
    return isRaider(unit) ? Role.RAIDER : unit.isEscort() ? Role.ESCORT : Role.NONE;
  }

  /** The ship is neither escort nor raider any more; an empty change when it was not. */
  static Change clear(final Unit unit) {
    final CompositeChange change = new CompositeChange();
    if (unit.isEscort()) {
      change.add(ChangeFactory.unitPropertyChange(unit, false, Unit.PropertyName.ESCORT));
    }
    if (isRaider(unit)) {
      change.add(ChangeFactory.unitPropertyChange(unit, 0, Unit.PropertyName.RAIDER));
    }
    return change;
  }

  /** {@code units} have moved: escorts are escorts no more, and raiders stay raiders. */
  static Change moved(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    for (final Unit u : units) {
      if (u.isEscort()) {
        change.add(ChangeFactory.unitPropertyChange(u, false, Unit.PropertyName.ESCORT));
      }
      if (u.getRaider() == NEW_RAIDER) {
        change.add(ChangeFactory.unitPropertyChange(u, RAIDER, Unit.PropertyName.RAIDER));
      }
    }
    return change;
  }

  /** An escort that moved and then became a raider stays a raider when its move is undone. */
  static Change undone(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    units.stream()
        .filter(u -> u.isEscort() && isRaider(u))
        .forEach(
            u -> change.add(ChangeFactory.unitPropertyChange(u, false, Unit.PropertyName.ESCORT)));
    return change;
  }

  /** A new turn of {@code player}: its raiders are taken off only before its first move. */
  static Change startTurn(final GameState data, final GamePlayer player) {
    final CompositeChange change = new CompositeChange();
    for (final Territory t : data.getMap().getTerritories()) {
      t.getMatches(u -> u.isOwnedBy(player) && u.getRaider() == NEW_RAIDER)
          .forEach(
              u ->
                  change.add(
                      ChangeFactory.unitPropertyChange(u, RAIDER, Unit.PropertyName.RAIDER)));
    }
    return change;
  }

  /**
   * Why {@code player} cannot designate {@code unit} in {@code sea} as {@code role} now, in its
   * movement; null when it can.
   *
   * @param anyMoves whether the player has moved anything in this phase
   */
  public static @Nullable String designateError(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final Territory sea,
      final Role role,
      final boolean anyMoves) {
    if (!inUse(data)) {
      return "There are no escorts and raiders in this game";
    }
    if (!unit.isOwnedBy(player)) {
      return "Only your own ships can be designated";
    }
    final Role now = role(unit);
    if (role == now) {
      return null;
    }
    final boolean combatMove = GameStepPropertiesHelper.isCombatMove(data);
    if (now == Role.RAIDER && unit.getRaider() != NEW_RAIDER && (!combatMove || anyMoves)) {
      return "A raider is taken off its designation only at the beginning of combat movement";
    }
    if (role == Role.NONE) {
      return null;
    }
    if (!combatMove) {
      return "Escorts and raiders are designated in combat movement";
    }
    if (!sea.isWater() || InPort.isInPort(unit)) {
      return "Only ships at sea can be escorts or raiders";
    }
    final List<Unit> attackers = attackers(AbstractMoveDelegate.getBattleTracker(data), sea);
    if (role == Role.ESCORT) {
      if (!unit.getUnitAttachment().isSurfaceWarship()) {
        return "Only surface warships can be escorts";
      }
      if (ConvoyRaids.isRaiding(unit)) {
        return "Ships that raid convoys cannot be escorts";
      }
      if (!ShipLimits.mayEscortIn(data, player, sea)) {
        return player.getName().replace('_', ' ')
            + "'s ships may not escort there until its income reaches "
            + PlayerAttachment.get(player).getShipsFreeFrom()
            + " IPP";
      }
      return attackers.contains(unit) ? "Ships that attack cannot be escorts" : null;
    }
    if (!unit.getUnitAttachment().isCanBeRaider()) {
      return "Only Battlecruisers can be raiders";
    }
    return attackers.contains(unit) && attackers.size() > 1
        ? "A raider cannot attack together with other units"
        : null;
  }

  /** {@code unit} in {@code sea} becomes {@code role}, with the movement that gives it. */
  static Change designate(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final Territory sea,
      final Role role) {
    final CompositeChange change = new CompositeChange();
    final boolean raiderChanges = (role == Role.RAIDER) != isRaider(unit);
    if (unit.isEscort() != (role == Role.ESCORT)) {
      change.add(
          ChangeFactory.unitPropertyChange(unit, role == Role.ESCORT, Unit.PropertyName.ESCORT));
    }
    if (raiderChanges) {
      change.add(
          ChangeFactory.unitPropertyChange(
              unit, role == Role.RAIDER ? NEW_RAIDER : 0, Unit.PropertyName.RAIDER));
      if (FacilityMovement.inUse(data) && Matches.unitHasNotMoved().test(unit)) {
        final int bonus =
            FacilityMovement.bonus(
                data,
                player,
                unit,
                sea,
                SupplyPaths.of(data, player),
                Properties.getUnitsMayGiveBonusMovement(data.getProperties()),
                role == Role.RAIDER);
        if (bonus != unit.getBonusMovement()) {
          change.add(
              ChangeFactory.unitPropertyChange(unit, bonus, Unit.PropertyName.BONUS_MOVEMENT));
        }
      }
    }
    return change;
  }

  /** The enemy units in {@code sea} that {@code player}'s units may ignore in combat movement. */
  public static Set<Unit> ignorable(final Territory sea, final GamePlayer player) {
    return ignorable(sea, player, true);
  }

  /**
   * The enemy units in {@code sea} that {@code player}'s units may ignore.
   *
   * @param patrols whether these include aircraft on patrol ({@link AirPatrol})
   */
  public static Set<Unit> ignorable(
      final Territory sea, final GamePlayer player, final boolean patrols) {
    final Set<Unit> out = new HashSet<>();
    if (sea.isWater()) {
      out.addAll(sea.getMatches(u -> role(u) != Role.NONE && Matches.enemyUnit(player).test(u)));
    }
    if (!out.isEmpty()) {
      out.addAll(aircraftOf(sea.getMatches(Matches.enemyUnit(player)), out));
    }
    if (patrols && sea.isWater()) {
      out.addAll(sea.getMatches(u -> AirPatrol.isOnPatrol(u) && Matches.enemyUnit(player).test(u)));
    }
    return out;
  }

  /** The carriers' aircraft among {@code enemies}, when {@code ships} has all their carriers. */
  public static List<Unit> aircraftOf(final Collection<Unit> enemies, final Set<Unit> ships) {
    final List<Unit> carriers = CollectionUtils.getMatches(enemies, Matches.unitIsCarrier());
    return !carriers.isEmpty() && ships.containsAll(carriers)
        ? CollectionUtils.getMatches(
            enemies, Matches.unitIsAir().and(u -> !AirPatrol.isOnPatrol(u)))
        : List.of();
  }

  /** The enemy warships in {@code sea} that a raider of {@code player} has to slip by. */
  private static List<Unit> inTheWay(final Territory sea, final GamePlayer player) {
    return sea.getMatches(
        u ->
            u.getUnitAttachment().isSurfaceWarship()
                && role(u) == Role.NONE
                && Matches.enemyUnit(player).test(u));
  }

  /** Whether the move, in combat movement, is a raider slipping through enemy sea zones. */
  public static boolean maySlipThrough(final Collection<Unit> units) {
    return units.size() == 1 && isRaider(units.iterator().next());
  }

  /**
   * Moves a raider along {@code route}, with a Battlecruiser die roll in each sea zone on the way
   * that has enemy warships; returns the route up to where it was caught, or all of it.
   *
   * @return null when there is nothing to slip through
   */
  static @Nullable Route slipThrough(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    if (!maySlipThrough(units)
        || route.getMiddleSteps().stream().allMatch(t -> inTheWay(t, player).isEmpty())) {
      return null;
    }
    final Unit raider = units.iterator().next();
    final List<Territory> steps = new ArrayList<>();
    final StringBuilder report = new StringBuilder();
    Route reached = route;
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " raider slips from "
                + route.getStart().getName()
                + " towards "
                + route.getEnd().getName(),
            List.of(raider));
    for (final Territory t : route.getMiddleSteps()) {
      steps.add(t);
      final List<Unit> warships = inTheWay(t, player);
      if (warships.isEmpty()) {
        continue;
      }
      final boolean slips =
          raiderWinsRoll(
              bridge,
              raider,
              warships.get(0).getOwner(),
              t.getMatches(Matches.enemyUnit(player)),
              t);
      report.append(
          slips
              ? "The raider slips through " + t.getName() + ".\n"
              : "The raider is caught in " + t.getName() + ".\n");
      if (!slips) {
        reached = new Route(route.getStart(), steps);
        break;
      }
    }
    bridge
        .getDisplayChannelBroadcaster()
        .reportMessageToPlayers(
            List.of(player), List.of(), report.toString().trim(), "Battlecruiser die roll");
    return reached;
  }

  /** The Battlecruiser die roll of {@code raider} against {@code opponents} in {@code where}. */
  public static boolean raiderWinsRoll(
      final IDelegateBridge bridge,
      final Unit raider,
      final GamePlayer opponent,
      final Collection<Unit> opponents,
      final Territory where) {
    final GamePlayer owner = raider.getOwner();
    final int bonus = raiderBonus(bridge.getData(), raider);
    final int opponentBonus = opponentBonus(bridge.getData(), opponents);
    for (int i = 0; i < MOST_ROLLS; i++) {
      final int roll = roll(bridge, owner, where);
      final int opponentRoll = roll(bridge, opponent, where);
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              String.format(
                  "Battlecruiser die roll in %s: %s %d + %d = %d, %s %d + %d = %d",
                  where.getName(),
                  owner.getName(),
                  roll,
                  bonus,
                  roll + bonus,
                  opponent.getName(),
                  opponentRoll,
                  opponentBonus,
                  opponentRoll + opponentBonus));
      if (roll + bonus != opponentRoll + opponentBonus) {
        return roll + bonus > opponentRoll + opponentBonus;
      }
    }
    return false;
  }

  /** The chance that {@code raider} wins the Battlecruiser die roll against {@code opponents}. */
  public static double chanceToSlip(
      final GameData data, final Unit raider, final Collection<Unit> opponents) {
    final int lead = raiderBonus(data, raider) - opponentBonus(data, opponents);
    int wins = 0;
    int ties = 0;
    for (int a = 0; a < data.getDiceSides(); a++) {
      for (int b = 0; b < data.getDiceSides(); b++) {
        if (a + lead > b) {
          wins++;
        } else if (a + lead == b) {
          ties++;
        }
      }
    }
    // ties are rolled again
    return (double) wins / (data.getDiceSides() * data.getDiceSides() - ties);
  }

  private static int roll(
      final IDelegateBridge bridge, final GamePlayer player, final Territory where) {
    return bridge
            .getRandom(
                bridge.getData().getDiceSides(),
                1,
                player,
                DiceType.COMBAT,
                player.getName() + " Battlecruiser die roll in " + where.getName())[0]
        + 1;
  }

  static int raiderBonus(final GameData data, final Unit raider) {
    return RAIDER_BONUS + data.getTechTracker().getRaiderRollBonus(raider.getOwner());
  }

  /** The modifiers of a raider's opponents; of several owners, the best technology counts. */
  static int opponentBonus(final GameData data, final Collection<Unit> opponents) {
    final int warships =
        CollectionUtils.countMatches(opponents, u -> u.getUnitAttachment().isSurfaceWarship());
    final int aircraft =
        CollectionUtils.countMatches(
            opponents,
            u -> Matches.unitIsAir().test(u) && u.getUnitAttachment().getAttack(u.getOwner()) > 0);
    final int technology =
        opponents.stream()
            .map(Unit::getOwner)
            .distinct()
            .mapToInt(p -> data.getTechTracker().getRaiderRollBonus(p))
            .max()
            .orElse(0);
    return warships * WARSHIP_BONUS + aircraft * AIRCRAFT_BONUS + technology;
  }

  /**
   * Why {@code units} cannot attack at the end of {@code route}: a raider attacks naval units
   * alone; null when they can.
   */
  public static @Nullable String attackError(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final Territory end = route.getEnd();
    if (!end.isWater() || !inUse(data)) {
      return null;
    }
    final Set<Unit> ignorable = ignorable(end, player);
    if (!end.anyUnitsMatch(
        Matches.enemyUnit(player)
            .and(Matches.unitIsSea())
            .and(Matches.unitIsSubmerged().negate())
            .and(u -> !ignorable.contains(u)))) {
      return null;
    }
    final Set<Unit> together =
        new HashSet<>(attackers(AbstractMoveDelegate.getBattleTracker(data), end));
    together.addAll(units);
    return together.size() > 1 && together.stream().anyMatch(EscortsAndRaiders::isRaider)
        ? "A raider cannot attack naval units together with other units"
        : null;
  }

  private static List<Unit> attackers(final BattleTracker tracker, final Territory sea) {
    final IBattle battle = tracker.getPendingBattle(sea, BattleType.NORMAL);
    return battle == null
        ? List.of()
        : CollectionUtils.getMatches(battle.getAttackingUnits(), u -> !ConvoyRaids.isRaiding(u));
  }

  /** The escorts in {@code sea} that protect what {@code sender} sends against {@code enemy}. */
  static List<Unit> escorts(
      final GameState data, final Territory sea, final GamePlayer sender, final GamePlayer enemy) {
    return protecting(data, sea, sender, enemy, Unit::isEscort);
  }

  /** The {@code units} in {@code sea} on {@code sender}'s side against {@code enemy}. */
  static List<Unit> protecting(
      final GameState data,
      final Territory sea,
      final GamePlayer sender,
      final GamePlayer enemy,
      final Predicate<Unit> units) {
    return sea.getMatches(
        u ->
            units.test(u)
                && !u.isOwnedBy(enemy)
                && sameAlliance(data, u.getOwner(), sender)
                && !sameAlliance(data, u.getOwner(), enemy));
  }

  private static boolean sameAlliance(
      final GameState data, final GamePlayer a, final GamePlayer b) {
    return a.equals(b)
        || data.getRelationshipTracker().isAllied(a, b)
        || data.getAllianceTracker().getAlliancesPlayerIsIn(a).stream()
            .anyMatch(data.getAllianceTracker().getAlliancesPlayerIsIn(b)::contains);
  }
}
