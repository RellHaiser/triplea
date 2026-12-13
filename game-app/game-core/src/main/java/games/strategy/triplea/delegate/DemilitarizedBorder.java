package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.delegate.Abilities.Ability;
import lombok.experimental.UtilityClass;

/**
 * Borders a nation may not fortify (e.g. Global War 1936 rule 15.6, France's Demilitarized Border:
 * "France may not build a Fortification on the border with Belgium as long as Belgium is neutral").
 *
 * <p>An ability of kind "demilitarizedBorder" ({@link Abilities}): new border defenses of {@code
 * units} placed by the nation may not face a land zone that {@code borderWith} possesses while
 * {@code borderWith} is neutral: in no alliance, at war with no one and allied to no one. Border
 * defenses already in place are not affected, nor those guarding a whole zone (a city or Special
 * Fortification Area, rule 13.2.6), which face no border.
 */
@UtilityClass
public final class DemilitarizedBorder {
  static final String KIND = "demilitarizedBorder";

  /**
   * Whether a new border defense of {@code type} that {@code zone}'s possessor places there may not
   * face {@code border}.
   */
  public static boolean bars(final UnitType type, final Territory zone, final Territory border) {
    if (border.isWater()) {
      return false;
    }
    final GameState data = zone.getData();
    for (final Ability a : Abilities.of(zone.getOwner(), KIND)) {
      if (!a.list("units").contains(type.getName())) {
        continue;
      }
      final GamePlayer other = data.getPlayerList().getPlayerId(a.get("borderWith"));
      if (other != null && border.isOwnedBy(other) && isNeutral(data, other)) {
        return true;
      }
    }
    return false;
  }

  /** Whether {@code nation} is neutral: in no alliance, at war with no one, allied to no one. */
  static boolean isNeutral(final GameState data, final GamePlayer nation) {
    // in no alliance: TripleA then names the player's own as its alliance
    if (!data.getAllianceTracker().getAlliancesPlayerIsIn(nation).stream()
        .allMatch(a -> a.equals(nation.getName()))) {
      return false;
    }
    return data.getPlayerList().getPlayers().stream()
        .filter(p -> !p.equals(nation))
        .noneMatch(
            p ->
                data.getRelationshipTracker().isAtWar(nation, p)
                    || data.getRelationshipTracker().isAllied(nation, p));
  }
}
