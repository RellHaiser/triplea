package games.strategy.triplea.attachments;

import com.google.common.annotations.VisibleForTesting;
import games.strategy.engine.data.Attachable;
import games.strategy.engine.data.DefaultAttachment;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.MutableProperty;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.gameparser.GameParseException;
import games.strategy.triplea.Constants;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.jetbrains.annotations.NonNls;
import org.triplea.java.collections.IntegerMap;

/**
 * An attachment for instances of {@link TerritoryEffect}. Note: Empty collection fields default to
 * null to minimize memory use and serialization size.
 */
public class TerritoryEffectAttachment extends DefaultAttachment {

  @NonNls public static final String COMBAT_OFFENSE_EFFECT = "combatOffenseEffect";
  @NonNls public static final String COMBAT_DEFENSE_EFFECT = "combatDefenseEffect";

  private static final long serialVersionUID = 6379810228136325991L;

  private @Nullable IntegerMap<UnitType> combatDefenseEffect = null;
  private @Nullable IntegerMap<UnitType> combatOffenseEffect = null;
  private @Nullable Map<UnitType, BigDecimal> movementCostModifier = null;
  private @Nullable List<UnitType> noBlitz = null;
  private @Nullable List<UnitType> unitsNotAllowed = null;
  // Land battles here last at most this many rounds per turn (0 = no limit). At the limit the
  // attacker must retreat; attacking units that cannot retreat are eliminated.
  private int maxBattleRounds = 0;
  // Target Selection given to defending units here: a hit rolled at defenseTargetSelection or lower
  // (1-based) by one of the defenseTargetSelectionUnits lets the defender choose the casualty among
  // the defenseTargetSelectionVersus unit types (0 = none).
  private int defenseTargetSelection = 0;
  private @Nullable Set<UnitType> defenseTargetSelectionUnits = null;
  private @Nullable Set<UnitType> defenseTargetSelectionVersus = null;
  // Attacking units of these types that meet this effect on the border they cross take double
  // casualties (each hit on one removes a second unit of these types too), in every round.
  private @Nullable Set<UnitType> doubleCasualties = null;
  // the territory effect that replaces this one while its territory is surrounded (e.g. Global War
  // 1936 cities, rule 1.7.7): every land neighbour is held by an enemy of the owner, and no unit
  // that prevents surrounding (UnitAttachment preventsSurrounding) stands there undamaged
  private @Nullable TerritoryEffect whenSurrounded = null;
  // A nation's defense bonus here (e.g. Global War 1936 rule 15.4, Japan's Dug in Defense): its
  // units of these types get this much more defense, outside rule 0.5's highest bonus ("nation:
  // value:unitType:..."); the generator gives the effect to the nation's Home Country.
  private @Nullable String homeDefenseNation = null;
  private int homeDefense = 0;
  private @Nullable Set<UnitType> homeDefenseUnits = null;

  public TerritoryEffectAttachment(
      final String name, final Attachable attachable, final GameData gameData) {
    super(name, attachable, gameData);
  }

  public static TerritoryEffectAttachment get(final TerritoryEffect te) {
    return get(te, Constants.TERRITORYEFFECT_ATTACHMENT_NAME);
  }

  static TerritoryEffectAttachment get(final TerritoryEffect te, final String nameOfAttachment) {
    return getAttachment(te, nameOfAttachment, TerritoryEffectAttachment.class);
  }

  private void setCombatDefenseEffect(final String combatDefenseEffect) throws GameParseException {
    setCombatEffect(combatDefenseEffect, true);
  }

  @VisibleForTesting
  public TerritoryEffectAttachment setCombatDefenseEffect(final IntegerMap<UnitType> value) {
    combatDefenseEffect = value;
    return this;
  }

  private IntegerMap<UnitType> getCombatDefenseEffect() {
    return getIntegerMapProperty(combatDefenseEffect);
  }

  private void resetCombatDefenseEffect() {
    combatDefenseEffect = null;
  }

  private void setCombatOffenseEffect(final String combatOffenseEffect) throws GameParseException {
    setCombatEffect(combatOffenseEffect, false);
  }

  @VisibleForTesting
  public TerritoryEffectAttachment setCombatOffenseEffect(final IntegerMap<UnitType> value) {
    combatOffenseEffect = value;
    return this;
  }

