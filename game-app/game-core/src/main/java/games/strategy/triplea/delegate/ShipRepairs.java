package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Repairs limited by repair slots (e.g. Global War 1936 rules 8.6, 12.2): a facility with
 * repairSlots and repairsUnits repairs, at the end of its owner's non-combat move, the damaged
 * ships of the types it lists that have stayed all turn in a sea zone it faces ({@link
 * Unit#getSeaFacing()}, or any beside it when it faces none) or in port at it ({@link InPort}; they
 * may have gone in this turn from such a sea zone), at most repairsUnits hits a ship and
 * repairSlots hits in all. It must be undamaged, in a land zone held since the start of the turn,
 * and its owner's (or given units by its owner, e.g. the Commonwealth's). Ships that moved or
 * fought this turn are not repaired: on the turn a ship is repaired it may take no other action.
 * With Supply Paths, a facility outside the player's home country repairs only in its Supply Paths
 * (e.g. Global War 1936 rules 13.2.4, 13.2.5). The slots each facility used are recorded ({@link
 * Unit#getRepairSlotsUsed()}): a shipyard places naval units with the rest ({@link
 * ShipyardProduction}).
 */
@UtilityClass
public final class ShipRepairs {

  /** A ship's repair this turn: where it is, which facility repairs it and how many hits. */
  public record Repair(Territory where, Unit yard, Territory yardZone, int hits) {}

  private record Yard(Unit unit, Territory zone) {}

  private record CacheKey(GameState data, GamePlayer player, int round, int step) {}

  private static final Map<CacheKey, Set<Unit>> heldCache = new HashMap<>();

  /** Whether any unit type repairs with repair slots. */
  public static boolean inUse(final GameState data) {
    return data.getUnitTypeList().stream()
        .map(t -> t.getUnitAttachment())
        .anyMatch(ua -> ua.getRepairSlots() >= 0 && !ua.getRepairsUnits().isEmpty());
  }

  /** Ships that stayed where they were all turn: they have not moved or fought. */
  public static Predicate<Unit> unitStayedThisTurn() {
    return u -> u.getAlreadyMoved().signum() == 0 && !u.getWasInCombat();
  }

  /**
   * The repairs {@code player}'s facilities would make now to the ships matching {@code stayed}:
   * facilities with the fewest slots first, the most damaged ships first.
   */
  public static Map<Unit, Repair> plan(
      final GameData data, final GamePlayer player, final Predicate<Unit> stayed) {
    final Map<Unit, Repair> plan = new LinkedHashMap<>();
    final IntegerMap<Unit> repaired = new IntegerMap<>();
    for (final Yard yard : yards(data, player)) {
      final UnitAttachment ua = yard.unit().getUnitAttachment();
      final IntegerMap<UnitType> repairs = ua.getRepairsUnits();
      int slots = slots(data, yard.unit());
      final List<Territory> places = new ArrayList<>(seaZones(data, yard));
      places.add(yard.zone()); // ships in port at it
      for (final Territory place : places) {
        final List<Unit> ships =
            place
                .getMatches(
                    Matches.unitIsOwnedBy(player)
                        .and(u -> place.isWater() || yard.unit().equals(u.getInPort()))
                        .and(u -> u.getHits() > 0 && repairs.getInt(u.getType()) > 0)
                        .and(stayed))
                .stream()
                .sorted(
                    Comparator.comparingInt(Unit::getHits)
                        .reversed()
                        .thenComparing(u -> u.getId().toString()))
                .toList();
        for (final Unit ship : ships) {
          if (slots <= 0) {
            break;
          }
          final int perShip = repairs.getInt(ship.getType());
          final int hits =
              Math.min(slots, Math.min(perShip, ship.getHits()) - repaired.getInt(ship));
          if (hits <= 0) {
            continue;
          }
          slots -= hits;
          repaired.add(ship, hits);
          final Repair before = plan.get(ship);
          plan.put(
              ship,
              new Repair(
                  place, yard.unit(), yard.zone(), hits + (before == null ? 0 : before.hits())));
        }
      }
    }
    return plan;
  }

  /**
   * The ships {@code player} should keep where they are this turn so that they are repaired: those
   * in this turn's plan that have not moved or fought yet.
   */
  public static Set<Unit> heldForRepair(final GameData data, final GamePlayer player) {
    if (!inUse(data)) {
      return Set.of();
    }
    final CacheKey key =
        new CacheKey(
            data, player, data.getSequence().getRound(), data.getSequence().getStepIndex());
    synchronized (heldCache) {
      final Set<Unit> cached = heldCache.get(key);
      if (cached != null) {
        return cached;
      }
      heldCache.keySet().removeIf(k -> k.data() == data);
      if (heldCache.size() > 32) {
        heldCache.clear(); // copies of the game made by the AI's calculations
      }
      final Set<Unit> held = new HashSet<>(plan(data, player, unitStayedThisTurn()).keySet());
      heldCache.put(key, held);
      return held;
    }
  }

  /**
   * The repair slots each of {@code player}'s facilities would use if the damaged ships beside it
   * now stayed there all turn (for the AI, before the turn's repairs are made).
   */
  public static IntegerMap<Unit> plannedSlots(final GameData data, final GamePlayer player) {
    final IntegerMap<Unit> used = new IntegerMap<>();
    if (inUse(data)) {
      plan(data, player, unitStayedThisTurn()).values().forEach(r -> used.add(r.yard(), r.hits()));
    }
    return used;
  }

