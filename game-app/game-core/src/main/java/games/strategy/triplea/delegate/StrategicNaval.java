package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Strategic Naval Movement (e.g. Global War 1936 rule 11.4.2), on when the property "Strategic
 * Naval Movement Range" is above 0.
 *
 * <p>In non-combat movement, naval transports (with or without their cargo of land units) may move
 * up to that many sea zones (more with technology: TechAbilityAttachment strategicNavalRangeBonus)
 * beyond the sea zone they start in, whatever their movement:
 *
 * <ul>
 *   <li>They start beside a major naval facility (UnitAttachment isMajorNavalFacility) that is
 *       friendly (the player's, a player's that gives it its units, or an ally's), undamaged and in
 *       the player's Supply Paths ({@link SupplyPaths}), in a sea zone holding no units of a player
 *       at war with them, and have not moved this turn.
 *   <li>Every sea zone they cross is in the player's Supply Paths (Naval Supply) and holds no units
 *       of a player at war with them; canals are checked as for any move.
 *   <li>They end beside a friendly naval facility (UnitAttachment supplyRange &gt; 0) in a Supply
 *       Path. They may stop there, take on units from that facility's land zone and go on: all
 *       their legs together cross at most the range. Units loaded this turn must have boarded from
 *       a land zone holding a friendly naval facility facing the sea zone they boarded in.
 *   <li>Cargo is the player's own (or a giver's); a transport carrying another nation's units
 *       cannot move this way.
 *   <li>Units they carry may unload only into a land zone holding a friendly naval facility facing
 *       the sea zone the movement ended in.
 *   <li>Each player may move, each turn, as many units this way as PlayerAttachment
 *       strategicNavalMoves (more with technology: TechAbilityAttachment strategicNavalBonus); each
 *       transport and each unit carried counts once, however many legs it makes. The move uses all
 *       their movement.
 * </ul>
 *
 * <p>A move the transports' own movement allows is an ordinary move; only one it does not is made
 * this way, along the route drawn if it qualifies, otherwise along the shortest one that does.
 *
 * <p>APPROX: closed straits (narrow crossings) and aircraft on Maritime Air Patrol are not
 * modelled; a sea zone holding any unit of a player at war with the mover (naval transports
 * included) blocks the way, where the rule names Surface Warships and surfaced submarines.
 */
@UtilityClass
public final class StrategicNaval {

  public static boolean inUse(final GameState data) {
    return Properties.getStrategicNavalRange(data.getProperties()) > 0;
  }

  /** How many sea zones beyond the start {@code player}'s Strategic Naval Movement crosses. */
  public static int range(final GameData data, final GamePlayer player) {
    return Properties.getStrategicNavalRange(data.getProperties())
        + data.getTechTracker().getStrategicNavalRangeBonus(player);
  }

  /** How many units {@code player} may move by Strategic Naval Movement each turn. */
  public static int capacity(final GameData data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    // rule 14.3.1: KMT's and CCP's once evolved to Major Powers
    final int base =
        pa == null || (pa.getEvolvesAt() > 0 && !pa.isMajorPower())
            ? 0
            : pa.getStrategicNavalMoves();
    return base == 0
        ? 0
        : base
            + data.getTechTracker().getStrategicNavalBonus(player)
            // rule 3.3: strategic objectives' "1 additional Strategic Naval Movement"
            + Objectives.navalBonus(player);
  }

  /** The units moved by Strategic Naval Movement this turn, each once. */
  public static Set<Unit> moved(final Collection<UndoableMove> moves) {
    final Set<Unit> out = new HashSet<>();
    for (final UndoableMove move : moves) {
      if (move.isStrategicNaval()) {
        out.addAll(move.getUnits());
      }
    }
    return out;
  }

  /** How many more units {@code player} may move by Strategic Naval Movement this turn. */
  public static int left(
      final GameData data, final GamePlayer player, final Collection<UndoableMove> moves) {
    return Math.max(0, capacity(data, player) - moved(moves).size());
  }

