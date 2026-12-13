package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Strategic Rail Movement (e.g. Global War 1936 rules 11.2, 11.2.1), on when the property
 * "Strategic Rail Capacities" names the map's rail regions and their capacities.
 *
 * <p>In non-combat movement, land and air units that have not moved this turn may move any distance
 * along railroads and rivers (TerritoryAttachment railroads, rivers) into land zones the player has
 * possessed since the start of the turn (its own, or a player's that gives it its units) and that
 * hold no units of a player not allied with it. A railroad step between zones of different gauge
 * (TerritoryAttachment broadGauge) needs technology (TechAbilityAttachment crossesRailGauges). The
 * move uses all the units' movement.
 *
 * <p>Each player may move, each turn, as many units by rail in a region (TerritoryAttachment
 * railRegion) as the region's capacity, more with technology (TechAbilityAttachment
 * railCapacityBonus); a unit uses capacity in every region its route touches.
 *
 * <p>A move the units' own movement allows is an ordinary move; only one it does not is made by
 * rail, along the route drawn if that follows railroads and rivers, otherwise along the one that
 * touches fewest regions.
 */
@UtilityClass
public final class StrategicRail {

  /** A step from one land zone to the next. */
  private record Cost(int regions, int steps) implements Comparable<Cost> {
    @Override
    public int compareTo(final Cost o) {
      return Comparator.comparingInt(Cost::regions).thenComparingInt(Cost::steps).compare(this, o);
    }
  }

  public static boolean inUse(final GameState data) {
    return !capacities(data).isEmpty();
  }

  /** Each rail region's capacity, from the property "Strategic Rail Capacities". */
  public static Map<String, Integer> capacities(final GameState data) {
    final String value = Properties.getStrategicRailCapacities(data.getProperties());
    final Map<String, Integer> out = new LinkedHashMap<>();
    if (value == null || value.isBlank()) {
      return out;
    }
    final String[] s = value.split(":");
    for (int i = 0; i + 1 < s.length; i += 2) {
      out.put(s[i].trim(), Integer.parseInt(s[i + 1].trim()));
    }
    return out;
  }

  /** The rail region a territory is in, or null. */
  public static @Nullable String region(final Territory t) {
    return TerritoryAttachment.get(t).map(TerritoryAttachment::getRailRegion).orElse(null);
  }

  /** How many units {@code player} may move by rail in {@code region} each turn. */
  public static int capacity(final GameData data, final GamePlayer player, final String region) {
    final Integer base = capacities(data).get(region);
    return base == null
        ? 0
        : base
            + data.getTechTracker().getRailCapacityBonus(player)
            // rule 3.3: strategic objectives' "1 additional Strategic Rail Movement"
            + Objectives.railBonus(player, region);
  }

  /** The regions a route touches. */
  public static Set<String> regions(final Route route) {
    final Set<String> out = new LinkedHashSet<>();
    for (final Territory t : route.getAllTerritories()) {
      final String region = region(t);
      if (region != null) {
        out.add(region);
      }
    }
    return out;
  }

  /** The capacity this turn's rail moves have used, by region. */
  public static IntegerMap<String> used(final Collection<UndoableMove> moves) {
    final IntegerMap<String> out = new IntegerMap<>();
    for (final UndoableMove move : moves) {
      if (move.isStrategicRail()) {
        for (final String region : regions(move.getRoute())) {
          out.add(region, move.getUnits().size());
        }
      }
    }
    return out;
  }

  /** The capacity {@code player} has left this turn in each region. */
  public static Map<String, Integer> left(
      final GameData data, final GamePlayer player, final Collection<UndoableMove> moves) {
    final IntegerMap<String> used = used(moves);
    final Map<String, Integer> out = new LinkedHashMap<>();
    for (final String region : capacities(data).keySet()) {
      out.put(
          region,
          Math.max(
              0,
              capacity(data, player, region)
                  - used.getInt(region)
                  // rule 15.3: factories moved by rail this turn (Factory Movement)
                  - FactoryMoves.railUsed(player, region)));
    }
    return out;
  }

