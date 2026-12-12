package games.strategy.triplea.delegate.remote;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.delegate.IPersistentDelegate;
import games.strategy.engine.message.IRemote;
import games.strategy.engine.message.RemoteActionCode;
import javax.annotation.Nullable;

/** Remote interface for DiplomacyDelegate: declarations of war asked for at any time. */
public interface IDiplomacyDelegate extends IRemote, IPersistentDelegate {
  /**
   * Asks for {@code player}'s political action {@code action} (a declaration of war), to be made at
   * the next safe point; why it may not be, or null.
   */
  @RemoteActionCode(0)
  @Nullable
  String requestWar(GamePlayer player, String action);

  /**
   * Asks that {@code player} permit {@code nation} to use {@code passage}, or withdraw that ({@link
   * games.strategy.triplea.delegate.Passages}), at the next safe point; why it may not, or null.
   */
  @RemoteActionCode(1)
  @Nullable
  String requestPassage(GamePlayer player, String passage, String nation, boolean permit);
}
