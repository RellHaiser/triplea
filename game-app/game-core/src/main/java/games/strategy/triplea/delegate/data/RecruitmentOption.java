package games.strategy.triplea.delegate.data;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import lombok.Getter;

/**
 * One thing a successful recruitment roll may give (e.g. Global War 1936 rule 12.7): units to
 * place, the advance of a ship on the build queue, or the full repair of a facility. As an answer,
 * a units option lists the land zone each unit goes to.
 */
@Getter
public final class RecruitmentOption implements Serializable {
  private static final long serialVersionUID = 1L;

  /** What the option gives. */
  public enum Kind {
    UNITS,
    SHIP,
    REPAIR
  }

  private final Kind kind;
  // UNITS: the type and how many
  private final @Nullable UnitType unitType;
  private final int count;
  // UNITS: the land zones they may go to (as an answer, one for each unit); REPAIR: where it is
  private final List<Territory> zones;
  // SHIP: the ship on the build queue; REPAIR: the damaged facility
  private final @Nullable Unit unit;

  private RecruitmentOption(
      final Kind kind,
      final @Nullable UnitType unitType,
      final int count,
      final List<Territory> zones,
      final @Nullable Unit unit) {
    this.kind = kind;
    this.unitType = unitType;
    this.count = count;
    this.zones = List.copyOf(zones);
    this.unit = unit;
  }

  /** {@code count} units of {@code type}, each to one of {@code zones}. */
  public static RecruitmentOption units(
      final UnitType type, final int count, final List<Territory> zones) {
    return new RecruitmentOption(Kind.UNITS, type, count, zones, null);
  }

  /** The advance of {@code ship} one stage on the build queue. */
  public static RecruitmentOption ship(final Unit ship) {
    return new RecruitmentOption(Kind.SHIP, null, 0, List.of(), ship);
  }

  /** The full repair of {@code facility} in {@code where}. */
  public static RecruitmentOption repair(final Unit facility, final Territory where) {
    return new RecruitmentOption(Kind.REPAIR, null, 0, List.of(where), facility);
  }

  /** This units option as an answer: the land zone each unit goes to. */
  public RecruitmentOption placing(final List<Territory> where) {
    return new RecruitmentOption(kind, unitType, count, where, unit);
  }

  /** Whether {@code other} gives the same as this, wherever its units go. */
  public boolean sameChoiceAs(final @Nullable RecruitmentOption other) {
    return other != null
        && kind == other.kind
        && Objects.equals(unitType, other.unitType)
        && count == other.count
        && Objects.equals(unit, other.unit);
  }

  /** E.g. "1 infantry", "advance battleship_2 on the build queue", "repair airbase in Paris". */
  public String describe() {
    return switch (kind) {
      case UNITS -> count + " " + name(unitType == null ? "" : unitType.getName());
      case SHIP ->
          "advance "
              + name(Objects.requireNonNull(unit).getType().getName())
              + " on the build queue";
      case REPAIR ->
          "repair "
              + name(Objects.requireNonNull(unit).getType().getName())
              + " in "
              + zones.get(0).getName();
    };
  }

  private static String name(final String type) {
    return type.replace('_', ' ');
  }

  @Override
  public String toString() {
    return describe();
  }
}