  /** Whether a unit is a naval transport. */
  public static boolean isTransport(final Unit unit) {
    return Matches.unitIsSeaTransport().test(unit);
  }

  /**
   * Whether a naval transport may start a Strategic Naval Movement where it is: it has not moved,
   * and its sea zone is beside a usable major naval facility and free of enemies.
   */
  public static boolean canStart(
      final GameData data,
      final GamePlayer player,
      final Unit transport,
      final Territory sea,
      final SupplyPaths.Supply supply) {
    return isTransport(transport)
        && movedBy(transport.getOwner(), player)
        && transport.getAlreadyMoved().signum() == 0
        && !transport.getWasInCombat()
        && supply.sea().contains(sea)
        && passable(sea, player)
        && facedByFacility(data, player, sea, supply, true);
  }

  /**
   * The route {@code units} (naval transports and their cargo) would take by Strategic Naval
   * Movement from the drawn route's start to its end, if they may move that way now within the
   * capacity left; empty otherwise.
   */
  public static Optional<Route> route(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route drawn,
      final List<UndoableMove> moves) {
    if (!inUse(data) || drawn.hasNoSteps()) {
      return Optional.empty();
    }
    return route(data, player, units, drawn.getStart(), drawn.getEnd(), drawn, moves, null);
  }

  /**
   * The shortest route {@code units} would take by Strategic Naval Movement from {@code from} to
   * {@code to}, if they may move that way now within the capacity left; empty otherwise.
   */
  public static Optional<Route> route(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Territory from,
      final Territory to,
      final List<UndoableMove> moves) {
    return route(data, player, units, from, to, moves, SupplyPaths.of(data, player));
  }

  /**
   * {@link #route(GameData, GamePlayer, Collection, Territory, Territory, List)} with the player's
   * Supply Paths already known.
   */
  public static Optional<Route> route(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Territory from,
      final Territory to,
      final List<UndoableMove> moves,
      final SupplyPaths.Supply supply) {
    if (!inUse(data) || from.equals(to)) {
      return Optional.empty();
    }
    return route(data, player, units, from, to, null, moves, supply);
  }

  private static Optional<Route> route(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Territory from,
      final Territory to,
      final @Nullable Route drawn,
      final List<UndoableMove> moves,
      final @Nullable SupplyPaths.Supply known) {
    if (units.isEmpty() || !from.isWater() || !to.isWater()) {
      return Optional.empty();
    }
    final List<Unit> transports = units.stream().filter(StrategicNaval::isTransport).toList();
    if (transports.isEmpty()
        || units.stream()
            .anyMatch(u -> !isTransport(u) && !transports.contains(u.getTransportedBy()))
        || units.stream().anyMatch(u -> !movedBy(u.getOwner(), player))
        || units.stream().anyMatch(u -> !from.getUnitCollection().contains(u))) {
      return Optional.empty();
    }
    final SupplyPaths.Supply supply = known != null ? known : SupplyPaths.of(data, player);
    if (!supply.sea().contains(from) || !passable(from, player)) {
      return Optional.empty();
    }
    // each transport starts here, or goes on from where its last leg ended
    int steps = range(data, player);
    for (final Unit transport : transports) {
      if (!units.containsAll(transport.getTransporting(from))) {
        return Optional.empty(); // its cargo goes with it
      }
      final List<UndoableMove> legs = legs(transport, moves);
      if (legs.isEmpty()) {
        if (!canStart(data, player, transport, from, supply)) {
          return Optional.empty();
        }
        continue;
      }
      if (!legs.get(legs.size() - 1).getRoute().getEnd().equals(from)
          || (legs.stream().noneMatch(UndoableMove::isStrategicNaval)
              && !ordinaryLegsStart(data, player, transport, legs, supply))) {
        return Optional.empty();
      }
      steps =
          Math.min(
              steps,
              range(data, player)
                  - legs.stream().mapToInt(m -> m.getRoute().numberOfSteps()).sum());
    }
    for (final Unit u : units) {
      if (!isTransport(u)
          && u.getWasLoadedThisTurn()
          && !boardedAtFacility(data, player, u, moves)) {
        return Optional.empty();
      }
    }
    final Set<Unit> counted = moved(moves);
    final long added = units.stream().filter(u -> !counted.contains(u)).count();
    if (steps < 1 || added > left(data, player, moves)) {
      return Optional.empty();
    }
    if (!facedByFacility(data, player, to, supply, false)) {
      return Optional.empty();
    }
    if (drawn != null && drawn.numberOfSteps() <= steps && isNavalRoute(supply, player, drawn)) {
      return Optional.of(drawn);
    }
    return Optional.ofNullable(search(data, player, supply, from, to, steps));
  }

