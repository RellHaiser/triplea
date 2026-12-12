package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Units that may attack only paired 1:1 with other land units in the nation's Home Country, a
 * special ability of kind "pairedAttack" ({@link Abilities}); rule 15.3, For the Motherland: "USSR
 * may use its Militia for attacking in its Home Country paired 1:1 with other land units."
 *
 * <p>Fields: "units" (the unit types, which otherwise may not combat move) and "attack" (their
 * attack value; the USSR sheet's build chart prints Militia attack 1, the user's reading,
 * 2026-12-12). A combat move of these units must end in an attack (an enemy land zone, or one with
 * enemy units) in the nation's Home Country, and in each such zone they may be at most as many as
 * the nation's other land units moved there. A move that pairs them depends on the moves that
 * brought the other land units, so those cannot be undone first.
 */
@UtilityClass
public final class PairedAttacks {

  public static final String KIND = "pairedAttack";

  private static List<Ability> abilities(final @Nullable GamePlayer player) {
    final PlayerAttachment pa = player == null ? null : PlayerAttachment.get(player);
    if (pa == null || pa.getAbility().stream().noneMatch(e -> e.contains("kind=" + KIND))) {
      return List.of();
    }
    return Abilities.of(player, KIND);
  }

  private static Optional<Ability> abilityFor(final GamePlayer player, final UnitType type) {
    return abilities(player).stream()
        .filter(a -> a.list("units").contains(type.getName()))
        .findFirst();
  }

  /** Whether {@code unit} is one its owner may attack with only paired. */
  public static boolean isPaired(final Unit unit) {
    return abilityFor(unit.getOwner(), unit.getType()).isPresent();
  }

  /** {@code player}'s attack value for {@code type}, if an ability gives one. */
  public static Optional<Integer> attack(final GamePlayer player, final UnitType type) {
    return abilityFor(player, type)
        .filter(a -> a.get("attack") != null)
        .map(a -> a.integer("attack"));
  }

  private static Predicate<Unit> otherLand(final GamePlayer player) {
    return Matches.unitIsOwnedBy(player)
        .and(Matches.unitIsLand())
        .and(Matches.unitIsNotInfrastructure())
        .and(u -> !isPaired(u));
  }

  private static boolean isAttack(
      final GameState data, final GamePlayer player, final Territory t) {
    return !t.isWater()
        && (data.getRelationshipTracker().isAtWar(player, t.getOwner())
            || t.getUnitCollection().anyMatch(Matches.enemyUnit(player)));
  }

  /** Whether {@code unit} may attack {@code t} (for the AI's planning; pairing aside). */
  public static boolean mayAttack(final GamePlayer player, final Unit unit, final Territory t) {
    return !isPaired(unit)
        || (PlayerAttachment.isHomeCountry(player, t) && isAttack(player.getData(), player, t));
  }

  /** Why {@code player} may not make this combat move, or null. */
  public static @Nullable String moveError(
      final GameState data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final List<Unit> paired =
        units.stream()
            .filter(Matches.unitIsOwnedBy(player))
            .filter(PairedAttacks::isPaired)
            .toList();
    if (paired.isEmpty() || route.numberOfSteps() == 0) {
      return null;
    }
    final Ability a = abilityFor(player, paired.get(0).getType()).orElseThrow();
    final Territory end = route.getEnd();
    if (!isAttack(data, player, end) || !PlayerAttachment.isHomeCountry(player, end)) {
      return paired.get(0).getType().getName()
          + " may move in combat movement only to attack in "
          + player.getName()
          + "'s Home Country ("
          + a.name()
          + ")";
    }
    final long pairedThere =
        end.getUnitCollection().stream()
                .filter(Matches.unitIsOwnedBy(player))
                .filter(PairedAttacks::isPaired)
                .count()
            + paired.size();
    final long othersThere =
        end.getUnitCollection().stream().filter(otherLand(player)).count()
            + units.stream().filter(otherLand(player)).count();
    if (pairedThere > othersThere) {
      return paired.get(0).getType().getName()
          + " may attack only paired 1:1 with other land units: move the other land units first ("
          + a.name()
          + ")";
    }
    return null;
  }

  /**
   * The moves {@code current} depends on: those that brought the other land units its paired units
   * are paired with.
   */
  public static void addDependencies(
      final GamePlayer player, final UndoableMove current, final List<UndoableMove> earlier) {
    if (current.getUnits().stream().noneMatch(PairedAttacks::isPaired)) {
      return;
    }
    for (final UndoableMove other : earlier) {
      if (other != current
          && current.getEnd().equals(other.getEnd())
          && other.getUnits().stream().anyMatch(otherLand(player))) {
        current.addDependency(other);
      }
    }
  }
}
