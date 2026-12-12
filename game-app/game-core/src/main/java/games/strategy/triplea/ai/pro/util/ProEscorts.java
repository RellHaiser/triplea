package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.AbstractMoveDelegate;
import games.strategy.triplea.delegate.ConvoyLines;
import games.strategy.triplea.delegate.ConvoyRaids;
import games.strategy.triplea.delegate.EscortsAndRaiders;
import games.strategy.triplea.delegate.EscortsAndRaiders.Role;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * {@link EscortsAndRaiders} for the AI. At the start of combat movement it takes its ships off
 * their designations, since the plans treat them as any other ships. After its combat moves, lone
 * Battlecruisers without a port become raiders, and cheap warships on its alliance's convoy lines
 * become escorts where enemy submarines are near.
 */
@UtilityClass
public final class ProEscorts {

  /** The most escorts the AI wants in a sea zone, its allies' included. */
  private static final int ESCORTS = 2;

  /** How many sea zones away enemy submarines call for escorts. */
  private static final int SUBMARINE_RANGE = 4;

  /** At the start of combat movement, before any move. */
  public static void clear(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    if (!EscortsAndRaiders.inUse(data)) {
      return;
    }
    final List<Unit> ships = new ArrayList<>();
    for (final Territory sea : data.getMap().getTerritories()) {
      ships.addAll(
          sea.getMatches(u -> u.isOwnedBy(player) && EscortsAndRaiders.role(u) != Role.NONE));
    }
    designate(moveDel, ships, Role.NONE);
  }

  /** At the end of combat movement. */
  public static void designate(
      final GameData data,
      final GamePlayer player,
      final IntegerMap<UnitType> values,
      final IMoveDelegate moveDel) {
    if (!EscortsAndRaiders.inUse(data)) {
      return;
    }
    final Predicate<Unit> warship = u -> u.getUnitAttachment().isSurfaceWarship();
    for (final Territory sea : data.getMap().getTerritories()) {
      if (!sea.isWater()
          || !sea.anyUnitsMatch(Matches.unitIsOwnedBy(player).and(warship))
          || AbstractMoveDelegate.getBattleTracker(data).hasPendingNonBombingBattle(sea)) {
        continue;
      }
      final List<Unit> friends =
          sea.getMatches(Matches.isUnitAllied(player).and(Matches.unitIsSea()));
      if (friends.size() == 1) {
        final Unit ship = friends.get(0);
        if (EscortsAndRaiders.isRaider(ship)) {
          continue;
        }
        if (ship.getUnitAttachment().isCanBeRaider()
            && (ship.hasMoved() || InPort.ports(data, player, ship, sea).isEmpty())) {
          designate(moveDel, friends, Role.RAIDER);
          continue;
        }
      }
      // enemies may ignore escorts to attack the ships they are with
      if (friends.stream().anyMatch(Matches.unitIsSeaTransport().or(Matches.unitIsCarrier()))
          || !hasFriendlyLine(data, player, sea)
          || !hasSubmarinesNear(data, player, sea)) {
        continue;
      }
      final int wanted = ESCORTS - (int) friends.stream().filter(Unit::isEscort).count();
      final List<Unit> escorts =
          friends.stream()
              .filter(u -> u.isOwnedBy(player) && warship.test(u))
              .filter(u -> EscortsAndRaiders.role(u) == Role.NONE && !ConvoyRaids.isRaiding(u))
              .sorted(Comparator.comparingInt(u -> values.getInt(u.getType())))
              .limit(Math.max(0, wanted))
              .toList();
      designate(moveDel, escorts, Role.ESCORT);
    }
  }

  private static boolean hasFriendlyLine(
      final GameData data, final GamePlayer player, final Territory sea) {
    return ConvoyLines.in(data, sea).stream()
        .anyMatch(
            line ->
                line.isOpen()
                    && line.value() > 0
                    && (line.owner().equals(player) || line.owner().isAllied(player)));
  }

  private static boolean hasSubmarinesNear(
      final GameData data, final GamePlayer player, final Territory sea) {
    final Predicate<Unit> submarine =
        Matches.enemyUnit(player).and(u -> u.getUnitAttachment().isCanInterdict());
    return sea.anyUnitsMatch(submarine)
        || data.getMap().getNeighbors(sea, SUBMARINE_RANGE, Matches.territoryIsWater()).stream()
            .anyMatch(t -> t.anyUnitsMatch(submarine));
  }

  private static void designate(
      final IMoveDelegate moveDel, final Collection<Unit> ships, final Role role) {
    if (ships.isEmpty()) {
      return;
    }
    final Optional<String> error = moveDel.designate(ships, role);
    if (error.isPresent()) {
      ProLogger.warn("Could not designate " + ships + " as " + role + ": " + error.get());
    }
  }
}