  /** Repairs {@code player}'s ships as {@link #plan} says, writing what it did to the history. */
  public static void repair(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final Map<Unit, Repair> plan = plan(data, player, unitStayedThisTurn());
    final CompositeChange used = new CompositeChange();
    final IntegerMap<Unit> slotsUsed = new IntegerMap<>();
    plan.values().forEach(r -> slotsUsed.add(r.yard(), r.hits()));
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        final int value = slotsUsed.getInt(u);
        if (u.getRepairSlotsUsed() != value && (value > 0 || u.isOwnedBy(player))) {
          used.add(ChangeFactory.unitPropertyChange(u, value, Unit.PropertyName.REPAIR_SLOTS_USED));
        }
      }
    }
    if (!used.isEmpty()) {
      bridge.addChange(used);
    }
    if (plan.isEmpty()) {
      return;
    }
    final IntegerMap<Unit> newHits = new IntegerMap<>();
    final Set<Territory> where = new HashSet<>();
    final List<String> lines = new ArrayList<>();
    final Map<Territory, Set<Unit>> byZone = new LinkedHashMap<>();
    plan.forEach(
        (ship, r) -> {
          newHits.put(ship, ship.getHits() - r.hits());
          where.add(r.where());
          byZone.computeIfAbsent(r.where(), t -> new HashSet<>()).add(ship);
          lines.add(
              String.format(
                  "%s in %s: %d %s repaired at the %s in %s",
                  ship.getType().getName(),
                  r.where().getName(),
                  r.hits(),
                  r.hits() == 1 ? "hit" : "hits",
                  r.yard().getType().getName(),
                  r.yardZone().getName()));
        });
    bridge
        .getHistoryWriter()
        .startEvent(
            plan.size() + (plan.size() == 1 ? " ship" : " ships") + " repaired",
            new HashSet<>(plan.keySet()));
    lines.forEach(line -> bridge.getHistoryWriter().addChildToEvent(line));
    bridge.addChange(ChangeFactory.unitsHit(newHits, where));
    byZone.forEach((zone, ships) -> MoveDelegate.repairedChangeInto(ships, zone, bridge));
  }

  /**
   * The sea zones where {@code ship} would be repaired by one of {@code player}'s facilities that
   * repairs its type and has repair slots left after the repairs planned now ({@link
   * #plannedSlots}): it must then stay there a whole turn. Empty if the ship is undamaged.
   */
  public static Set<Territory> repairZones(
      final GameData data, final GamePlayer player, final Unit ship) {
    final Set<Territory> zones = new LinkedHashSet<>();
    if (ship.getHits() <= 0 || !inUse(data)) {
      return zones;
    }
    final IntegerMap<Unit> planned = plannedSlots(data, player);
    for (final Yard yard : yards(data, player)) {
      if (yard.unit().getUnitAttachment().getRepairsUnits().getInt(ship.getType()) > 0
          && slots(data, yard.unit()) - planned.getInt(yard.unit()) > 0) {
        zones.addAll(seaZones(data, yard));
      }
    }
    return zones;
  }

  /**
   * A facility's repair slots: its type's, and more when its owner has a technology that adds them
   * (e.g. Global War 1936's Improved Factories).
   */
  public static int slots(final GameState data, final Unit facility) {
    final int slots =
        facility.getUnitAttachment().getRepairSlots()
            + data.getTechTracker().getRepairSlotsBonus(facility.getOwner(), facility.getType());
    // repaired or upgraded this turn: no more than it had at the start of the turn
    return facility.getProductionLimit() >= 0
        ? Math.min(slots, facility.getProductionLimit())
        : slots;
  }

  /** The sea zones a facility serves: those it faces, or every one beside its zone. */
  private static List<Territory> seaZones(final GameData data, final Yard yard) {
    final List<Territory> facing = yard.unit().getSeaFacing();
    return (facing.isEmpty()
            ? data.getMap().getNeighbors(yard.zone(), Matches.territoryIsWater())
            : facing)
        .stream().sorted(Comparator.comparing(Territory::getName)).toList();
  }

  /** The player's usable repair facilities, those with the fewest slots first. */
  private static List<Yard> yards(final GameData data, final GamePlayer player) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    final Set<Territory> supplied =
        SupplyPaths.inUse(data) ? SupplyPaths.of(data, player).land() : null;
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final Set<Territory> home = pa == null ? Set.of() : pa.getHomeCountry();
    final List<Yard> yards = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() || !friendly(data, t.getOwner(), player) || tracker.wasConquered(t)) {
        continue;
      }
      if (supplied != null && !home.contains(t) && !supplied.contains(t)) {
        continue; // outside the home country, out of supply
      }
      for (final Unit u :
          t.getMatches(
              Matches.unitIsNotDisabled()
                  .and(u -> u.getUnitDamage() == 0)
                  .and(u -> friendly(data, u.getOwner(), player))
                  .and(
                      u ->
                          u.getUnitAttachment().getRepairSlots() > 0
                              && !u.getUnitAttachment().getRepairsUnits().isEmpty()))) {
        yards.add(new Yard(u, t));
      }
    }
    yards.sort(
        Comparator.comparingInt((Yard y) -> y.unit().getUnitAttachment().getRepairSlots())
            .thenComparing(y -> y.zone().getName())
            .thenComparing(y -> y.unit().getId().toString()));
    return yards;
  }

  /**
   * The player's own, given its units by their owner (e.g. FEC's facilities for Britain), or the
   * facilities of the winner of a civil war the player controls (e.g. Global War 1936 rule 4.10).
   */
  private static boolean friendly(
      final GameState data, final GamePlayer owner, final GamePlayer player) {
    if (owner.equals(player)) {
      return true;
    }
    final PlayerAttachment pa = PlayerAttachment.get(owner);
    return (pa != null && pa.getGiveUnitControl().contains(player))
        || CivilWar.opensFacilities(data, owner, player);
  }
}
