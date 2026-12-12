package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Crews of ships in port ({@link InPort}) defending their land zone (e.g. Global War 1936 rule
 * 11.5), for ship types with UnitAttachment crewInPort, the unit the crew fights as.
 *
 * <p>A ship's crew is a unit in its land zone from the start of the combat movement of each player
 * its owner and the zone's are at war with, to the end of that player's combat; it goes with a ship
 * that leaves port. If it is lost, the ship has a skeleton crew ({@link Unit#getSkeletonCrew()}):
 * it stays in port, takes no action and has no crew to send ashore until the end of its owner's
 * next place step, in a turn that it began so.
 */
@UtilityClass
public final class ShipCrews {

  private static final int LOST = 1;
  private static final int LOST_BEFORE_TURN = 2;

  public static boolean inUse(final GameState data) {
    return data.getUnitTypeList().stream()
        .anyMatch(t -> !t.getUnitAttachment().getCrewInPort().isEmpty());
  }

  /** Whether the ship has a crew to send ashore. */
  public static boolean hasCrew(final Unit ship) {
    return InPort.isInPort(ship)
        && ship.getSkeletonCrew() == 0
        && ship.getCrewAshore() == null
        && !ship.getUnitAttachment().getCrewInPort().isEmpty();
  }

  /** The unit type the ship's crew fights as. */
  public static UnitType crewType(final Unit ship) {
    return ship.getUnitAttachment().getCrewInPort().iterator().next();
  }

  /** Start of {@code player}'s combat movement: its enemies' crews go ashore. */
  static void goAshore(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final CompositeChange change = new CompositeChange();
    final List<Unit> crews = new ArrayList<>();
    for (final Territory land : data.getMap().getTerritories()) {
      if (land.isWater()) {
        continue;
      }
      for (final Unit ship : land.getMatches(InPort::isInPort)) {
        if (ship.isOwnedBy(player)) {
          if (ship.getSkeletonCrew() == LOST) {
            change.add(skeletonCrew(ship, LOST_BEFORE_TURN));
          }
        } else if (hasCrew(ship)
            && ship.getOwner().isAtWar(player)
            && land.getOwner().isAtWar(player)) {
          final Unit crew = crewType(ship).create(1, ship.getOwner()).get(0);
          crews.add(crew);
          change.add(ChangeFactory.addUnits(land, List.of(crew)));
          change.add(crewAshore(ship, crew));
        }
      }
    }
    if (!crews.isEmpty()) {
      bridge.getHistoryWriter().startEvent("Crews of ships in port are ready to defend", crews);
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  /** The crews of {@code ships}, which leave {@code land} or are sunk there, go with them. */
  public static Change goWith(final Collection<Unit> ships, final Territory land) {
    final CompositeChange change = new CompositeChange();
    for (final Unit ship : ships) {
      final Unit crew = ship.getCrewAshore();
      if (crew != null) {
        if (land.getUnits().contains(crew)) {
          change.add(ChangeFactory.removeUnits(land, List.of(crew)));
        }
        change.add(crewAshore(ship, null));
      }
    }
    return change;
  }

  /** End of a player's combat: crews return to their ships; those lost leave skeleton crews. */
  public static void goAboard(final IDelegateBridge bridge) {
    final CompositeChange change = new CompositeChange();
    final List<Unit> skeletons = new ArrayList<>();
    for (final Territory land : bridge.getData().getMap().getTerritories()) {
      for (final Unit ship : land.getMatches(u -> u.getCrewAshore() != null)) {
        if (!land.getUnits().contains(ship.getCrewAshore())) {
          skeletons.add(ship);
          change.add(skeletonCrew(ship, LOST));
        }
        change.add(goWith(List.of(ship), land));
      }
    }
    if (!skeletons.isEmpty()) {
      bridge.getHistoryWriter().startEvent("Ships in port left with skeleton crews", skeletons);
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  /** End of {@code player}'s place step: ships that began the turn with skeleton crews get one. */
  static void reinforce(final IDelegateBridge bridge, final GamePlayer player) {
    final CompositeChange change = new CompositeChange();
    final List<Unit> ships = new ArrayList<>();
    for (final Territory t : bridge.getData().getMap().getTerritories()) {
      ships.addAll(
          t.getMatches(
              u -> u.getSkeletonCrew() == LOST_BEFORE_TURN && player.equals(u.getOwner())));
    }
    if (!ships.isEmpty()) {
      ships.forEach(ship -> change.add(skeletonCrew(ship, 0)));
      bridge.getHistoryWriter().startEvent("Skeleton crews in port are reinforced", ships);
      bridge.addChange(change);
    }
  }

  private static Change skeletonCrew(final Unit ship, final int value) {
    return ChangeFactory.unitPropertyChange(ship, value, Unit.PropertyName.SKELETON_CREW);
  }

  private static Change crewAshore(final Unit ship, final @Nullable Unit crew) {
    return ChangeFactory.unitPropertyChange(ship, crew, Unit.PropertyName.CREW_ASHORE);
  }
}
