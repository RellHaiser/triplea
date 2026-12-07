package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.StrategicNaval;
import games.strategy.triplea.delegate.SupplyPaths;
import games.strategy.triplea.delegate.TransportTracker;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * Strategic Naval Movement ({@link StrategicNaval}) for the AI. At the start of non-combat
 * movement, after Strategic Rail Movement and before the moves are planned, idle naval transports
 * beside a major Naval Facility take on idle land units from behind the front at that facility,
 * carry them to a naval facility in or beside the player's land zone on the front that most needs
 * defenders, within the turn's capacity, and unload them there.
 */
@UtilityClass
public final class ProStrategicNaval {

  /** A landing: the land zone with the facility, and the sea zone the transport ends in. */
  private record Landing(Territory land, Territory sea, Route route) {}

  /** Makes the moves; returns whether any unit moved. */
  public static boolean move(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    if (!StrategicNaval.inUse(data)
        || StrategicNaval.left(data, player, moveDel.getMovesMade()) < 2) {
      return false;
    }
    final Map<Territory, Integer> distance = ProStrategicRail.enemyDistances(data, player);
    final Map<Territory, Integer> need = ProStrategicRail.frontNeeds(data, player, distance);
    if (need.isEmpty()) {
      return false;
    }
    final SupplyPaths.Supply supply = SupplyPaths.of(data, player);
    final Map<Territory, Integer> value = landingValues(data, player, need, supply);
    if (value.isEmpty()) {
      return false;
    }
    boolean moved = false;
    for (final Unit transport : idleTransports(data, player, supply)) {
      final int left = StrategicNaval.left(data, player, moveDel.getMovesMade());
      if (left < 2 || value.isEmpty()) {
        break;
      }
      final Territory sea = territoryOf(data, transport);
      final List<Unit> aboard = transport.getTransporting(sea);
      final List<Unit> units = new ArrayList<>(aboard);
      units.add(transport);
      final List<Unit> cargo = cargo(data, player, sea, supply, distance);
      if (cargo.isEmpty() && aboard.isEmpty()) {
        continue;
      }
      final Optional<Landing> landing = landing(data, player, units, sea, value, supply, moveDel);
      if (landing.isEmpty()) {
        continue;
      }
      // take on as many as the transport and the capacity allow
      int room = TransportTracker.getAvailableCapacity(transport);
      int places = left - units.size();
      final List<Unit> loaded = new ArrayList<>(aboard);
      for (final Unit u : cargo) {
        final int cost = u.getUnitAttachment().getTransportCost();
        if (places < 1 || cost < 0 || cost > room) {
          continue;
        }
        final Territory from = territoryOf(data, u);
        final Optional<String> error =
            moveDel.performMove(
                new MoveDescription(List.of(u), new Route(from, sea), Map.of(u, transport)));
        if (error.isPresent()) {
          ProLogger.warn("Could not load " + u + " from " + from + ": " + error.get());
          continue;
        }
        loaded.add(u);
        room -= cost;
        places--;
      }
      if (loaded.isEmpty()) {
        continue;
      }
      final List<Unit> moving = new ArrayList<>(loaded);
      moving.add(transport);
      final Optional<String> error =
          moveDel.performMove(new MoveDescription(moving, landing.get().route()));
      if (error.isPresent()) {
        ProLogger.warn(
            "Could not move " + moving + " over " + landing.get().route() + ": " + error.get());
        continue;
      }
      final Optional<String> unload =
          moveDel.performMove(
              new MoveDescription(loaded, new Route(landing.get().sea(), landing.get().land())));
      if (unload.isPresent()) {
        ProLogger.warn(
            "Could not unload " + loaded + " at " + landing.get().land() + ": " + unload);
      }
      ProLogger.info("Moved " + moving + " by Strategic Naval Movement to " + landing.get().land());
      moved = true;
      final Territory land = landing.get().land();
      value.merge(land, -loaded.size(), Integer::sum);
      if (value.get(land) <= 0) {
        value.remove(land);
      }
    }
    return moved;
  }

