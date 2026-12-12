package games.strategy.triplea.ui.menubar;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.player.Player;
import games.strategy.triplea.delegate.Declarations;
import games.strategy.triplea.delegate.Passages;
import games.strategy.triplea.delegate.remote.IDiplomacyDelegate;
import games.strategy.triplea.player.AbstractBasePlayer;
import games.strategy.triplea.ui.TripleAFrame;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import org.triplea.java.ThreadRunner;

/**
 * Game menu "Passage...": a local human player that controls a passage (Passages; e.g. the
 * Baltic-White Sea Canal, the Northern Sea Route) permits another nation to use it, or withdraws
 * that, at any time. It is done at the next safe point.
 */
@Slf4j
final class PassageDialog {
  private PassageDialog() {}

  private record Choice(
      Player player, String passage, String nation, boolean permit, String label) {}

  static void show(final TripleAFrame frame) {
    final GameData data = frame.getGame().getData();
    final List<Choice> choices = new ArrayList<>();
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      for (final Player p : frame.getLocalPlayers().getLocalPlayers()) {
        if (p.isAi() || !(p instanceof AbstractBasePlayer)) {
          continue;
        }
        final GamePlayer gp = p.getGamePlayer();
        for (final Passages.Passage passage : Passages.controlled(data, gp)) {
          for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
            if (nation.equals(gp) || nation.isNull() || gp.isAtWar(nation)) {
              continue;
            }
            final boolean permitted = Passages.grants(gp, passage, nation);
            choices.add(
                new Choice(
                    p,
                    passage.name(),
                    nation.getName(),
                    !permitted,
                    gp.getName().replace('_', ' ')
                        + (permitted ? ": withdraw the permission of " : ": permit ")
                        + nation.getName().replace('_', ' ')
                        + " to use the "
                        + passage.name()));
          }
        }
      }
    }
    if (choices.isEmpty()) {
      JOptionPane.showMessageDialog(
          frame,
          "None of your nations controls a passage now.",
          "Passage",
          JOptionPane.INFORMATION_MESSAGE);
      return;
    }
    final Object[] labels = choices.stream().map(Choice::label).toArray();
    final Object chosen =
        JOptionPane.showInputDialog(
            frame,
            "It is done at the next safe point. A nation at war with you never passes.",
            "Passage",
            JOptionPane.QUESTION_MESSAGE,
            null,
            labels,
            labels[0]);
    final Choice choice =
        choices.stream().filter(c -> c.label().equals(chosen)).findFirst().orElse(null);
    if (choice == null) {
      return;
    }
    ThreadRunner.runInNewThread(
        () -> {
          try {
            final IDiplomacyDelegate diplomacy =
                (IDiplomacyDelegate)
                    ((AbstractBasePlayer) choice.player())
                        .getPlayerBridge()
                        .getRemotePersistentDelegate(Declarations.DELEGATE_NAME);
            final String error =
                diplomacy == null
                    ? "This game has no passages"
                    : diplomacy.requestPassage(
                        choice.player().getGamePlayer(),
                        choice.passage(),
                        choice.nation(),
                        choice.permit());
            if (error != null) {
              SwingUtilities.invokeLater(
                  () ->
                      JOptionPane.showMessageDialog(
                          frame, error, "Passage", JOptionPane.ERROR_MESSAGE));
            }
          } catch (final RuntimeException e) {
            log.error("Could not ask for the passage", e);
          }
        });
  }
}