  /**
   * Why units may not unload along {@code route}, or null: units carried by Strategic Naval
   * Movement this turn may unload only at a friendly naval facility facing the sea zone it ended
   * in.
   */
  public static @Nullable String unloadError(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route,
      final List<UndoableMove> moves) {
    if (!inUse(data) || !route.getStart().isWater() || route.getEnd().isWater()) {
      return null;
    }
    final Set<Unit> movedByNaval = moved(moves);
    final boolean carriedThisWay =
        units.stream()
            .map(Unit::getTransportedBy)
            .anyMatch(t -> t != null && movedByNaval.contains(t));
    if (!carriedThisWay) {
      return null;
    }
    final Territory sea = route.getStart();
    final Territory land = route.getEnd();
    final boolean atFacility =
        land.getUnitCollection().stream()
            .anyMatch(f -> usableFacility(data, player, f, land, sea, false));
    return atFacility
        ? null
        : "Units carried by Strategic Naval Movement may unload only at the naval facility where it"
            + " ended";
  }

  /**
   * A transport's moves from sea zone to sea zone this phase, in order: its legs, ordinary or by
   * Strategic Naval Movement.
   */
  public static List<UndoableMove> legs(final Unit transport, final List<UndoableMove> moves) {
    final List<UndoableMove> out = new ArrayList<>();
    for (final UndoableMove move : moves) {
      final Route r = move.getRoute();
      if (move.getUnits().contains(transport) && r.getStart().isWater() && r.getEnd().isWater()) {
        out.add(move);
      }
    }
    return out;
  }

  /**
   * Whether a transport's ordinary legs this phase may be the start of a Strategic Naval Movement
   * it goes on with: the first began where one may start, the transport had not moved before them
   * nor fought, and every sea zone they crossed is in Naval Supply. (A first leg its own movement
   * allows is an ordinary move, e.g. to a facility where it takes on more units.)
   */
  private static boolean ordinaryLegsStart(
      final GameData data,
      final GamePlayer player,
      final Unit transport,
      final List<UndoableMove> legs,
      final SupplyPaths.Supply supply) {
    final Territory start = legs.get(0).getRoute().getStart();
    final int moved = legs.stream().mapToInt(m -> m.getRoute().numberOfSteps()).sum();
    return transport.getAlreadyMoved().intValue() == moved
        && !transport.getWasInCombat()
        && supply.sea().contains(start)
        && facedByFacility(data, player, start, supply, true)
        && legs.stream().allMatch(m -> isNavalRoute(supply, player, m.getRoute()));
  }

  /**
   * Whether a land zone beside {@code sea} holds a usable naval facility facing it (major only, if
   * {@code major}): friendly, undamaged, enabled, and in a land zone the player's Supply Paths
   * reach.
   */
  public static boolean facedByFacility(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final SupplyPaths.Supply supply,
      final boolean major) {
    for (final Territory land : data.getMap().getNeighbors(sea, Matches.territoryIsLand())) {
      if (!supply.land().contains(land)) {
        continue;
      }
      for (final Unit f : land.getUnits()) {
        if (usableFacility(data, player, f, land, sea, major)) {
          return true;
        }
      }
    }
    return false;
  }

