package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.TerritoryAttachment;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Border defenses: units that guard some borders of their territory (e.g. Global War 1936
 * fortifications and coastal artillery, rules 13.2.6-13.2.7). The territory's {@code borderDefense}
 * option lists the borders a unit type guards; a type not listed guards the whole territory.
 */
public final class BorderDefenses {
  private BorderDefenses() {}

  /**
   * Whether {@code defense}, standing in {@code site}, guards the border towards {@code from}. A
   * unit guarding the whole territory guards every border, and attacks of unknown origin; one
   * guarding listed borders guards only those.
   */
  public static boolean guards(
      final Unit defense, final Territory site, final @Nullable Territory from) {
    final Optional<Set<Territory>> borders =
        TerritoryAttachment.get(site).flatMap(ta -> ta.getGuardedBorders(defense.getType()));
    return borders.isEmpty() || (from != null && borders.get().contains(from));
  }

  /**
   * The border defense effects ({@code borderDefenseEffect}) of the units among {@code defenders}
   * that guard the border from {@code from} into {@code site}.
   */
  public static List<TerritoryEffect> defenseEffects(
      final Collection<Unit> defenders, final Territory site, final @Nullable Territory from) {
    return defenders.stream()
        .filter(u -> u.getUnitAttachment().getBorderDefenseEffect().isPresent())
        .filter(u -> guards(u, site, from))
        .map(u -> u.getUnitAttachment().getBorderDefenseEffect().orElseThrow())
        .distinct()
        .toList();
  }

  /**
   * Whether entering {@code to} from {@code from} crosses a border guarded by a fortification (a
   * unit with a border defense effect) of an enemy of {@code player}.
   */
  public static boolean crossesEnemyFortification(
      final Territory from, final Territory to, final GamePlayer player) {
    return to.getUnitCollection().stream()
        .anyMatch(
            u ->
                u.getUnitAttachment().getBorderDefenseEffect().isPresent()
                    && Matches.enemyUnit(player).test(u)
                    && guards(u, to, from));
  }

  /**
   * Whether a path passes through (enters and leaves) a territory across a border guarded by an
   * enemy fortification. Units cannot blitz on through such a border.
   */
  public static boolean passesEnemyFortification(
      final List<Territory> path, final GamePlayer player) {
    for (int i = 1; i < path.size() - 1; i++) {
      if (crossesEnemyFortification(path.get(i - 1), path.get(i), player)) {
        return true;
      }
    }
    return false;
  }
}