  private IntegerMap<UnitType> getCombatOffenseEffect() {
    return getIntegerMapProperty(combatOffenseEffect);
  }

  private void resetCombatOffenseEffect() {
    combatOffenseEffect = null;
  }

  private void setCombatEffect(final String combatEffect, final boolean defending)
      throws GameParseException {
    final String[] s = splitOnColon(combatEffect);
    if (s.length < 2) {
      throw new GameParseException(
          "combatDefenseEffect and combatOffenseEffect must have a count and at least one unitType"
              + thisErrorMsg());
    }
    final Iterator<String> iter = List.of(s).iterator();
    final int effect = getInt(iter.next());
    while (iter.hasNext()) {
      final UnitType ut = getUnitTypeOrThrow(iter.next());
      if (defending) {
        if (combatDefenseEffect == null) {
          combatDefenseEffect = new IntegerMap<>();
        }
        combatDefenseEffect.put(ut, effect);
      } else {
        if (combatOffenseEffect == null) {
          combatOffenseEffect = new IntegerMap<>();
        }
        combatOffenseEffect.put(ut, effect);
      }
    }
  }

  public int getCombatEffect(final UnitType type, final boolean defending) {
    return defending
        ? getCombatDefenseEffect().getInt(type)
        : getCombatOffenseEffect().getInt(type);
  }

