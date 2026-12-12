package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.CanalAttachment;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import java.util.Collection;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * The USA's income-determined ship movement (Global War 1936, USA sheet): "USA can neither ... move
 * ships ... until it reaches certain income levels: 35 IPP: Move ships. Ships must end movement
 * bordering US land zones, but may not move through the Panama Canal. May perform escort duty for
 * Allied convoy lines in the Atlantic Ocean within 3 sea zones of US Home Country. 63 IPP: ... Move
 * ships through Panama Canal."
 *
 * <p>For a player with PlayerAttachment shipsFreeFrom: below shipsMoveFrom income its naval units
 * do not move (into or out of port either); below shipsFreeFrom each move of them ends in a sea
 * zone beside a land zone it possesses (or in port at one), keeps out of the canal shipsKeepOutOf,
 * and they escort only on convoy lines in sea zones whose names start escortSeas and that have
 * TerritoryAttachment monroeDoctrine. Income is the income of the moment ({@link
 * StagedTechnology#income}); once at Wartime Income every limit is lifted. A Monroe Doctrine attack
 * is made "regardless of ... income determined movement restrictions" ({@link
 * games.strategy.triplea.delegate.battle.PeaceAttacks}).
 */
public final class ShipLimits {
  private ShipLimits() {}

  private static int freeFrom(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa == null ? 0 : pa.getShipsFreeFrom();
  }

  /** Whether {@code player}'s ships are limited now. */
  public static boolean limited(final GameState data, final GamePlayer player) {
    return freeFrom(player) > 0
        && !PlayerAttachment.hasReachedWartimeIncome(player)
        && StagedTechnology.income(data, player) < freeFrom(player);
  }

  /** Whether {@code player}'s ships may not move at all now. */
  public static boolean mayNotMove(final GameState data, final GamePlayer player) {
    return limited(data, player)
        && StagedTechnology.income(data, player) < PlayerAttachment.get(player).getShipsMoveFrom();
  }

  /** Naval units that may not move now (for the AI). */
  public static Predicate<Unit> unitMayNotMove(final GameState data) {
    return u -> u.getUnitAttachment().isSea() && mayNotMove(data, u.getOwner());
  }

  /** Why {@code player} may not move {@code units} along {@code route}, or null. */
  public static @Nullable String error(
      final GameState data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    if (!limited(data, player)
        || units.stream().noneMatch(u -> u.isOwnedBy(player) && u.getUnitAttachment().isSea())) {
      return null;
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final String who = player.getName().replace('_', ' ');
    if (mayNotMove(data, player)) {
      return who
          + "'s ships may not move until its income reaches "
          + pa.getShipsMoveFrom()
          + " IPP";
    }
    final String canal = pa.getShipsKeepOutOf();
    if (canal != null
        && route.getAllTerritories().stream()
            .anyMatch(
                t ->
                    CanalAttachment.get(t, route).stream()
                        .anyMatch(c -> c.getCanalName().equals(canal)))) {
      return who
          + "'s ships may not move through the "
          + canal
          + " until its income reaches "
          + pa.getShipsFreeFrom()
          + " IPP";
    }
    final Territory end = route.getEnd();
    final boolean beside =
        (!end.isWater() && end.isOwnedBy(player))
            || data.getMap().getNeighbors(end, Matches.territoryIsLand()).stream()
                .anyMatch(t -> t.isOwnedBy(player));
    return beside
        ? null
        : who
            + "'s ships must end their movement beside its land zones until its income reaches "
            + pa.getShipsFreeFrom()
            + " IPP";
  }

  /** Whether {@code player}'s ships may escort convoy lines in {@code sea}. */
  public static boolean mayEscortIn(
      final GameState data, final GamePlayer player, final Territory sea) {
    if (!limited(data, player)) {
      return true;
    }
    if (mayNotMove(data, player)) {
      return false;
    }
    final String prefix = PlayerAttachment.get(player).getEscortSeas();
    return (prefix == null || sea.getName().startsWith(prefix))
        && TerritoryAttachment.get(sea).map(TerritoryAttachment::isMonroeDoctrine).orElse(false);
  }
}
