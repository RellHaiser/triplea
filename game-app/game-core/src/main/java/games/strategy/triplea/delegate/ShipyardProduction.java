package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Naval units placed at shipyards (e.g. Global War 1936 rules 12.1, 13.2.5), when the property
 * "Naval Units Placed At Shipyards" is on: a naval unit is placed in a sea zone a shipyard faces
 * ({@link Unit#getSeaFacing()}, or any beside it), one unit per repair slot the shipyard has left
 * this turn after its repairs ({@link Unit#getRepairSlotsUsed()}); a Capital Ship (UnitAttachment
 * isCapitalShip) only at a shipyard that buildsCapitalShips. Factories place no naval units.
 *
 * <p>A shipyard produces for its owner when it was there at the start of the place step, is
 * undamaged, in a land zone its owner has held since the start of the turn, in that owner's Supply
 * Paths when the game has them, and not blockaded (rule 9.4.6: then only one that builds Capital
 * Ships, whose units are placed in port). A shipyard that builds Capital Ships may place ships it
 * takes in port ({@link InPort}) straight in port, in its own land zone. A shipyard repaired or
 * upgraded this turn has its slots limited by {@link Unit#getProductionLimit()}.
 */
@UtilityClass
public final class ShipyardProduction {

  /** A usable shipyard, the sea zones it faces and the slots it has left. */
  private static final class Yard {
    final Unit unit;
    final Territory zone;
    final List<Territory> seas;
    int free;

    Yard(final Unit unit, final Territory zone, final List<Territory> seas, final int free) {
      this.unit = unit;
      this.zone = zone;
      this.seas = seas;
      this.free = free;
    }

    boolean capital() {
      return unit.getUnitAttachment().isBuildsCapitalShips();
    }

    /** Whether it may place {@code u} in a sea zone, or in port in its own land zone. */
    boolean builds(final Unit u, final Territory place) {
      if (free <= 0) {
        return false;
      }
      return place.isWater()
          ? seas.contains(place) && (!u.getUnitAttachment().isCapitalShip() || capital())
          : berths(u, place);
    }

    boolean berths(final Unit u, final Territory place) {
      return zone.equals(place)
          && capital()
          && unit.getUnitAttachment().getTakesInPort().contains(u.getType());
    }
  }

  public static boolean inUse(final GameState data) {
    return Properties.getNavalUnitsPlacedAtShipyards(data.getProperties());
  }

  /**
   * Whether units of this type count production or slots that a repair or an upgrade this turn
   * limits: factories, and facilities with repair slots.
   */
  public static boolean hasProductionLimit(final UnitType type) {
    final UnitAttachment ua = type.getUnitAttachment();
    return ua.canProduceUnits() || ua.getRepairSlots() > 0;
  }

  /** A facility's slots now: none while it is disabled or damaged. */
  public static int slotsNow(final GameState data, final Unit facility) {
    if (facility.getUnitDamage() > 0 || !Matches.unitIsNotDisabled().test(facility)) {
      return 0;
    }
    return ShipRepairs.slots(data, facility);
  }

  /** The sea zones a facility faces: those it sits on, or every one beside its zone. */
  public static List<Territory> seas(
      final GameState data, final Unit facility, final Territory at) {
    return facility.getSeaFacing().isEmpty()
        ? List.copyOf(data.getMap().getNeighbors(at, Matches.territoryIsWater()))
        : facility.getSeaFacing();
  }

  /**
   * The shipyards in {@code land} that may produce for {@code player} now, with the slots each has
   * left before this turn's placements.
   *
   * @param atStart the units in {@code land} at the start of the place step
   * @param supplied whether {@code land} is in the player's Supply Paths (or the game has none)
   * @param repairSlotsUsed the slots each shipyard gives to repairs this turn
   */
  private static List<Yard> yards(
      final GameData data,
      final GamePlayer player,
      final Territory land,
      final Collection<Unit> atStart,
      final boolean supplied,
      final ToIntFunction<Unit> repairSlotsUsed) {
    final List<Yard> out = new ArrayList<>();
    if (land.isWater() || !supplied) {
      return out;
    }
    final Set<Territory> blockaded =
        SupplyPaths.inUse(data) ? blockadedSeas(data, player, land) : Set.of();
    for (final Unit u : atStart) {
      if (!u.getUnitAttachment().isShipyard() || !u.isOwnedBy(player)) {
        continue;
      }
      final List<Territory> seas = seas(data, u, land);
      if (!seas.isEmpty()
          && blockaded.containsAll(seas)
          && !u.getUnitAttachment().isBuildsCapitalShips()) {
        continue;
      }
      final int free = slotsNow(data, u) - repairSlotsUsed.applyAsInt(u);
      // blockaded, one that takes ships in port builds only in port
      final boolean inPortOnly =
          !seas.isEmpty()
              && blockaded.containsAll(seas)
              && !u.getUnitAttachment().getTakesInPort().isEmpty();
      if (free > 0) {
        out.add(new Yard(u, land, inPortOnly ? List.of() : seas, free));
      }
    }
    // the yards facing fewest sea zones, and those without Capital Ships, go first
    out.sort(
        Comparator.comparing((Yard y) -> y.capital())
            .thenComparingInt(y -> y.seas.size())
            .thenComparing(y -> y.unit.getId().toString()));
    return out;
  }

  private static Set<Territory> blockadedSeas(
      final GameData data, final GamePlayer player, final Territory land) {
    final Set<Territory> out = new java.util.HashSet<>();
    for (final Territory sea : data.getMap().getNeighbors(land, Matches.territoryIsWater())) {
      if (SupplyPaths.isBlockaded(data, sea, player)) {
        out.add(sea);
      }
    }
    return out;
  }

  /**
   * How many of {@code units} {@code land}'s shipyards can place in {@code sea} now, after the
   * naval units they have placed this turn ({@code placedBefore}: sea zone to the units placed
   * there from {@code land}).
   */
  public static int capacity(
      final GameData data,
      final GamePlayer player,
      final Territory land,
      final Territory sea,
      final Collection<Unit> units,
      final Collection<Unit> atStart,
      final boolean supplied,
      final Map<Territory, ? extends Collection<Unit>> placedBefore) {
    final List<Yard> yards = yards(data, player, land, atStart, supplied, Unit::getRepairSlotsUsed);
    placedBefore.forEach((where, placed) -> assign(yards, where, placed));
    return assign(yards, sea, units);
  }

  /** Whether {@code land} has a shipyard that may place some of {@code units} in {@code sea}. */
  public static @Nullable String cannotPlace(
      final GameData data,
      final GamePlayer player,
      final Territory land,
      final Territory sea,
      final Collection<Unit> units,
      final Collection<Unit> atStart,
      final boolean supplied) {
    if (!supplied) {
      return land.getName() + " is not in a Supply Path";
    }
    final List<Yard> yards = yards(data, player, land, atStart, true, Unit::getRepairSlotsUsed);
    if (yards.stream().noneMatch(y -> y.seas.contains(sea))) {
      return "No shipyard in " + land.getName() + " can place units in " + sea.getName();
    }
    final Collection<Unit> naval = units.stream().filter(Matches.unitIsSea()).toList();
    if (!naval.isEmpty()
        && naval.stream().noneMatch(u -> yards.stream().anyMatch(y -> y.builds(u, sea)))) {
      return "Capital Ships are placed at a Major Shipyard";
    }
    return null;
  }

  /** The shipyard in {@code land} that may place {@code ship} in port there now, if any. */
  public static Optional<Unit> inPortYard(
      final GameData data,
      final GamePlayer player,
      final Territory land,
      final Unit ship,
      final Collection<Unit> atStart,
      final boolean supplied) {
    return yards(data, player, land, atStart, supplied, Unit::getRepairSlotsUsed).stream()
        .filter(y -> y.berths(ship, land))
        .map(y -> y.unit)
        .findFirst();
  }

  /** Assigns the units to the yards, Capital Ships first; returns how many found a slot. */
  private static int assign(
      final List<Yard> yards, final Territory sea, final Collection<Unit> units) {
    final List<Unit> ordered =
        units.stream()
            .filter(Matches.unitIsSea())
            .sorted(Comparator.comparing((Unit u) -> !u.getUnitAttachment().isCapitalShip()))
            .toList();
    int placed = 0;
    for (final Unit u : ordered) {
      for (final Yard y : yards) {
        if (y.builds(u, sea)) {
          y.free--;
          placed++;
          break;
        }
      }
    }
    return placed;
  }

  /**
   * The slots {@code player}'s shipyards in {@code land} have for naval units this turn: in all,
   * and by the sea zone they face (a shipyard facing several counts in each). For the AI's
   * purchases.
   */
  public record Slots(int total, Map<Territory, Integer> bySea) {
    public static final Slots NONE = new Slots(0, Map.of());
  }

  /**
   * See {@link Slots}.
   *
   * @param supplied whether {@code land} is in the player's Supply Paths (or the game has none)
   * @param repairSlotsUsed the slots each shipyard gives to repairs this turn, or is expected to
   */
  public static Slots slots(
      final GameData data,
      final GamePlayer player,
      final Territory land,
      final boolean supplied,
      final ToIntFunction<Unit> repairSlotsUsed) {
    int total = 0;
    final Map<Territory, Integer> bySea = new java.util.LinkedHashMap<>();
    for (final Yard y : yards(data, player, land, land.getUnits(), supplied, repairSlotsUsed)) {
      total += y.free;
      for (final Territory sea : y.seas) {
        bySea.merge(sea, y.free, Integer::sum);
      }
    }
    return total == 0 ? Slots.NONE : new Slots(total, Map.copyOf(bySea));
  }
}
