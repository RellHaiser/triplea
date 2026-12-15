package games.strategy.triplea.delegate;

import static com.google.common.base.Preconditions.checkNotNull;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.TerritoryEffectAttachment;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/** Placeholder for all calculations to do with TerritoryEffects. */
public final class TerritoryEffectHelper {
  private TerritoryEffectHelper() {}

  /**
   * The territory's effects. An effect with a {@code whenSurrounded} effect is replaced by it while
   * the territory is surrounded (see {@link #isSurrounded}).
   */
  public static Collection<TerritoryEffect> getEffects(final Territory location) {
    final Collection<TerritoryEffect> effects = getUnsurroundedEffects(location);
    if (effects.stream()
            .noneMatch(e -> TerritoryEffectAttachment.get(e).getWhenSurrounded().isPresent())
        || !isSurrounded(location)) {
      return effects;
    }
    final List<TerritoryEffect> replaced = new ArrayList<>();
    for (final TerritoryEffect effect : effects) {
      final TerritoryEffect used =
          TerritoryEffectAttachment.get(effect).getWhenSurrounded().orElse(effect);
      if (!replaced.contains(used)) {
        replaced.add(used);
      }
    }
    return replaced;
  }

  /** Whether the territory has an effect that changes when it is surrounded (e.g. a city). */
  public static boolean canBeSurrounded(final Territory location) {
    return getUnsurroundedEffects(location).stream()
        .anyMatch(e -> TerritoryEffectAttachment.get(e).getWhenSurrounded().isPresent());
  }

  /** The territory's own effects, as when it is not surrounded. */
  public static Collection<TerritoryEffect> getUnsurroundedEffects(final Territory location) {
    return TerritoryAttachment.get(location)
        .map(TerritoryAttachment::getTerritoryEffect)
        .orElse(new ArrayList<>());
  }

  /**
   * Whether a land territory is surrounded (e.g. a Global War 1936 city, rule 1.7.7): it has land
   * neighbours (impassable ones aside), each held by a player at war with its owner, and no unit of
   * its owner or their allies that prevents surrounding (UnitAttachment preventsSurrounding) stands
   * in it undamaged. A neighbour held by a neutral or friendly player keeps it from being
   * surrounded.
   */
  public static boolean isSurrounded(final Territory territory) {
    if (territory.isWater()) {
      return false;
    }
    final GamePlayer owner = territory.getOwner();
    final var relationships = territory.getData().getRelationshipTracker();
    final List<Territory> landNeighbours =
        territory.getData().getMap().getNeighbors(territory).stream()
            .filter(Matches.territoryIsLand())
            .filter(t -> TerritoryAttachment.get(t).map(ta -> !ta.getIsImpassable()).orElse(true))
            .toList();
    if (landNeighbours.isEmpty()
        || !landNeighbours.stream().allMatch(t -> relationships.isAtWar(owner, t.getOwner()))) {
      return false;
    }
    return territory.getUnitCollection().stream()
        .noneMatch(
            u ->
                u.getUnitAttachment().isPreventsSurrounding()
                    && u.getUnitDamage() == 0
                    && u.getHits() == 0
                    && !relationships.isAtWar(owner, u.getOwner()));
  }

  /**
   * The border territory effects met when entering {@code to} from {@code from} (none when {@code
   * from} is null), less those {@code to} has anyway.
   */
  public static List<TerritoryEffect> getBorderEffects(
      final @Nullable Territory from, final Territory to) {
    if (from == null) {
      return List.of();
    }
    final Optional<TerritoryAttachment> ta = TerritoryAttachment.get(to);
    if (ta.isEmpty()) {
      return List.of();
    }
    final List<TerritoryEffect> border = ta.get().getBorderTerritoryEffects(from);
    if (border.isEmpty()) {
      return border;
    }
    final Collection<TerritoryEffect> own = ta.get().getTerritoryEffect();
    return border.stream().filter(e -> !own.contains(e)).distinct().toList();
  }

  /**
   * The border effects of each step of a path: entering {@code path.get(i)} from {@code path.get(i
   * - 1)}.
   */
  public static List<TerritoryEffect> getBorderEffectsAlong(final List<Territory> path) {
    final List<TerritoryEffect> effects = new ArrayList<>();
    for (int i = 1; i < path.size(); i++) {
      effects.addAll(getBorderEffects(path.get(i - 1), path.get(i)));
    }
    return effects;
  }

  /**
   * {@code effects} plus each border effect not already among them (the same terrain inside and on
   * the border counts once).
   */
  public static Collection<TerritoryEffect> withBorderEffects(
      final Collection<TerritoryEffect> effects,
      final Collection<? extends Collection<TerritoryEffect>> borderEffects) {
    if (borderEffects.stream().allMatch(Collection::isEmpty)) {
      return effects;
    }
    final Set<TerritoryEffect> all = new LinkedHashSet<>(effects);
    borderEffects.forEach(all::addAll);
    return all;
  }

  /** Unit types that lose blitz on the borders crossed along a path. */
  public static Set<UnitType> getUnitTypesThatLostBlitzOnBorders(final List<Territory> path) {
    final Set<UnitType> unitTypes = new HashSet<>();
    for (final TerritoryEffect effect : getBorderEffectsAlong(path)) {
      unitTypes.addAll(TerritoryEffectAttachment.get(effect).getNoBlitz());
    }
    return unitTypes;
  }