  /**
   * Whether a unit may move by rail now: the player's land or air unit that can move, not carried,
   * not moved this turn (in either sequence of a Blitzkrieg turn, and not in its first, rule 15.1).
   */
  public static boolean canMoveByRail(final Unit unit, final GamePlayer player) {
    return !Matches.unitIsSea().test(unit)
        && unit.getTransportedBy() == null
        && unit.getAlreadyMoved().signum() == 0
        && !unit.isMovedEarlier()
        && !Blitzkrieg.holdsRail(player.getData(), player)
        && NationFall.onlyInto(player.getData(), unit).isEmpty()
        && unit.getMaxMovementAllowed() > 0
        && !unit.getWasInCombat()
        && unit.isOwnedBy(player);
  }

  /**
   * The route {@code units} would take by rail from the drawn route's start to its end, if they may
   * move by rail there now within the capacity left; empty otherwise.
   */
  public static Optional<Route> route(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route drawn,
      final Collection<UndoableMove> moves) {
    if (!inUse(data)
        || units.isEmpty()
        || drawn.hasNoSteps()
        || drawn.getStart().isWater()
        || drawn.getEnd().isWater()
        || !units.stream().allMatch(u -> canMoveByRail(u, player))) {
      return Optional.empty();
    }
    final Route route =
        isRailRoute(data, player, drawn)
            ? drawn
            : search(data, player, drawn.getStart(), drawn.getEnd());
    return withinCapacity(data, player, units, route, moves);
  }

  /**
   * The route touching fewest regions that {@code units} would take by rail from {@code from} to
   * {@code to}, if they may move by rail there now within the capacity left; empty otherwise.
   */
  public static Optional<Route> route(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Territory from,
      final Territory to,
      final Collection<UndoableMove> moves) {
    if (!inUse(data)
        || units.isEmpty()
        || from.equals(to)
        || from.isWater()
        || to.isWater()
        || !units.stream().allMatch(u -> canMoveByRail(u, player))) {
      return Optional.empty();
    }
    return withinCapacity(data, player, units, search(data, player, from, to), moves);
  }

  private static Optional<Route> withinCapacity(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final @Nullable Route route,
      final Collection<UndoableMove> moves) {
    if (route == null) {
      return Optional.empty();
    }
    final Map<String, Integer> left = left(data, player, moves);
    for (final String region : regions(route)) {
      if (left.getOrDefault(region, 0) < units.size()) {
        return Optional.empty();
      }
    }
    return Optional.of(route);
  }

  /** Whether every step of a route follows a railroad or river into a zone the player may enter. */
  public static boolean isRailRoute(
      final GameData data, final GamePlayer player, final Route route) {
    final List<Territory> all = route.getAllTerritories();
    for (int i = 1; i < all.size(); i++) {
      if (!canStep(data, player, all.get(i - 1), all.get(i))) {
        return false;
      }
    }
    return all.size() > 1;
  }

  private static boolean canStep(
      final GameData data, final GamePlayer player, final Territory from, final Territory to) {
    return canStep(data, player, from, to, false);
  }

  private static boolean canStep(
      final GameData data,
      final GamePlayer player,
      final Territory from,
      final Territory to,
      final boolean anyGauge) {
    final TerritoryAttachment ta = TerritoryAttachment.get(from).orElse(null);
    final TerritoryAttachment next = TerritoryAttachment.get(to).orElse(null);
    if (ta == null
        || next == null
        || to.isWater()
        || !possessed(data, player, to)
        || to.anyUnitsMatch(Matches.alliedUnit(player).negate())) {
      return false;
    }
    if (ta.getRivers().contains(to)) {
      return true;
    }
    return ta.getRailroads().contains(to)
        && (anyGauge
            || ta.isBroadGauge() == next.isBroadGauge()
            || data.getTechTracker().crossesRailGauges(player));
  }

  /** Possessed by the player since the start of the turn (or by a player that gives it units). */
  private static boolean possessed(
      final GameData data, final GamePlayer player, final Territory t) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    return movedBy(t.getOwner(), player) && !tracker.wasConquered(t);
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

