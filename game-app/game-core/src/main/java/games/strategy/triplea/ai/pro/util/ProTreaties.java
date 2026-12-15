package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.player.PlayerBridge;
import games.strategy.triplea.ai.AiRandom;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment.RelationshipChange;
import games.strategy.triplea.delegate.Declarations;
import games.strategy.triplea.delegate.Treaties;
import games.strategy.triplea.delegate.remote.IDiplomacyDelegate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The AI and treaties ({@link Treaties}): it signs every treaty open to it, and accepts every one
 * proposed, while the other player is at peace with its Alliance; it ends one, paying what it
 * costs, once the other player is at war with a member of its Alliance, and one that costs nothing
 * to end now and then, so that the war it holds off may come.
 */
public final class ProTreaties {
  /** The chance a Player Turn of ending a treaty that costs nothing to end. */
  private static final double CHANCE_TO_END = .1;

  private ProTreaties() {}

  private static boolean otherAtWarWithFriends(
      final GameData data, final GamePlayer player, final GamePlayer other) {
    return data.getAllianceTracker().getAllies(player).stream()
        .anyMatch(p -> !p.equals(player) && !p.equals(other) && p.isAtWar(other));
  }

  private static List<GamePlayer> others(
      final PoliticalActionAttachment action, final GamePlayer player) {
    final List<GamePlayer> out = new ArrayList<>();
    for (final RelationshipChange c : action.getRelationshipChanges()) {
      if (c.player1.equals(player)) {
        out.add(c.player2);
      } else if (c.player2.equals(player)) {
        out.add(c.player1);
      }
    }
    return out;
  }

  /** In the AI's politics step: asks for the treaties it signs or ends, made at its end. */
  public static void act(
      final GameData data, final GamePlayer player, final PlayerBridge playerBridge) {
    if (!Declarations.inUse(data)
        || !(playerBridge.getRemotePersistentDelegate(Declarations.DELEGATE_NAME)
            instanceof IDiplomacyDelegate diplomacy)) {
      return;
    }
    final List<PoliticalActionAttachment> chosen = new ArrayList<>();
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      for (final PoliticalActionAttachment a : Treaties.available(data, player)) {
        final boolean against =
            others(a, player).stream().anyMatch(o -> otherAtWarWithFriends(data, player, o));
        final boolean signs = Treaties.signs(a).isPresent();
        // with a war plan: ends one when a war it plans on the other is due
        final boolean ends =
            ProWarPlans.hasPlan(player)
                ? others(a, player).stream()
                    .anyMatch(o -> ProWarPlans.wantsWarWith(data, player, o))
                : a.getCostResources().isEmpty() && AiRandom.get().nextDouble() < CHANCE_TO_END;
        if (signs ? !against : against || ends) {
          chosen.add(a);
        }
      }
    }
    for (final PoliticalActionAttachment a : chosen) {
      final String error = diplomacy.requestWar(player, a.getName());
      ProLogger.info(
          player.getName() + " asks: " + a.getName() + (error == null ? "" : " (" + error + ")"));
    }
  }

  /**
   * The AI's answer to {@code question} when it is about signing a treaty {@code proposer} offers;
   * empty when it is not.
   */
  public static Optional<Boolean> accepts(
      final GameData data,
      final GamePlayer player,
      final GamePlayer proposer,
      final String question) {
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      for (final RelationshipType type : data.getRelationshipTypeList().getAllRelationshipTypes()) {
        if (Treaties.isTreaty(type) && question.contains(type.getName())) {
          final GamePlayer other = proposer.equals(player) ? null : proposer;
          return Optional.of(other == null || !otherAtWarWithFriends(data, player, other));
        }
      }
    }
    return Optional.empty();
  }
}
