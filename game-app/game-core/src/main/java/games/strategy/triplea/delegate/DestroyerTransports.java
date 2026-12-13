package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Destroyer Transports (Global War 1936 rule 15.4), a special ability of kind "shipTransport"
 * ({@link Abilities}): "May transport Marines on its Destroyers, one per ship. These may
 * amphibiously assault from the Destroyer. While transporting Marines, Destroyers have -1 movement.
 * May not continue moving after unloading."
 *
 * <p>Fields: "ships" (the unit types that carry, Destroyers), "units" (what they carry, Marines),
 * "count" (how many per ship, 1) and "movement" (the movement they lose while carrying, 1).
 *
 * <ul>
 *   <li>The nation's ships of these types are combat transports with room for "count" of the
 *       largest of "units" (UnitAttachment {@code getTransportCapacity(player)}); other nations'
 *       ships of the type carry nothing. Only "units" may board them.
 *   <li>A ship carrying units has "movement" less: a move may not cost more than its movement left
 *       less "movement". My reading: the -1 counts against the ship's movement for the whole Player
 *       Turn while it carries, so a ship that moved before taking Marines on has 1 less left.
 *   <li>A ship that has unloaded this turn may not move again.
 * </ul>
 */
@UtilityClass
public final class DestroyerTransports {

  public static final String KIND = "shipTransport";

  private static List<Ability> abilities(final @Nullable GamePlayer player) {
    final PlayerAttachment pa = player == null ? null : PlayerAttachment.get(player);
    if (pa == null || pa.getAbility().stream().noneMatch(e -> e.contains("kind=" + KIND))) {
      return List.of();
    }
    return Abilities.of(player, KIND);
  }

  private static Optional<Ability> abilityFor(
      final @Nullable GamePlayer player, final UnitType type) {
    return abilities(player).stream()
        .filter(a -> a.list("ships").contains(type.getName()))
        .findFirst();
  }

  /** The room an ability gives {@code player}'s ships of {@code type}, if it does. */
  public static Optional<Integer> capacity(final @Nullable GamePlayer player, final UnitType type) {
    return abilityFor(player, type)
        .map(
            a -> {
              int cost = 0;
              for (final String name : a.list("units")) {
                final UnitType carried =
                    type.getData().getUnitTypeList().getUnitType(name).orElse(null);
                if (carried != null) {
                  cost = Math.max(cost, carried.getUnitAttachment().getTransportCost());
                }
              }
              return Math.max(1, a.integer("count")) * Math.max(cost, 1);
            });
  }

  /** Whether {@code unit} is a transport by an ability. */
  public static boolean isTransport(final Unit unit) {
    return abilityFor(unit.getOwner(), unit.getType()).isPresent();
  }

  /** Whether {@code transport} may carry {@code unit}: by an ability only its "units". */
  public static boolean mayCarry(final Unit transport, final Unit unit) {
    return abilityFor(transport.getOwner(), transport.getType())
        .map(a -> a.list("units").contains(unit.getType().getName()))
        .orElse(true);
  }

  /** The movement {@code transport} loses while it carries units (0 if none or empty). */
  public static int movementPenalty(final Unit transport) {
    return abilityFor(transport.getOwner(), transport.getType())
        .filter(a -> !transport.getTransporting().isEmpty())
        .map(a -> a.integer("movement"))
        .orElse(0);
  }

  /** The movement the AI may plan for {@code transport} as a transport: one carrying units. */
  public static int plannedRange(final Unit transport, final int range) {
    return abilityFor(transport.getOwner(), transport.getType())
        .map(a -> Math.max(0, range - a.integer("movement")))
        .orElse(range);
  }

  /** Why {@code units} may not move along {@code route}, or null. */
  public static @Nullable String moveError(
      final GamePlayer player, final Collection<Unit> units, final Route route) {
    if (route.numberOfSteps() == 0 || abilities(player).isEmpty()) {
      return null;
    }
    for (final Unit unit : units) {
      final Optional<Ability> a = abilityFor(unit.getOwner(), unit.getType());
      if (a.isEmpty()) {
        continue;
      }
      if (!unit.getUnloaded().isEmpty()) {
        return unit.getType().getName()
            + " may not continue moving after unloading ("
            + a.get().name()
            + ")";
      }
      final int penalty = movementPenalty(unit);
      if (penalty > 0
          && route
                  .getMovementCost(unit)
                  .compareTo(unit.getMovementLeft().subtract(BigDecimal.valueOf(penalty)))
              > 0) {
        return unit.getType().getName()
            + " carrying "
            + String.join(" or ", a.get().list("units"))
            + " has "
            + penalty
            + " movement less ("
            + a.get().name()
            + ")";
      }
    }
    return null;
  }
}