  /**
   * Where landed units help most: the player's land zones with a usable naval facility on the
   * front, worth their need, or beside a zone on the front, worth that zone's need.
   */
  private static Map<Territory, Integer> landingValues(
      final GameData data,
      final GamePlayer player,
      final Map<Territory, Integer> need,
      final SupplyPaths.Supply supply) {
    final Map<Territory, Integer> out = new LinkedHashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() || !t.isOwnedBy(player) || !supply.land().contains(t)) {
        continue;
      }
      int best = need.getOrDefault(t, 0);
      for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
        best = Math.max(best, need.getOrDefault(n, 0));
      }
      if (best > 0 && hasFacility(data, player, t, supply)) {
        out.put(t, best);
      }
    }
    return out;
  }

  private static boolean hasFacility(
      final GameData data,
      final GamePlayer player,
      final Territory land,
      final SupplyPaths.Supply supply) {
    return data.getMap().getNeighbors(land, Matches.territoryIsWater()).stream()
        .anyMatch(sea -> StrategicNaval.facilityZones(data, player, sea, supply).contains(land));
  }

  /** The player's naval transports that may start a Strategic Naval Movement where they are. */
  private static List<Unit> idleTransports(
      final GameData data, final GamePlayer player, final SupplyPaths.Supply supply) {
    final List<Unit> out = new ArrayList<>();
    for (final Territory sea : data.getMap().getTerritories()) {
      if (!sea.isWater()) {
        continue;
      }
      for (final Unit u : sea.getMatches(Matches.unitIsOwnedBy(player))) {
        if (StrategicNaval.canStart(data, player, u, sea, supply)) {
          out.add(u);
        }
      }
    }
    return out;
  }

  /**
   * The player's idle land units behind the front at the naval facilities facing {@code sea},
   * nearest to an enemy last; a zone with a capital or a factory keeps one.
   */
  private static List<Unit> cargo(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final SupplyPaths.Supply supply,
      final Map<Territory, Integer> distance) {
    final List<Unit> out = new ArrayList<>();
    for (final Territory land : StrategicNaval.facilityZones(data, player, sea, supply)) {
      if (!land.isOwnedBy(player)
          || distance.getOrDefault(land, Integer.MAX_VALUE) < ProStrategicRail.REAR) {
        continue;
      }
      final List<Unit> idle =
          land.getMatches(
              ProStrategicRail.fighting()
                  .and(Matches.unitIsOwnedBy(player))
                  .and(u -> u.getAlreadyMoved().signum() == 0 && !u.getWasInCombat())
                  .and(u -> u.getUnitAttachment().getTransportCost() > 0));
      idle.sort(Comparator.comparingInt(u -> u.getUnitAttachment().getTransportCost()));
      out.addAll(
          idle.subList(
              ProStrategicRail.keepsOne(land) ? Math.min(1, idle.size()) : 0, idle.size()));
    }
    return out;
  }

  /** The most valuable landing the transport can reach, nearest first among equals. */
  private static Optional<Landing> landing(
      final GameData data,
      final GamePlayer player,
      final List<Unit> units,
      final Territory from,
      final Map<Territory, Integer> value,
      final SupplyPaths.Supply supply,
      final IMoveDelegate moveDel) {
    Landing best = null;
    int bestValue = 0;
    for (final Map.Entry<Territory, Integer> e : value.entrySet()) {
      final Territory land = e.getKey();
      for (final Territory sea : data.getMap().getNeighbors(land, Matches.territoryIsWater())) {
        if (sea.equals(from)
            || !StrategicNaval.facilityZones(data, player, sea, supply).contains(land)) {
          continue;
        }
        final Optional<Route> route =
            StrategicNaval.route(data, player, units, from, sea, moveDel.getMovesMade(), supply);
        if (route.isEmpty()) {
          continue;
        }
        if (best == null
            || e.getValue() > bestValue
            || (e.getValue() == bestValue
                && route.get().numberOfSteps() < best.route().numberOfSteps())) {
          best = new Landing(land, sea, route.get());
          bestValue = e.getValue();
        }
      }
    }
    return Optional.ofNullable(best);
  }

  private static Territory territoryOf(final GameData data, final Unit unit) {
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.getUnitCollection().contains(unit)) {
        return t;
      }
    }
    throw new IllegalStateException("unit not on the map: " + unit);
  }
}
