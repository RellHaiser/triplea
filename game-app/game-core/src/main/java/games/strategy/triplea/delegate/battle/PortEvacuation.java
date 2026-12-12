package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.ShipCrews;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;

/**
 * Ships leaving a facility that has just been damaged (e.g. Global War 1936 rule 11.5): its owner
 * may at once move up to 3 of the ships in port ({@link InPort}) out, to sea zones it faces. They
 * fight the attacking player's units there if those include a surface warship. Ships that stay may
 * not leave until the facility is repaired.
 */
@UtilityClass
public class PortEvacuation {

  private static final int MAX_SHIPS = 3;

  /** The undamaged facilities in {@code land} with ships in port. */
  static List<Unit> undamagedWithShips(final Territory land) {
    return new ArrayList<>(
        land.getMatches(f -> f.getUnitDamage() == 0 && !shipsThatCanLeave(f, land).isEmpty()));
  }

  private static List<Unit> shipsThatCanLeave(final Unit facility, final Territory land) {
    return land
        .getMatches(
            u ->
                Matches.unitIsSea().test(u)
                    && InPort.isInPort(u)
                    && facility.equals(u.getInPort())
                    && u.getSkeletonCrew() == 0)
        .stream()
        .sorted(
            Comparator.comparing((Unit u) -> u.getType().getName())
                .thenComparing(u -> u.getId().toString()))
        .toList();
  }

  /** {@code facility} in {@code land} was undamaged before the current player attacked it. */
  public static void attacked(
      final BattleTracker battleTracker,
      final IDelegateBridge bridge,
      final Unit facility,
      final Territory land) {
    final GamePlayer owner = facility.getOwner();
    if (facility.getUnitDamage() == 0 || owner.isNull()) {
      return;
    }
    int left = MAX_SHIPS;
    for (final Territory sea : InPort.seas(bridge.getData(), facility, land)) {
      final List<Unit> possible = shipsThatCanLeave(facility, land);
      if (left == 0 || possible.isEmpty()) {
        return;
      }
      final Collection<Unit> leaving =
          owner.isAi()
              ? choose(battleTracker, sea, land, possible, left)
              : ask(bridge, owner, facility, land, sea, possible, left);
      if (!leaving.isEmpty()) {
        left -= leaving.size();
        leave(battleTracker, bridge, owner, leaving, land, sea);
      }
    }
  }

  /** An AI saves the most valuable ships from a land zone under attack, if the way is clear. */
  private static Collection<Unit> choose(
      final BattleTracker battleTracker,
      final Territory sea,
      final Territory land,
      final List<Unit> ships,
      final int max) {
    if (battleTracker.getPendingBattle(land, BattleType.NORMAL) == null) {
      return List.of();
    }
    return ships.stream()
        .filter(ship -> !sea.anyUnitsMatch(isEnemyWarship(ship.getOwner())))
        .sorted(
            Comparator.comparingInt((Unit u) -> -u.getUnitAttachment().getHitPoints())
                .thenComparingInt(u -> -u.getUnitAttachment().getDefense(u.getOwner())))
        .limit(max)
        .toList();
  }

  private static Collection<Unit> ask(
      final IDelegateBridge bridge,
      final GamePlayer owner,
      final Unit facility,
      final Territory land,
      final Territory sea,
      final List<Unit> possible,
      final int max) {
    final String message =
        String.format(
            "The %s in %s is damaged. Move up to %d ships out of port to %s?",
            facility.getType().getName(), land.getName(), max, sea.getName());
    while (true) {
      final Collection<Unit> chosen =
          AbstractBattle.getRemote(owner, bridge)
              .selectUnitsQuery(sea, new ArrayList<>(possible), message);
      if (chosen == null) {
        return List.of();
      }
      if (chosen.size() <= max && possible.containsAll(chosen)) {
        return List.copyOf(chosen);
      }
    }
  }

  private static Predicate<Unit> isEnemyWarship(final GamePlayer player) {
    return Matches.enemyUnit(player).and(u -> u.getUnitAttachment().isSurfaceWarship());
  }

  private static void leave(
      final BattleTracker battleTracker,
      final IDelegateBridge bridge,
      final GamePlayer owner,
      final Collection<Unit> ships,
      final Territory land,
      final Territory sea) {
    final Collection<Unit> moving = InPort.withCargo(ships, land);
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            String.format(
                "%s moves %d ships out of the damaged port to %s",
                owner.getName(), ships.size(), sea.getName()),
            new ArrayList<>(ships));
    final CompositeChange change = new CompositeChange();
    change.add(ShipCrews.goWith(ships, land));
    change.add(InPort.leave(moving));
    change.add(ChangeFactory.moveUnits(land, sea, moving));
    bridge.addChange(change);
    final GamePlayer attacker = bridge.getGamePlayer();
    final List<Unit> attackers = sea.getMatches(Matches.unitIsOwnedBy(attacker));
    if (ships.stream().anyMatch(u -> u.getOwner().isAtWar(attacker))
        && attackers.stream().anyMatch(u -> u.getUnitAttachment().isSurfaceWarship())) {
      for (final IBattle battle : battleTracker.getPendingBattles(BattleType.NORMAL)) {
        if (battle instanceof MustFightBattle landBattle) {
          landBattle.removeBombardingUnits(attackers);
        }
      }
      BattleDelegate.defendersArrived(battleTracker, bridge, sea, owner);
    }
  }
}
