package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Players eliminated: with no land zones and no units (e.g. Global War 1936 rule 4.9, "KMT cannot
 * attack Chinese warlords until CCP is eliminated"). Once is enough: the game records it in
 * PlayerAttachment eliminated for the players a RulesAttachment eliminated condition names, at the
 * end of every Combat Phase.
 */
public final class Eliminations {
  private Eliminations() {}

  /** Whether {@code player} has no land zones and no units now. */
  public static boolean isEliminated(final GameState data, final GamePlayer player) {
    return data.getMap().getTerritories().stream()
        .noneMatch(t -> t.isOwnedBy(player) || t.anyUnitsMatch(Matches.unitIsOwnedBy(player)));
  }

  /** Whether {@code player} has no land zones and no units, now or at some time before. */
  public static boolean hasBeenEliminated(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return (pa != null && pa.isEliminated()) || isEliminated(data, player);
  }

  private static Set<GamePlayer> watched(final GameState data) {
    final Set<GamePlayer> out = new LinkedHashSet<>();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      p.getAttachments().values().stream()
          .filter(RulesAttachment.class::isInstance)
          .map(a -> ((RulesAttachment) a).getEliminated())
          .forEach(out::addAll);
    }
    return out;
  }

  /** Records the players a condition names that are eliminated now. */
  public static void record(final IDelegateBridge bridge) {
    final GameState data = bridge.getData();
    final CompositeChange change = new CompositeChange();
    for (final GamePlayer p : watched(data)) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa != null && !pa.isEliminated() && isEliminated(data, p)) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, true, "eliminated"));
        bridge.getHistoryWriter().startEvent(p.getName() + " has been eliminated");
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }
}
