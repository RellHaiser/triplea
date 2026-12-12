package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.message.IRemote;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.delegate.remote.IDiplomacyDelegate;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Takes declarations of war, and treaties to sign or end ({@link Treaties}), that players ask for
 * at any time, also in other players' turns; the delegate whose step it is makes them at its next
 * safe point ({@link Declarations}). Not part of the sequence of play.
 */
public class DiplomacyDelegate extends BasePersistentDelegate implements IDiplomacyDelegate {
  /** A declaration asked for: the player and its political action's name. */
  public record Request(String player, String action) implements Serializable {}

  private final List<Request> requests = new ArrayList<>();

  @Override
  public synchronized @Nullable String requestWar(final GamePlayer player, final String action) {
    // asked outside any step of this delegate, so it has no bridge: the player's game data
    final GameData data = player.getData();
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      final GamePlayer by = data.getPlayerList().getPlayerId(player.getName());
      if (by == null
          || !(by.getAttachment(action) instanceof PoliticalActionAttachment paa)
          || !(Declarations.available(data, by).contains(paa)
              || Treaties.available(data, by).contains(paa))) {
        return player.getName() + " may not do this now";
      }
    }
    final Request request = new Request(player.getName(), action);
    if (!requests.contains(request)) {
      requests.add(request);
    }
    return null;
  }

  @Override
  public synchronized @Nullable String requestPassage(
      final GamePlayer player, final String passage, final String nation, final boolean permit) {
    final GameData data = player.getData();
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      final GamePlayer by = data.getPlayerList().getPlayerId(player.getName());
      final GamePlayer to = data.getPlayerList().getPlayerId(nation);
      if (by == null
          || to == null
          || Passages.controlled(data, by).stream().noneMatch(p -> p.name().equals(passage))) {
        return player.getName() + " does not control the " + passage;
      }
    }
    final Request request =
        new Request(
            player.getName(),
            PASSAGE + (permit ? "permit:" : "withdraw:") + passage + ":" + nation);
    if (!requests.contains(request)) {
      requests.add(request);
    }
    return null;
  }

  /** The prefix of a request about a passage: "passage:permit|withdraw:Passage:Nation". */
  static final String PASSAGE = "passage:";

  /** The requests since the last call. */
  synchronized List<Request> takeRequests() {
    final List<Request> out = new ArrayList<>(requests);
    requests.clear();
    return out;
  }

  @Override
  public synchronized Serializable saveState() {
    return new ArrayList<>(requests);
  }

  @Override
  @SuppressWarnings("unchecked")
  public synchronized void loadState(final Serializable state) {
    requests.clear();
    if (state instanceof List<?> list) {
      requests.addAll((List<Request>) list);
    }
  }

  @Override
  public Class<? extends IRemote> getRemoteType() {
    return IDiplomacyDelegate.class;
  }

  @Override
  public boolean delegateCurrentlyRequiresUserInput() {
    return false;
  }
}
