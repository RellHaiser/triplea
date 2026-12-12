package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.Collection;
import java.util.List;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Movement bonuses from facilities, and the Naval Supply penalty, when the game has Supply Paths
 * ({@link SupplyPaths}; e.g. Global War 1936 rules 11.4, 13.2). Given at the start of a player's
 * movement, as TripleA's bonus movement is, to the units the player moves:
 *
 * <ul>
 *   <li>A facility (UnitAttachment givesMovement) gives its bonus to the units in its land zone,
 *       and, from a land zone, to naval units in the sea zones it faces ({@link
 *       Unit#getSeaFacing()}, or any beside it). Only while its land zone is in the player's Supply
 *       Paths, it is the player's or an ally's, it is not disabled (damaged), and not every sea
 *       zone it faces is blockaded. Bonuses are not cumulative: the greatest applies.
 *   <li>A surface ship (a naval unit that cannot submerge) of a player with PlayerAttachment
 *       navalSupply, in a sea zone outside its Naval Supply, has 1 movement less. Raiders ({@link
 *       EscortsAndRaiders}) do not.
 * </ul>
 *
 * <p>Without Supply Paths, TripleA's own bonus movement applies (MoveDelegate).
 */
@UtilityClass
public final class FacilityMovement {

  public static boolean inUse(final GameData data) {
    return SupplyPaths.inUse(data);
  }

  /** Whether {@code player}'s surface ships lose a point of movement out of Naval Supply. */
  public static boolean hasNavalSupplyPenalty(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.isNavalSupply();
  }

  /**
   * The bonus movement, as a change, for the units {@code player} moves in {@code territories}.
   *
   * @param bonuses whether facilities give bonuses (property "Units May Give Bonus Movement")
   */
  public static Change giveBonusMovement(
      final GameData data,
      final GamePlayer player,
      final boolean bonuses,
      final Collection<Territory> territories) {
    final SupplyPaths.Supply supply = SupplyPaths.of(data, player);
    final CompositeChange change = new CompositeChange();
    for (final Territory t : territories) {
      for (final Unit u : t.getUnits()) {
        if (!movedBy(u, player)) {
          continue;
        }
        final int bonus = bonus(data, player, u, t, supply, bonuses, EscortsAndRaiders.isRaider(u));
        if (bonus != u.getBonusMovement()) {
          change.add(ChangeFactory.unitPropertyChange(u, bonus, Unit.PropertyName.BONUS_MOVEMENT));
        }
      }
    }
    return change;
  }

  /**
   * The bonus movement of {@code unit} in {@code t} at the start of {@code player}'s movement: the
   * greatest a facility gives it, less 1 out of Naval Supply unless it is a {@code raider}; never
   * below minus its movement.
   */
  public static int bonus(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final Territory t,
      final SupplyPaths.Supply supply,
      final boolean bonuses,
      final boolean raider) {
    int bonus = bonuses ? facilityBonus(data, player, unit, t, supply) : 0;
    if (t.isWater()
        && !raider
        && isSurfaceShip(unit)
        && hasNavalSupplyPenalty(player)
        && !supply.sea().contains(t)) {
      bonus--;
    }
    return Math.max(bonus, -unit.getUnitAttachment().getMovement(player));
  }

  private static int facilityBonus(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final Territory t,
      final SupplyPaths.Supply supply) {
    int best = 0;
    if (t.isWater()) {
      if (!Matches.unitIsSea().test(unit)) {
        return 0;
      }
      for (final Territory land : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
        for (final Unit giver : land.getUnits()) {
          if (gives(data, player, giver, unit, land, supply)
              && ShipyardProduction.seas(data, giver, land).contains(t)) {
            best =
                Math.max(best, giver.getUnitAttachment().getGivesMovement().getInt(unit.getType()));
          }
        }
      }
    } else {
      for (final Unit giver : t.getUnits()) {
        if (gives(data, player, giver, unit, t, supply)) {
          best =
              Math.max(best, giver.getUnitAttachment().getGivesMovement().getInt(unit.getType()));
        }
      }
    }
    return best;
  }

  private static boolean gives(
      final GameData data,
      final GamePlayer player,
      final Unit giver,
      final Unit unit,
      final Territory land,
      final SupplyPaths.Supply supply) {
    final UnitAttachment ua = giver.getUnitAttachment();
    if (ua.getGivesMovement().getInt(unit.getType()) <= 0
        || giver.equals(unit)
        || !Matches.unitIsNotDisabled().test(giver)
        || !(Matches.alliedUnit(player).test(giver)
            || CivilWar.opensFacilities(data, giver.getOwner(), player))
        || !supply.land().contains(land)) {
      return false;
    }
    final List<Territory> seas = ShipyardProduction.seas(data, giver, land);
    return seas.isEmpty() || !supply.blockaded().containsAll(seas);
  }

  /** Surface ships: naval units that cannot submerge. */
  public static boolean isSurfaceShip(final Unit unit) {
    return Matches.unitIsSea().test(unit) && !Matches.unitCanEvade().test(unit);
  }

  /** The units a player moves: its own, and those given to it (e.g. the Commonwealth's). */
  private static boolean movedBy(final Unit unit, final GamePlayer player) {
    if (unit.isOwnedBy(player)) {
      return true;
    }
    final PlayerAttachment pa = PlayerAttachment.get(unit.getOwner());
    return pa != null && pa.getGiveUnitControl().contains(player);
  }

  /**
   * The movement an enemy unit would have at the start of its owner's next turn, for the AI: its
   * movement plus the bonus it would get there now.
   */
  public static int expectedMovement(
      final GameData data,
      final Unit unit,
      final Territory t,
      final @Nullable SupplyPaths.Supply supply) {
    final GamePlayer owner = unit.getOwner();
    final int movement = unit.getUnitAttachment().getMovement(owner);
    if (supply == null) {
      return movement;
    }
    final boolean bonuses =
        games.strategy.triplea.Properties.getUnitsMayGiveBonusMovement(data.getProperties());
    return movement
        + bonus(data, owner, unit, t, supply, bonuses, EscortsAndRaiders.isRaider(unit));
  }
}
