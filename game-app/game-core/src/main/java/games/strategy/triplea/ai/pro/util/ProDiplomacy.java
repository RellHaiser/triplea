package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Diplomacy;
import games.strategy.triplea.delegate.remote.IPurchaseDelegate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The AI's diplomacy (e.g. Global War 1936 rule 8.8): it recalls the diplomats it must (the least
 * developed, least valuable relationships first), rolls first for the nations it already has a
 * relationship with, then for new ones by the production of their Home Country, and makes its
 * anti-diplomacy roll against an enemy's most developed relationship.
 */
@UtilityClass
public final class ProDiplomacy {

  /** Makes the AI's diplomacy for its turn; whether it made any. */
  public static boolean roll(
      final IPurchaseDelegate purchaseDelegate, final GameData data, final GamePlayer player) {
    final Diplomacy.Orders orders = choose(data, player);
    if (orders.isEmpty()) {
      return false;
    }
    final String error = purchaseDelegate.rollDiplomacy(orders);
    if (error != null) {
      ProLogger.warn("Diplomacy refused: " + error);
      return false;
    }
    return true;
  }

  /** What the AI's diplomacy will be. */
  public static Diplomacy.Orders choose(final GameData data, final GamePlayer player) {
    if (!Diplomacy.inUse(data)) {
      return Diplomacy.Orders.none();
    }
    final Map<GamePlayer, Integer> now = Diplomacy.relationships(data, player);
    final int capacity = Diplomacy.capacity(data, player);
    final List<GamePlayer> recalls =
        now.keySet().stream()
            .sorted(
                Comparator.<GamePlayer>comparingInt(now::get)
                    .thenComparingInt(n -> value(data, n))
                    .thenComparing(GamePlayer::getName))
            .limit(Diplomacy.mustRecall(data, player))
            .toList();
    final Set<GamePlayer> kept = new HashSet<>(now.keySet());
    recalls.forEach(kept::remove);

    final List<GamePlayer> targets = new ArrayList<>();
    int rolls = Diplomacy.rolls(data, player);
    int relationships = kept.size();
    final List<GamePlayer> candidates =
        Diplomacy.targets(data, player).stream()
            .sorted(
                Comparator.<GamePlayer>comparingInt(n -> kept.contains(n) ? 0 : 1)
                    .thenComparing(
                        Comparator.comparingInt((GamePlayer n) -> value(data, n)).reversed())
                    .thenComparing(GamePlayer::getName))
            .toList();
    for (final GamePlayer n : candidates) {
      if (rolls == 0) {
        break;
      }
      if (!kept.contains(n)) {
        if (relationships >= capacity) {
          continue;
        }
        relationships++;
      }
      targets.add(n);
      rolls--;
    }

    final Diplomacy.AntiTarget anti =
        Diplomacy.antiTargets(data, player).stream()
            .filter(a -> data.getRelationshipTracker().isAtWar(player, a.major()))
            .max(
                Comparator.comparingInt(Diplomacy.AntiTarget::stage)
                    .thenComparingInt(a -> value(data, a.neutral())))
            .orElse(null);
    return new Diplomacy.Orders(
        recalls, targets, anti == null ? null : anti.major(), anti == null ? null : anti.neutral());
  }

  /** The production of {@code neutral}'s Home Country. */
  private static int value(final GameState data, final GamePlayer neutral) {
    final PlayerAttachment pa = PlayerAttachment.get(neutral);
    if (pa == null) {
      return 0;
    }
    return pa.getHomeCountry().stream().mapToInt(TerritoryAttachment::getProduction).sum();
  }
}
