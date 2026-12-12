package games.strategy.triplea.delegate.data;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import java.io.Serializable;
import java.util.List;
import lombok.Getter;

/**
 * A nation an influence roll may be made on (e.g. Global War 1936 rules 15.2, 15.4: a Chinese
 * warlord): the roll succeeds at or under {@code success}, the number of adjacent land zones the
 * roller possesses, less 1 for each IPP spent, up to {@code maxSpend}. As an answer, {@code spend}
 * is what the roller spends.
 */
@Getter
public final class InfluenceOption implements Serializable {
  private static final long serialVersionUID = 1L;

  private final GamePlayer target;
  // the target's land zones
  private final List<Territory> zones;
  private final int success;
  private final int maxSpend;
  private final int spend;

  public InfluenceOption(
      final GamePlayer target,
      final List<Territory> zones,
      final int success,
      final int maxSpend,
      final int spend) {
    this.target = target;
    this.zones = List.copyOf(zones);
    this.success = success;
    this.maxSpend = maxSpend;
    this.spend = spend;
  }

  /** This option, spending {@code ipp} IPP. */
  public InfluenceOption withSpend(final int ipp) {
    return new InfluenceOption(target, zones, success, maxSpend, ipp);
  }

  @Override
  public String toString() {
    return target.getName().replace('_', ' ')
        + " (succeeds on "
        + success
        + " or less, "
        + String.join(", ", zones.stream().map(Territory::getName).toList())
        + ")";
  }
}