  /**
   * The land zones {@code player} could move something to by rail from {@code start}, through zones
   * that {@code within} accepts (it must accept {@code start}), each with the route touching fewest
   * regions; with {@code anyGauge}, gauge changes do not stop it (e.g. rule 15.3, the USSR's
   * Factory Movement with "Access to the Mediterranean"). Capacity is not checked.
   */
  public static Map<Territory, Route> routes(
      final GameData data,
      final GamePlayer player,
      final Territory start,
      final java.util.function.Predicate<Territory> within,
      final boolean anyGauge) {
    final Map<Territory, Cost> best = new HashMap<>();
    final Map<Territory, Territory> previous = new HashMap<>();
    final PriorityQueue<Map.Entry<Territory, Cost>> queue =
        new PriorityQueue<>(Map.Entry.comparingByValue());
    best.put(start, new Cost(1, 0));
    queue.add(Map.entry(start, new Cost(1, 0)));
    while (!queue.isEmpty()) {
      final Map.Entry<Territory, Cost> entry = queue.poll();
      final Territory t = entry.getKey();
      if (entry.getValue().compareTo(best.get(t)) > 0) {
        continue;
      }
      final TerritoryAttachment ta = TerritoryAttachment.get(t).orElse(null);
      if (ta == null) {
        continue;
      }
      final Set<Territory> next = new LinkedHashSet<>(ta.getRailroads());
      next.addAll(ta.getRivers());
      for (final Territory n : next) {
        if (!within.test(n) || !canStep(data, player, t, n, anyGauge)) {
          continue;
        }
        final boolean newRegion = !Objects.equals(region(t), region(n));
        final Cost cost =
            new Cost(
                entry.getValue().regions() + (newRegion ? 1 : 0), entry.getValue().steps() + 1);
        final Cost known = best.get(n);
        if (known == null || cost.compareTo(known) < 0) {
          best.put(n, cost);
          previous.put(n, t);
          queue.add(Map.entry(n, cost));
        }
      }
    }
    final Map<Territory, Route> out = new LinkedHashMap<>();
    for (final Territory end : best.keySet()) {
      if (end.equals(start)) {
        continue;
      }
      final List<Territory> path = new ArrayList<>();
      for (Territory t = end; t != null; t = previous.get(t)) {
        path.add(t);
      }
      Collections.reverse(path);
      out.put(end, new Route(path));
    }
    return out;
  }

  /** The rail route from {@code start} to {@code end} touching fewest regions, or null. */
  private static @Nullable Route search(
      final GameData data, final GamePlayer player, final Territory start, final Territory end) {
    final Map<Territory, Cost> best = new HashMap<>();
    final Map<Territory, Territory> previous = new HashMap<>();
    final PriorityQueue<Map.Entry<Territory, Cost>> queue =
        new PriorityQueue<>(Map.Entry.comparingByValue());
    best.put(start, new Cost(1, 0));
    queue.add(Map.entry(start, new Cost(1, 0)));
    while (!queue.isEmpty()) {
      final Map.Entry<Territory, Cost> entry = queue.poll();
      final Territory t = entry.getKey();
      if (entry.getValue().compareTo(best.get(t)) > 0) {
        continue;
      }
      if (t.equals(end)) {
        break;
      }
      final TerritoryAttachment ta = TerritoryAttachment.get(t).orElse(null);
      if (ta == null) {
        continue;
      }
      final Set<Territory> next = new LinkedHashSet<>(ta.getRailroads());
      next.addAll(ta.getRivers());
      for (final Territory n : next) {
        if (!canStep(data, player, t, n)) {
          continue;
        }
        final boolean newRegion = !Objects.equals(region(t), region(n));
        final Cost cost =
            new Cost(
                entry.getValue().regions() + (newRegion ? 1 : 0), entry.getValue().steps() + 1);
        final Cost known = best.get(n);
        if (known == null || cost.compareTo(known) < 0) {
          best.put(n, cost);
          previous.put(n, t);
          queue.add(Map.entry(n, cost));
        }
      }
    }
    if (!best.containsKey(end)) {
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
