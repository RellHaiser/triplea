package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.Screening;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Landings behind a sea battle with screening ({@link Screening}): the transports are held back as
 * a continuing force, all other units there are the screening force, and the troops land when it
 * has won.
 */
@UtilityClass
public final class ProScreening {

  /** Whether the planned landing has to wait for a screening battle. */
  static boolean hasToWait(final GameData data, final GamePlayer player, final Route route) {
    return route.isSeaUnload()
        && Screening.inUse(data)
        && !Screening.landingBlockers(route.getStart(), player).isEmpty();
  }

  /** The end of combat movement: holds back the transports; returns the landings to make later. */
  public static List<MoveDescription> hold(
      final GameData data,
      final GamePlayer player,
      final List<MoveDescription> landings,
      final IMoveDelegate moveDel) {
    final List<MoveDescription> out = new ArrayList<>();
    for (final MoveDescription landing : landings) {
      final Set<Unit> transports = new LinkedHashSet<>();
      landing.getUnits().stream()
          .map(Unit::getTransportedBy)
          .filter(Objects::nonNull)
          .forEach(transports::add);
      // others must be there to fight
      final boolean screened =
          landing
              .getRoute()
              .getStart()
              .anyUnitsMatch(
                  Matches.unitIsOwnedBy(player)
                      .and(Matches.unitHasAttackValueOfAtLeast(1))
                      .and(Matches.unitIsLand().negate())
                      .and(u -> !transports.contains(u) && !Screening.isDesignated(u)));
      if (transports.isEmpty() || !screened) {
        continue;
      }
      moveDel
          .continuingForce(transports, true)
          .ifPresentOrElse(
              error -> ProLogger.warn("Could not hold back " + transports + ": " + error),
              () -> out.add(landing));
    }
    return out;
  }

  /** The continuing move: lands the troops whose transports may move on. */
  public static void land(final List<MoveDescription> landings, final IMoveDelegate moveDel) {
    for (final MoveDescription landing : landings) {
      final Route route = landing.getRoute();
      final List<Unit> units =
          landing.getUnits().stream()
              .filter(
                  u ->
                      route.getStart().getUnitCollection().contains(u)
                          && u.getTransportedBy() != null
                          && Screening.mayMoveOn(u.getTransportedBy()))
              .toList();
      if (!units.isEmpty()) {
        moveDel
            .performMove(new MoveDescription(units, route))
            .ifPresent(
                error ->
                    ProLogger.warn("Could not land " + units + " over " + route + ": " + error));
      }
    }
  }
}