  private void setMovementCostModifier(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length < 2) {
      throw new GameParseException(
          "movementCostModifier must have a count and at least one unitType" + thisErrorMsg());
    }
    final Iterator<String> iter = List.of(s).iterator();
    final BigDecimal effect;
    try {
      effect = new BigDecimal(iter.next());
    } catch (final NumberFormatException e) {
      throw new IllegalArgumentException(
          "Attachments: " + s[0] + " is not a valid decimal value", e);
    }
    while (iter.hasNext()) {
      if (movementCostModifier == null) {
        movementCostModifier = new HashMap<>();
      }
      movementCostModifier.put(getUnitTypeOrThrow(iter.next()), effect);
    }
  }

  private void setMovementCostModifier(final Map<UnitType, BigDecimal> value) {
    movementCostModifier = value;
  }

  public Map<UnitType, BigDecimal> getMovementCostModifier() {
    return getMapProperty(movementCostModifier);
  }

  private void resetMovementCostModifier() {
    movementCostModifier = null;
  }

  private void setNoBlitz(final String noBlitzUnitTypes) throws GameParseException {
    final String[] s = splitOnColon(noBlitzUnitTypes);
    if (s.length < 1) {
      throw new GameParseException("noBlitz must have at least one unitType" + thisErrorMsg());
    }
    for (final String unitTypeName : s) {
      if (noBlitz == null) {
        noBlitz = new ArrayList<>();
      }
      noBlitz.add(getUnitTypeOrThrow(unitTypeName));
    }
  }

  private void setNoBlitz(final List<UnitType> value) {
    noBlitz = value;
  }

  public List<UnitType> getNoBlitz() {
    return getListProperty(noBlitz);
  }

  private void resetNoBlitz() {
    noBlitz = null;
  }

  private void setUnitsNotAllowed(final String unitsNotAllowedUnitTypes) throws GameParseException {
    final String[] s = splitOnColon(unitsNotAllowedUnitTypes);
    if (s.length < 1) {
      throw new GameParseException(
          "unitsNotAllowed must have at least one unitType" + thisErrorMsg());
    }
    for (final String unitTypeName : s) {
      if (unitsNotAllowed == null) {
        unitsNotAllowed = new ArrayList<>();
      }
      unitsNotAllowed.add(getUnitTypeOrThrow(unitTypeName));
    }
  }

  private void setUnitsNotAllowed(final List<UnitType> value) {
    unitsNotAllowed = value;
  }

  public List<UnitType> getUnitsNotAllowed() {
    return getListProperty(unitsNotAllowed);
  }

  private void resetUnitsNotAllowed() {
    unitsNotAllowed = null;
  }

  private void setMaxBattleRounds(final String value) throws GameParseException {
    final int rounds = getInt(value);
    if (rounds < 0) {
      throw new GameParseException("maxBattleRounds must be 0 (no limit) or more" + thisErrorMsg());
    }
    maxBattleRounds = rounds;
  }

  @VisibleForTesting
  public TerritoryEffectAttachment setMaxBattleRounds(final Integer value) {
    maxBattleRounds = value;
    return this;
  }

  public int getMaxBattleRounds() {
    return maxBattleRounds;
  }

  private void resetMaxBattleRounds() {
    maxBattleRounds = 0;
  }

  /** "1:infantry:militia" = defending infantry and militia get Target Selection on a 1. */
  private void setDefenseTargetSelection(final String value) throws GameParseException {
    final String[] parts = splitOnColon(value);
    if (parts.length < 2 || getInt(parts[0]) < 1) {
      throw new GameParseException(
          "defenseTargetSelection must be the highest roll (1 or more) and at least one unit type"
              + thisErrorMsg());
    }
    defenseTargetSelection = getInt(parts[0]);
    defenseTargetSelectionUnits =
        parseUnitTypes(
            "defenseTargetSelection", value.substring(value.indexOf(':') + 1), new HashSet<>());
  }

  private String getDefenseTargetSelectionString() {
    return defenseTargetSelection == 0
        ? ""
        : defenseTargetSelection + ":" + typeNames(defenseTargetSelectionUnits);
  }

  private void resetDefenseTargetSelection() {
    defenseTargetSelection = 0;
    defenseTargetSelectionUnits = null;
  }

  private void setDefenseTargetSelectionVersus(final String value) throws GameParseException {
    defenseTargetSelectionVersus =
        parseUnitTypes("defenseTargetSelectionVersus", value, new HashSet<>());
  }

  private String getDefenseTargetSelectionVersusString() {
    return typeNames(defenseTargetSelectionVersus);
  }

  private void resetDefenseTargetSelectionVersus() {
    defenseTargetSelectionVersus = null;
  }

  @VisibleForTesting
  public TerritoryEffectAttachment setDefenseTargetSelection(
      final int max, final Set<UnitType> units, final Set<UnitType> versus) {
    defenseTargetSelection = max;
    defenseTargetSelectionUnits = units;
    defenseTargetSelectionVersus = versus;
    return this;
  }

  /** The Target Selection roll this terrain gives the defending unit type (0 = none). */
  public int getDefenseTargetSelection(final UnitType type) {
    return defenseTargetSelectionUnits != null && defenseTargetSelectionUnits.contains(type)
        ? defenseTargetSelection
        : 0;
  }

  public Set<UnitType> getDefenseTargetSelectionVersus() {
    return getSetProperty(defenseTargetSelectionVersus);
  }

  public Optional<TerritoryEffect> getWhenSurrounded() {
    return Optional.ofNullable(whenSurrounded);
  }

  private void setWhenSurrounded(final String value) throws GameParseException {
    whenSurrounded = getData().getTerritoryEffectList().get(value);
    if (whenSurrounded == null) {
      throw new GameParseException("whenSurrounded: no territory effect " + value + thisErrorMsg());
    }
  }

  @VisibleForTesting
  public TerritoryEffectAttachment setWhenSurrounded(final @Nullable TerritoryEffect value) {
    whenSurrounded = value;
    return this;
  }

  private String getWhenSurroundedString() {
    return whenSurrounded == null ? "" : whenSurrounded.getName();
  }

  private void resetWhenSurrounded() {
    whenSurrounded = null;
  }

  private void setHomeDefense(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length < 3) {
      throw new GameParseException(
          "homeDefense must have a nation, a value and at least one unitType" + thisErrorMsg());
    }
    if (getPlayerByName(s[0]).isEmpty()) {
      throw new GameParseException("homeDefense: no player named " + s[0] + thisErrorMsg());
    }
    final Set<UnitType> types = new HashSet<>();
    for (int i = 2; i < s.length; i++) {
      types.add(getUnitTypeOrThrow(s[i]));
    }
    homeDefenseNation = s[0];
    homeDefense = getInt(s[1]);
    homeDefenseUnits = types;
  }

  private String getHomeDefenseString() {
    return homeDefenseNation == null
        ? ""
        : homeDefenseNation + ":" + homeDefense + ":" + typeNames(homeDefenseUnits);
  }

  private void resetHomeDefense() {
    homeDefenseNation = null;
    homeDefense = 0;
    homeDefenseUnits = null;
  }

  /** This effect's home defense bonus for the defending {@code unit} (0 if none). */
  public int getHomeDefense(final Unit unit) {
    return homeDefenseNation != null
            && homeDefenseNation.equals(unit.getOwner().getName())
            && getSetProperty(homeDefenseUnits).contains(unit.getType())
        ? homeDefense
        : 0;
  }

  /**
   * The home defense bonus of {@code effects} for the defending {@code unit}: the highest, as one
   * zone has the effect once.
   */
  public static int homeDefense(final Unit unit, final Collection<TerritoryEffect> effects) {
    int best = 0;
    for (final TerritoryEffect effect : effects) {
      if (effect.getAttachment(Constants.TERRITORYEFFECT_ATTACHMENT_NAME)
          instanceof TerritoryEffectAttachment tea) {
        best = Math.max(best, tea.getHomeDefense(unit));
      }
    }
    return best;
  }

  private void setDoubleCasualties(final String value) throws GameParseException {
    doubleCasualties = parseUnitTypes("doubleCasualties", value, new HashSet<>());
  }

  @VisibleForTesting
  public TerritoryEffectAttachment setDoubleCasualties(final Set<UnitType> value) {
    doubleCasualties = value;
    return this;
  }

  public Set<UnitType> getDoubleCasualties() {
    return getSetProperty(doubleCasualties);
  }

  private String getDoubleCasualtiesString() {
    return typeNames(doubleCasualties);
  }

  private void resetDoubleCasualties() {
    doubleCasualties = null;
  }

  private static String typeNames(final @Nullable Set<UnitType> types) {
    return types == null
        ? ""
        : types.stream().map(UnitType::getName).sorted().collect(Collectors.joining(":"));
  }

  @Override
  public void validate(final GameState data) {}

  @Override
  public Optional<MutableProperty<?>> getPropertyOrEmpty(final @NonNls String propertyName) {
    return switch (propertyName) {
      case COMBAT_DEFENSE_EFFECT ->
          Optional.of(
              MutableProperty.of(
                  this::setCombatDefenseEffect,
                  this::setCombatDefenseEffect,
                  this::getCombatDefenseEffect,
                  this::resetCombatDefenseEffect));
      case COMBAT_OFFENSE_EFFECT ->
          Optional.of(
              MutableProperty.of(
                  this::setCombatOffenseEffect,
                  this::setCombatOffenseEffect,
                  this::getCombatOffenseEffect,
                  this::resetCombatOffenseEffect));
      case "movementCostModifier" ->
          Optional.of(
              MutableProperty.of(
                  this::setMovementCostModifier,
                  this::setMovementCostModifier,
                  this::getMovementCostModifier,
                  this::resetMovementCostModifier));
      case "noBlitz" ->
          Optional.of(
              MutableProperty.of(
                  this::setNoBlitz, this::setNoBlitz, this::getNoBlitz, this::resetNoBlitz));
      case "unitsNotAllowed" ->
          Optional.of(
              MutableProperty.of(
                  this::setUnitsNotAllowed,
                  this::setUnitsNotAllowed,
                  this::getUnitsNotAllowed,
                  this::resetUnitsNotAllowed));
      case "defenseTargetSelection" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setDefenseTargetSelection,
                  this::getDefenseTargetSelectionString,
                  this::resetDefenseTargetSelection));
      case "defenseTargetSelectionVersus" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setDefenseTargetSelectionVersus,
                  this::getDefenseTargetSelectionVersusString,
                  this::resetDefenseTargetSelectionVersus));
      case "doubleCasualties" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setDoubleCasualties,
                  this::getDoubleCasualtiesString,
                  this::resetDoubleCasualties));
      case "whenSurrounded" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setWhenSurrounded,
                  this::getWhenSurroundedString,
                  this::resetWhenSurrounded));
      case "homeDefense" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setHomeDefense, this::getHomeDefenseString, this::resetHomeDefense));
      case "maxBattleRounds" ->
          Optional.of(
              MutableProperty.of(
                  this::setMaxBattleRounds,
                  this::setMaxBattleRounds,
                  this::getMaxBattleRounds,
                  this::resetMaxBattleRounds));
      default -> Optional.empty();
    };
  }
}
