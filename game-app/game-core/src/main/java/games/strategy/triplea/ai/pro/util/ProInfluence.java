package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.data.InfluenceOption;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * The AI's influence roll (e.g. Global War 1936 rules 15.2, 15.4): on the nation worth most times
 * the chance of success, spending what raises the chance (the highest result backfires whatever is
 * spent); no roll when the chance is no better than the backfire's.
 */
@UtilityClass
public final class ProInfluence {

  public static @Nullable InfluenceOption choose(
      final GameState data, final GamePlayer player, final List<InfluenceOption> options) {
    final int sides = player.getData().getDiceSides();
    return options.stream()
        .map(o -> o.withSpend(Math.min(o.getMaxSpend(), Math.max(0, sides - 1 - o.getSuccess()))))
        .filter(o -> o.getSuccess() + o.getSpend() >= 2)
        .max(
            Comparator.comparingDouble(
                    (InfluenceOption o) ->
                        value(o) * Math.min(o.getSuccess() + o.getSpend(), sides - 1))
                .thenComparing(o -> o.getTarget().getName()))
        .orElse(null);
  }

  /** What the nation's land zones and units are worth. */
  private static double value(final InfluenceOption option) {
    double value = 0;
    for (final Territory t : option.getZones()) {
      value += 1 + TerritoryAttachment.getProduction(t);
      value += t.getUnitCollection().countMatches(Matches.unitIsOwnedBy(option.getTarget()));
    }
    return value;
  }
}
