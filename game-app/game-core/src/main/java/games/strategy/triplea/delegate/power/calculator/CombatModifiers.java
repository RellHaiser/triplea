package games.strategy.triplea.delegate.power.calculator;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GameSequence;
import games.strategy.triplea.Properties;
import java.util.Collection;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Combines a unit's combat modifiers under the "Only Highest Combat Bonus And Penalty Apply"
 * property (Global War 1936 rule 0.5): of all the bonuses and penalties a unit has in a round, only
 * the highest bonus and the highest penalty apply, penalties never take a value below 1, and a unit
 * without a value (0) is not modified.
 */
@UtilityClass
class CombatModifiers {

  /** Whether the game uses this rule (false when there is no game data, as in some tests). */
  static boolean onlyHighest(final @Nullable GameSequence gameSequence) {
    final GameData data = gameSequence == null ? null : gameSequence.getData();
    return data != null && Properties.getOnlyHighestCombatModifiers(data.getProperties());
  }

  static int apply(final int baseValue, final Collection<Integer> modifiers) {
    if (baseValue <= 0) {
      return baseValue;
    }
    final int bonus = modifiers.stream().mapToInt(Integer::intValue).max().orElse(0);
    final int penalty = modifiers.stream().mapToInt(Integer::intValue).min().orElse(0);
    final int value = baseValue + Math.max(bonus, 0) + Math.min(penalty, 0);
    return Math.max(value, 1);
  }
}