  /** The combat bonus or penalty of each territory effect, one entry per effect that has one. */
  public static List<Integer> getTerritoryCombatModifiers(
      final UnitType type, final Collection<TerritoryEffect> effects, final boolean defending) {
    final List<Integer> modifiers = new ArrayList<>();
    for (final TerritoryEffect effect : effects) {
      final int modifier = TerritoryEffectAttachment.get(effect).getCombatEffect(type, defending);
      if (modifier != 0) {
        modifiers.add(modifier);
      }
    }
    return modifiers;
  }

  public static int getTerritoryCombatBonus(
      final UnitType type, final Collection<TerritoryEffect> effects, final boolean defending) {
    int combatBonus = 0;
    for (final TerritoryEffect effect : effects) {
      combatBonus += TerritoryEffectAttachment.get(effect).getCombatEffect(type, defending);
    }
    return combatBonus;
  }

  private static boolean unitTypeLoosesBlitz(final UnitType type, final Territory location) {
    checkNotNull(type);
    checkNotNull(location);

    for (final TerritoryEffect effect : getEffects(location)) {
      if (TerritoryEffectAttachment.get(effect).getNoBlitz().contains(type)) {
        return true;
      }
    }
    return false;
  }

  public static boolean unitKeepsBlitz(final Unit unit, final Territory location) {
    return unitTypeKeepsBlitz(unit.getType(), location);
  }

  private static boolean unitTypeKeepsBlitz(final UnitType type, final Territory location) {
    return !unitTypeLoosesBlitz(type, location);
  }

  public static Set<UnitType> getUnitTypesThatLostBlitz(final Collection<Territory> steps) {
    final Set<UnitType> unitTypes = new HashSet<>();
    for (final Territory location : steps) {
      for (final TerritoryEffect effect : getEffects(location)) {
        unitTypes.addAll(TerritoryEffectAttachment.get(effect).getNoBlitz());
      }
    }
    return unitTypes;
  }

  public static Set<UnitType> getUnitTypesForUnitsNotAllowedIntoTerritory(
      final Territory location) {
    final Set<UnitType> unitTypes = new HashSet<>();
    for (final TerritoryEffect effect : getEffects(location)) {
      unitTypes.addAll(TerritoryEffectAttachment.get(effect).getUnitsNotAllowed());
    }
    return unitTypes;
  }

  public static Set<UnitType> getUnitTypesForUnitsNotAllowedIntoTerritory(
      final Collection<Territory> steps) {
    final Set<UnitType> unitTypes = new HashSet<>();
    for (final Territory location : steps) {
      unitTypes.addAll(getUnitTypesForUnitsNotAllowedIntoTerritory(location));
    }
    return unitTypes;
  }

  public static BigDecimal getMovementCost(final Territory t, final Unit unit) {
    return getMaxMovementCost(t, Set.of(unit));
  }

  /**
   * The movement cost of entering {@code t} from {@code from}: {@link #getMovementCost(Territory,
   * Unit)} plus the movement cost modifiers of the border effects (none when {@code from} is null).
   */
  public static BigDecimal getMovementCost(
      final @Nullable Territory from, final Territory t, final Unit unit) {
    return getMaxMovementCost(from, t, Set.of(unit));
  }

  /** {@link #getMaxMovementCost(Territory, Collection)} including the border from {@code from}. */
  public static BigDecimal getMaxMovementCost(
      final @Nullable Territory from, final Territory t, final Collection<Unit> units) {
    final List<TerritoryEffect> border = getBorderEffects(from, t);
    if (border.isEmpty() || units.isEmpty()) {
      return getMaxMovementCost(t, units);
    }
    final Collection<TerritoryEffect> effects = new ArrayList<>(getEffects(t));
    effects.addAll(border);
    BigDecimal max = new BigDecimal(Integer.MIN_VALUE);
    for (final Unit unit : units) {
      BigDecimal movementCost = BigDecimal.ONE;
      for (final TerritoryEffect effect : effects) {
        movementCost = movementCost.add(getMovementCostModiferForUnitType(effect, unit.getType()));
      }
      if (movementCost.compareTo(max) > 0) {
        max = movementCost;
      }
    }
    return max;
  }

  /**
   * Finds movement cost for each unit by adding 1 plus any territory effects and then returns the
   * max movement across all units. If no territory effects then just returns the base cost of 1.
   */
  public static BigDecimal getMaxMovementCost(final Territory t, final Collection<Unit> units) {
    if (getEffects(t).isEmpty() || units.isEmpty()) {
      return BigDecimal.ONE;
    }
    BigDecimal max = new BigDecimal(Integer.MIN_VALUE);
    for (final Unit unit : units) {
      BigDecimal movementCost = BigDecimal.ONE;
      for (final TerritoryEffect effect : getEffects(t)) {
        movementCost = movementCost.add(getMovementCostModiferForUnitType(effect, unit.getType()));
      }
      if (movementCost.compareTo(max) > 0) {
        max = movementCost;
      }
    }
    return max;
  }

  private static BigDecimal getMovementCostModiferForUnitType(
      final TerritoryEffect effect, final UnitType unitType) {
    final Map<UnitType, BigDecimal> map =
        TerritoryEffectAttachment.get(effect).getMovementCostModifier();
    return map.getOrDefault(unitType, BigDecimal.ZERO);
  }
}
