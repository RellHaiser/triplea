package games.strategy.triplea.ai;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.RelationshipTracker;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.delegate.Matches;
import java.util.Collection;
import java.util.Comparator;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * How the AI picks the border a newly placed border defense (fortification, coastal artillery)
 * faces: the one with the most danger behind it. Danger counts the units of players not allied to
 * the owner in the territory across the border (double) and in the territories next to it, land and
 * air units across a land border, ships and air units across a sea border; players at war count
 * three times as much as others. A land border with a territory of such a player adds to it.
 */
public final class BorderFacingChoice {
  private BorderFacingChoice() {}

  /** The border among {@code candidates} that {@code defense}, placed in {@code zone}, faces. */
  public static @Nullable Territory choose(
      final Unit defense, final Territory zone, final Collection<Territory> candidates) {
    final GamePlayer owner = defense.getOwner();
    return candidates.stream()
        .max(
            Comparator.<Territory>comparingInt(border -> danger(owner, zone, border))
                .thenComparing(Territory::getName, Comparator.reverseOrder()))
        .orElse(null);
  }

  /** The danger behind {@code border} for border defenses of {@code owner} in {@code zone}. */
  public static int danger(final GamePlayer owner, final Territory zone, final Territory border) {
    final RelationshipTracker relationships = owner.getData().getRelationshipTracker();
    final Predicate<Unit> threat =
        border.isWater()
            ? Matches.unitIsSea().or(Matches.unitIsAir())
            : Matches.unitIsLand().or(Matches.unitIsAir());
    int danger = 2 * unitDanger(owner, relationships, border, threat);
    for (final Territory next : border.getData().getMap().getNeighbors(border)) {
      if (!next.equals(zone) && next.isWater() == border.isWater()) {
        danger += unitDanger(owner, relationships, next, threat);
      }
    }
    if (!border.isWater() && !border.getOwner().isNull()) {
      danger += 4 * weight(owner, relationships, border.getOwner());
    }
    return danger;
  }

  private static int unitDanger(
      final GamePlayer owner,
      final RelationshipTracker relationships,
      final Territory territory,
      final Predicate<Unit> threat) {
    return territory.getUnitCollection().stream()
        .filter(threat)
        .mapToInt(u -> weight(owner, relationships, u.getOwner()))
        .sum();
  }

  private static int weight(
      final GamePlayer owner, final RelationshipTracker relationships, final GamePlayer other) {
    if (other.isNull() || relationships.isAllied(owner, other)) {
      return 0;
    }
    return relationships.isAtWar(owner, other) ? 3 : 1;
  }
}
