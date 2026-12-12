package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.player.Player;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * Port attacks (e.g. Global War 1936 rule 10.6.4): aircraft with UnitAttachment attacksPorts, the
 * ship types they can hit, attack enemy ships in port ({@link InPort}) from a sea zone the facility
 * faces. Their owner is asked when their combat move ends in such a sea zone or, if they did not
 * move, at the start of combat. The battle is {@link
 * games.strategy.triplea.delegate.battle.PortAttackBattle}.
 */
@UtilityClass
public final class PortAttacks {

  public static boolean inUse(final GameState data) {
    return data.getUnitTypeList().stream()
        .anyMatch(t -> !t.getUnitAttachment().getAttacksPorts().isEmpty());
  }

  public static boolean canAttack(final Unit unit) {
    return !unit.getUnitAttachment().getAttacksPorts().isEmpty();
  }

  /** Whether {@code aircraft} can hit {@code ship}. */
  public static boolean canHit(final Unit aircraft, final Unit ship) {
    return aircraft.getUnitAttachment().getAttacksPorts().contains(ship.getType());
  }

  /** The ships of {@code player}'s enemies in port at {@code facility} in {@code land}. */
  public static List<Unit> ships(
      final GamePlayer player, final Unit facility, final Territory land) {
    return land.getMatches(
        u ->
            Matches.unitIsSea().test(u)
                && InPort.isInPort(u)
                && facility.equals(u.getInPort())
                && u.getOwner().isAtWar(player));
  }

  /** The facilities {@code aircraft} could attack from {@code sea}, with their land zones. */
  public static Map<Unit, Territory> facilities(
      final GameState data,
      final GamePlayer player,
      final Territory sea,
      final Collection<Unit> aircraft) {
    final Map<Unit, Territory> out = new LinkedHashMap<>();
    if (!sea.isWater()) {
      return out;
    }
    data.getMap().getNeighbors(sea, Matches.territoryIsLand()).stream()
        .filter(land -> land.getOwner().isAtWar(player))
        .sorted(Comparator.comparing(Territory::getName))
        .forEach(
            land ->
                land.getMatches(f -> !f.getUnitAttachment().getTakesInPort().isEmpty()).stream()
                    .filter(f -> InPort.seas(data, f, land).contains(sea))
                    .filter(
                        f ->
                            ships(player, f, land).stream()
                                .anyMatch(ship -> aircraft.stream().anyMatch(a -> canHit(a, ship))))
                    .forEach(f -> out.put(f, land)));
    return out;
  }

  /** The facility {@code player} chooses to attack with {@code aircraft} from {@code sea}. */
  public static Optional<Map.Entry<Unit, Territory>> ask(
      final GamePlayer player,
      final Player remote,
      final Territory sea,
      final Collection<Unit> aircraft) {
    if (aircraft.isEmpty()) {
      return Optional.empty();
    }
    final Map<Unit, Territory> facilities = facilities(sea.getData(), player, sea, aircraft);
    if (facilities.isEmpty() || !remote.shouldBomberBomb(sea)) {
      return Optional.empty();
    }
    final Unit target =
        facilities.size() == 1
            ? facilities.keySet().iterator().next()
            : remote.whatShouldBomberBomb(
                sea, new ArrayList<>(facilities.keySet()), new ArrayList<>(aircraft));
    return target == null || !facilities.containsKey(target)
        ? Optional.empty()
        : Optional.of(Map.entry(target, facilities.get(target)));
  }
}
