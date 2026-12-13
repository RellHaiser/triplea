package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.delegate.Dak;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.data.DakChoice;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.triplea.java.collections.IntegerMap;

/**
 * The AI's corps sent abroad (e.g. Global War 1936 rule 15.1, the DAK, {@link Dak}).
 *
 * <ul>
 *   <li>It creates the corps from land zones out of danger (no Enemy land unit can reach them,
 *       {@link ProFactoryMoves#enemyAttack}), the strongest units first, leaving at least one of
 *       its land units in each zone; the game keeps to the corps' limits.
 *   <li>It sends the corps to the zone in most danger, and replaces every unit it can.
 *   <li>It recalls its units only when no zone the corps goes to is Friendly any more, to the Home
 *       Country zone in most danger.
 * </ul>
 */
public final class ProDak {
  private ProDak() {}

  public static Collection<Unit> chooseUnits(
      final GamePlayer player, final DakChoice choice, final Map<Territory, List<Unit>> units) {
    final GameData data = player.getData();
    return switch (choice) {
      case CREATE -> {
        final List<Unit> out = new ArrayList<>();
        for (final Map.Entry<Territory, List<Unit>> e : units.entrySet()) {
          if (ProFactoryMoves.enemyAttack(data, player, e.getKey()) > 0) {
            continue;
          }
          final long own =
              e.getKey()
                  .getUnitCollection()
                  .countMatches(
                      Matches.unitIsOwnedBy(player)
                          .and(Matches.unitIsLand())
                          .and(Matches.unitIsNotInfrastructure()));
          final List<Unit> here =
              e.getValue().stream()
                  .sorted(
                      Comparator.comparingInt(
                              (Unit u) -> -u.getUnitAttachment().getAttack(u.getOwner()))
                          .thenComparing(u -> u.getId().toString()))
                  .limit(Math.max(0, own - 1))
                  .toList();
          out.addAll(here);
        }
        out.sort(
            Comparator.comparingInt((Unit u) -> -u.getUnitAttachment().getAttack(u.getOwner()))
                .thenComparing(u -> u.getId().toString()));
        yield out;
      }
      case RECALL ->
          Dak.friendlyDestinations(data, player).isEmpty()
              ? units.values().stream().flatMap(List::stream).toList()
              : List.of();
    };
  }

  public static IntegerMap<UnitType> chooseReplacements(final IntegerMap<UnitType> missing) {
    return new IntegerMap<>(missing);
  }

  /** The zone in most danger, by name for a tie. */
  public static @Nullable Territory chooseZone(
      final GamePlayer player, final List<Territory> options) {
    if (options.isEmpty()) {
      return null;
    }
    final GameData data = player.getData();
    return options.stream()
        .max(
            Comparator.comparingInt((Territory t) -> ProFactoryMoves.enemyAttack(data, player, t))
                .thenComparing(Territory::getName, Comparator.reverseOrder()))
        .orElseThrow();
  }
}