  /** The land zones beside {@code sea} holding a usable naval facility facing it. */
  public static List<Territory> facilityZones(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final SupplyPaths.Supply supply) {
    final List<Territory> out = new ArrayList<>();
    for (final Territory land : data.getMap().getNeighbors(sea, Matches.territoryIsLand())) {
      if (supply.land().contains(land)
          && land.getUnitCollection().stream()
              .anyMatch(f -> usableFacility(data, player, f, land, sea, false))) {
        out.add(land);
      }
    }
    return out;
  }

  private static boolean usableFacility(
      final GameData data,
      final GamePlayer player,
      final Unit facility,
      final Territory land,
      final Territory sea,
      final boolean major) {
    final UnitAttachment ua = facility.getUnitAttachment();
    if (ua.getSupplyRange() <= 0
        || (major && !ua.isMajorNavalFacility())
        || facility.getUnitDamage() > 0
        || !Matches.unitIsNotDisabled().test(facility)
        || !SupplyPaths.friendly(data, facility.getOwner(), player)) {
      return false;
    }
    final List<Territory> seas = facility.getSeaFacing();
    return seas.isEmpty()
        ? data.getMap().getNeighbors(land, Matches.territoryIsWater()).contains(sea)
        : seas.contains(sea);
  }

  /**
   * Whether a unit loaded this turn boarded from a land zone holding a friendly naval facility
   * facing the sea zone it boarded in. One loaded in an earlier phase (combat movement) is taken as
   * having done so.
   */
  private static boolean boardedAtFacility(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final List<UndoableMove> moves) {
    for (int i = moves.size() - 1; i >= 0; i--) {
      final UndoableMove move = moves.get(i);
      final Route r = move.getRoute();
      if (move.getUnits().contains(unit) && !r.getStart().isWater() && r.getEnd().isWater()) {
        final Territory land = r.getStart();
        final Territory sea = r.getEnd();
        return land.getUnitCollection().stream()
            .anyMatch(f -> usableFacility(data, player, f, land, sea, false));
      }
    }
    return true;
  }

  /** Whether every sea zone after the start is in Naval Supply and free of enemies. */
  private static boolean isNavalRoute(
      final SupplyPaths.Supply supply, final GamePlayer player, final Route route) {
    for (final Territory t : route.getSteps()) {
      if (!t.isWater() || !supply.sea().contains(t) || !passable(t, player)) {
        return false;
      }
    }
    return true;
  }

  /** No units of a player at war with {@code player}. */
  private static boolean passable(final Territory sea, final GamePlayer player) {
    return !sea.anyUnitsMatch(Matches.enemyUnit(player));
  }

  /** The player itself, or a player that gives it its units (e.g. the Commonwealth's). */
  private static boolean movedBy(final GamePlayer owner, final GamePlayer player) {
    if (owner == null || owner.isNull()) {
      return false;
    }
    if (owner.equals(player)) {
      return true;
    }
    final PlayerAttachment pa = PlayerAttachment.get(owner);
    return pa != null && pa.getGiveUnitControl().contains(player);
  }

  /** The shortest route of at most {@code steps} sea zones from {@code start} to {@code end}. */
  private static @Nullable Route search(
      final GameData data,
      final GamePlayer player,
      final SupplyPaths.Supply supply,
      final Territory start,
      final Territory end,
      final int steps) {
    final Map<Territory, Territory> previous = new HashMap<>();
    final Map<Territory, Integer> depth = new HashMap<>();
    final Deque<Territory> queue = new ArrayDeque<>();
    depth.put(start, 0);
    queue.add(start);
    while (!queue.isEmpty()) {
      final Territory t = queue.poll();
      if (t.equals(end)) {
        break;
      }
      if (depth.get(t) >= steps) {
        continue;
      }
      for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsWater())) {
        if (!depth.containsKey(n) && supply.sea().contains(n) && passable(n, player)) {
          depth.put(n, depth.get(t) + 1);
          previous.put(n, t);
          queue.add(n);
        }
      }
    }
    if (!depth.containsKey(end)) {
      return null;
    }
    final List<Territory> path = new ArrayList<>();
    for (Territory t = end; t != null; t = previous.get(t)) {
      path.add(t);
    }
    Collections.reverse(path);
    return new Route(path);
  }
}
