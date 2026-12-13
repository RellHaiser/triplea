package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.CollectionUtils;

/**
 * Placement rules from the unit attachment that apply whatever the game properties (e.g. Global War
 * 1936 rule 12.1): units placed without a factory and their limits per territory, and Home Country
 * placement.
 */
@UtilityClass
public final class PlacementLimits {

  /**
   * Land units placed without a factory, which use no factory capacity, upgrades, which are never
   * placed themselves, and bases received by Lend-lease (Unit lendLeased). Also the types their
   * owner places by Decentralized Production ({@link SpecialProduction}).
   */
  public static Predicate<Unit> unitIsPlacedWithoutFactory() {
    return u -> {
      final UnitAttachment ua = u.getUnitAttachment();
      return ua.getUpgradesTo() != null
          || u.isLendLeased()
          || (ua.isPlacedWithoutFactory() && !ua.isSea() && !ua.isConstruction())
          || SpecialProduction.decentralized(u.getOwner(), u.getType());
    };
  }

  /**
   * As {@link #unitIsPlacedWithoutFactory()}, and the types their owner places in {@code to} by a
   * railroad or a road ({@link SpecialProduction}).
   */
  public static Predicate<Unit> unitIsPlacedWithoutFactory(final Territory to) {
    return unitIsPlacedWithoutFactory()
        .or(u -> SpecialProduction.placedWithoutFactory(u.getOwner(), u.getType(), to));
  }

  /** Upgrades: bought to turn one of the player's units into another type where it stands. */
  public static Predicate<Unit> unitIsUpgrade() {
    return u -> u.getUnitAttachment().getUpgradesTo() != null;
  }

  /**
   * The units among {@code candidates} (units in {@code to} at the start of the step) that an
   * upgrade of type {@code token} may turn, for {@code player}: units of an upgradesFrom type, not
   * on a transport, of its own or of the players it gives its units to (giveUnitControl, e.g. the
   * British Commonwealth's FEC and ANZAC giving theirs to Great Britain). None at sea, none where
   * the Home Country rule bars the new type, and none for a facility unless {@code player} has held
   * {@code to} since the start of the turn.
   */
  public static List<Unit> upgradeSources(
      final UnitType token,
      final Territory to,
      final GamePlayer player,
      final Collection<Unit> candidates,
      final boolean heldSinceTurnStart) {
    final UnitAttachment ua = token.getUnitAttachment();
    final UnitType target = ua.getUpgradesTo();
    if (target == null || to.isWater() || !homeCountryAllows(target, to, player)) {
      return List.of();
    }
    if (target.getUnitAttachment().isInfrastructure()
        && (!to.isOwnedBy(player) || !heldSinceTurnStart)) {
      return List.of();
    }
    final Set<UnitType> from = ua.getUpgradesFrom();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final List<GamePlayer> givenTo = pa == null ? List.of() : pa.getGiveUnitControl();
    return CollectionUtils.getMatches(
        candidates,
        u ->
            (u.isOwnedBy(player) || givenTo.contains(u.getOwner()))
                && from.contains(u.getType())
                && !Matches.unitIsBeingTransported().test(u)
                // rule 15.3: a factory moved this Player Turn may not be upgraded
                && !FactoryMoves.movedThisTurn(u));
  }

  /**
   * Whether {@code type}'s Home Country rule (if any) lets {@code player} place it in {@code to}.
   */
  public static boolean homeCountryAllows(
      final UnitType type, final Territory to, final GamePlayer player) {
    final String rule = type.getUnitAttachment().getHomeCountryPlacement();
    if (rule == null) {
      return true;
    }
    // e.g. Global War 1936 rule 15.5 (Canadian Industrial Capacity)
    final boolean inside =
        PlayerAttachment.isHomeCountry(player, to)
            || (rule.equals("inside") && HomeCountryAlso.buildAllowed(player, type, to));
    return rule.equals("inside") == inside;
  }

  /**
   * How many more units of {@code type}, a type placed without a factory, {@code player} may place
   * in {@code to} this turn: Integer.MAX_VALUE for no limit, 0 if none.
   *
   * @param placedThisTurn the units already placed in {@code to} this turn
   * @param heldSinceTurnStart false if {@code to} was conquered this turn
   */
  public static int factorylessCapacity(
      final UnitType type,
      final Territory to,
      final GamePlayer player,
      final Collection<Unit> placedThisTurn,
      final boolean heldSinceTurnStart) {
    final UnitAttachment ua = type.getUnitAttachment();
    if (!ua.isPlacedWithoutFactory() && !ua.isSea()) {
      // the player's own rights (Decentralized Production, railroads, roads)
      return SpecialProduction.capacity(player, type, to, heldSinceTurnStart);
    }
    if (!ua.isPlacedWithoutFactory()
        || ua.isSea()
        || to.isWater()
        || !to.isOwnedBy(player)
        || !heldSinceTurnStart
        || !homeCountryAllows(type, to, player)
        || ua.unitPlacementRestrictionsContain(to)
        || ua.getCanOnlyBePlacedInTerritoryValuedAtX() > TerritoryAttachment.getProduction(to)) {
      return 0;
    }
    final Predicate<Unit> ofType = Matches.unitIsOfType(type);
    int capacity = Integer.MAX_VALUE;
    final int perTurn = UnitAttachment.placementLimit(ua.getMaxPlacedPerTurnPerTerritory(), to);
    if (perTurn >= 0) {
      capacity = perTurn;
    }
    if (ua.getMaxPlacedPerTurnNotOriginal() >= 0
        && !Matches.territoryIsOriginallyOwnedBy(player).test(to)) {
      capacity = Math.min(capacity, ua.getMaxPlacedPerTurnNotOriginal());
    }
    if (capacity != Integer.MAX_VALUE) {
      capacity -= CollectionUtils.countMatches(placedThisTurn, ofType);
    }
    if (!PlayerAttachment.isHomeCountry(player, to)) {
      final int most = ua.getMaxOutsideHomeCountry(to, player);
      if (most >= 0) {
        final int there =
            to.getUnitCollection().countMatches(ofType.and(Matches.unitIsOwnedBy(player)));
        capacity = Math.min(capacity, most - there);
      }
    }
    return Math.max(0, capacity);
  }
}
