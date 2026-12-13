package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Border defenses: units that guard some borders of their territory (e.g. Global War 1936
 * fortifications and coastal artillery, rules 13.2.6-13.2.7, see {@link
 * UnitAttachment#isBorderDefense()}).
 *
 * <p>Which borders a border defense guards:
 *
 * <ul>
 *   <li>every border, in a territory defended as a whole (TerritoryAttachment {@code
 *       wholeZoneBorderDefense}: cities and Special Fortification Areas, rule 1.10);
 *   <li>otherwise the border it faces, chosen when it was placed ({@link Unit#getBorderFacing()});
 *   <li>otherwise the borders its territory lists for its type ({@code borderDefense}: the starting
 *       set-up);
 *   <li>otherwise every border.
 * </ul>
 */
public final class BorderDefenses {
  private BorderDefenses() {}

  /** Whether border defenses in {@code territory} guard the whole territory. */
  public static boolean isWholeZone(final Territory territory) {
    return TerritoryAttachment.get(territory)
        .map(TerritoryAttachment::isWholeZoneBorderDefense)
        .orElse(false);
  }

  /**
   * Whether {@code defense}, standing in {@code site}, guards the border towards {@code from}. A
   * unit guarding the whole territory guards every border, and attacks of unknown origin; one
   * guarding some borders guards only those.
   */
  public static boolean guards(
      final Unit defense, final Territory site, final @Nullable Territory from) {
    if (isWholeZone(site)) {
      return true;
    }
    final Territory facing = defense.getBorderFacing();
    if (facing != null) {
      return facing.equals(from);
    }
    final Optional<Set<Territory>> borders =
        TerritoryAttachment.get(site).flatMap(ta -> ta.getGuardedBorders(defense.getType()));
    return borders.isEmpty() || (from != null && borders.get().contains(from));
  }

  /**
   * The border defense effects ({@code borderDefenseEffect}) of the units among {@code defenders}
   * that guard the border from {@code from} into {@code site}.
   */
  public static List<TerritoryEffect> defenseEffects(
      final Collection<Unit> defenders, final Territory site, final @Nullable Territory from) {
    return defenders.stream()
        .filter(u -> u.getUnitAttachment().getBorderDefenseEffect().isPresent())
        .filter(u -> guards(u, site, from))
        .map(u -> u.getUnitAttachment().getBorderDefenseEffect().orElseThrow())
        .distinct()
        .toList();
  }

  /**
   * Whether entering {@code to} from {@code from} crosses a border guarded by a fortification (a
   * unit with a border defense effect) of an enemy of {@code player}.
   */
  public static boolean crossesEnemyFortification(
      final Territory from, final Territory to, final GamePlayer player) {
    return to.getUnitCollection().stream()
        .anyMatch(
            u ->
                u.getUnitAttachment().getBorderDefenseEffect().isPresent()
                    && Matches.enemyUnit(player).test(u)
                    && guards(u, to, from));
  }

  /**
   * Whether a path passes through (enters and leaves) a territory across a border guarded by an
   * enemy fortification. Units cannot blitz on through such a border.
   */
  public static boolean passesEnemyFortification(
      final List<Territory> path, final GamePlayer player) {
    for (int i = 1; i < path.size() - 1; i++) {
      if (crossesEnemyFortification(path.get(i - 1), path.get(i), player)) {
        return true;
      }
    }
    return false;
  }

  /**
   * The borders of {@code zone} that a border defense of {@code type} may face: its neighbours,
   * except impassable ones, and only sea zones for one that may face only the sea.
   */
  public static List<Territory> facingCandidates(final UnitType type, final Territory zone) {
    final boolean seaOnly = type.getUnitAttachment().isBorderDefenseSeaOnly();
    return zone.getData().getMap().getNeighbors(zone).stream()
        .filter(t -> !seaOnly || t.isWater())
        .filter(Matches.territoryIsImpassable().negate())
        .sorted(Comparator.comparing(Territory::getName))
        .toList();
  }

  /**
   * The borders that a new border defense of {@code type} placed in {@code zone} may face: those
   * with fewer than its {@code maxPerBorder} units of the type guarding them, counting {@code
   * present} and the facings in {@code chosen} (border to count) not yet in the game. Empty for a
   * zone defended as a whole: there it faces no border.
   */
  public static List<Territory> freeBorders(
      final UnitType type,
      final Territory zone,
      final Collection<Unit> present,
      final Map<Territory, Integer> chosen) {
    if (isWholeZone(zone)) {
      return List.of();
    }
    final int max = finished(type).getUnitAttachment().getMaxPerBorder();
    return facingCandidates(type, zone).stream()
        .filter(border -> !DemilitarizedBorder.bars(type, zone, border))
        .filter(border -> max < 0 || guarding(type, zone, border, present, chosen) < max)
        .toList();
  }

  /**
   * How many more units of border defense type {@code type} may be placed in {@code zone}, given
   * the units {@code present}; -1 for no limit (and for a type that is not a border defense).
   */
  public static int capacity(
      final UnitType type, final Territory zone, final Collection<Unit> present) {
    final UnitAttachment ua = type.getUnitAttachment();
    if (!ua.isBorderDefense()) {
      return -1;
    }
    // e.g. Global War 1936 rule 15.6 (Demilitarized Border): borders it may not face
    final List<Territory> candidates =
        facingCandidates(type, zone).stream()
            .filter(border -> isWholeZone(zone) || !DemilitarizedBorder.bars(type, zone, border))
            .toList();
    if (candidates.isEmpty()) {
      return 0;
    }
    final int max = finished(type).getUnitAttachment().getMaxPerBorder();
    if (max < 0) {
      return -1;
    }
    if (isWholeZone(zone)) {
      final long here =
          present.stream().filter(u -> finished(u.getType()).equals(finished(type))).count();
      return Math.max(0, max - (int) here);
    }
    return candidates.stream()
        .mapToInt(border -> Math.max(0, max - guarding(type, zone, border, present, Map.of())))
        .sum();
  }

  private static int guarding(
      final UnitType type,
      final Territory zone,
      final Territory border,
      final Collection<Unit> present,
      final Map<Territory, Integer> chosen) {
    final long here =
        present.stream()
            .filter(u -> finished(u.getType()).equals(finished(type)))
            .filter(u -> guards(u, zone, border))
            .count();
    return (int) here + chosen.getOrDefault(border, 0);
  }

  /** A border defense under construction counts as the one it will be. */
  private static UnitType finished(final UnitType type) {
    return type.getUnitAttachment().getFinishedType(type);
  }

  /**
   * The borders of {@code zone} that {@code unit} sits on, where the map draws it: a naval
   * facility's sea zones ({@link Unit#getSeaFacing()}), or the one border a border defense guards.
   * Empty for a unit drawn in the middle of its zone: any other unit, and a border defense guarding
   * the whole zone or more than one border.
   */
  public static List<Territory> facing(final Unit unit, final Territory zone) {
    if (!unit.getSeaFacing().isEmpty()) {
      return unit.getSeaFacing();
    }
    if (!unit.getUnitAttachment().isBorderDefense() || isWholeZone(zone)) {
      return List.of();
    }
    if (unit.getBorderFacing() != null) {
      return List.of(unit.getBorderFacing());
    }
    return TerritoryAttachment.get(zone)
        .flatMap(ta -> ta.getGuardedBorders(unit.getType()))
        .filter(borders -> borders.size() == 1)
        .<List<Territory>>map(List::copyOf)
        .orElse(List.of());
  }

  /**
   * Whether {@code unit} is a border defense guarding every border of {@code zone}: in a zone
   * defended as a whole (a city, a Special Fortification Area), or facing no border it was given or
   * its zone lists for it.
   */
  public static boolean guardsEveryBorder(final Unit unit, final Territory zone) {
    if (!unit.getSeaFacing().isEmpty() || !unit.getUnitAttachment().isBorderDefense()) {
      return false;
    }
    return isWholeZone(zone)
        || (unit.getBorderFacing() == null
            && TerritoryAttachment.get(zone)
                .flatMap(ta -> ta.getGuardedBorders(unit.getType()))
                .isEmpty());
  }

  /**
   * The borders of {@code zone} that {@code unit} guards or sits on, for showing them: as {@link
   * #facing}, plus every border its zone lists for a border defense listed on several. Empty for a
   * unit on no border and for one guarding every border ({@link #guardsEveryBorder}).
   */
  public static List<Territory> shownBorders(final Unit unit, final Territory zone) {
    final List<Territory> facing = facing(unit, zone);
    if (!facing.isEmpty()
        || !unit.getUnitAttachment().isBorderDefense()
        || unit.getBorderFacing() != null
        || guardsEveryBorder(unit, zone)) {
      return facing;
    }
    return TerritoryAttachment.get(zone)
        .flatMap(ta -> ta.getGuardedBorders(unit.getType()))
        .<List<Territory>>map(
            borders -> borders.stream().sorted(Comparator.comparing(Territory::getName)).toList())
        .orElse(List.of());
  }

  /**
   * A short description of what {@code unit}, standing in {@code zone}, guards (e.g. "facing
   * Leningrad", or "on sea zone A4" for a naval facility); empty for a unit that is neither.
   */
  public static Optional<String> describe(final Unit unit, final @Nullable Territory zone) {
    if (!unit.getSeaFacing().isEmpty()) {
      return Optional.of(
          (unit.getSeaFacing().size() == 1 ? "on sea zone " : "on sea zones ")
              + String.join(
                  " and ", unit.getSeaFacing().stream().map(Territory::getName).sorted().toList()));
    }
    if (!unit.getUnitAttachment().isBorderDefense()) {
      return Optional.empty();
    }
    if (zone != null && isWholeZone(zone)) {
      return Optional.of("guards the whole zone");
    }
    if (unit.getBorderFacing() != null) {
      return Optional.of("facing " + unit.getBorderFacing().getName());
    }
    if (zone != null) {
      final Optional<Set<Territory>> listed =
          TerritoryAttachment.get(zone).flatMap(ta -> ta.getGuardedBorders(unit.getType()));
      if (listed.isPresent()) {
        return Optional.of(
            "facing "
                + String.join(
                    ", ", listed.get().stream().map(Territory::getName).sorted().toList()));
      }
    }
    return Optional.of("guards the whole zone");
  }
}
