package games.strategy.triplea.ui.menubar;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.delegate.Declarations;
import games.strategy.triplea.delegate.Treaties;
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
 * Game menu "Diplomacy...": a local human player asks for a declaration of war, or to sign or end a
 * treaty, at any time, also in other players' turns (Declarations, Treaties). It is made at the
 * next safe point.
 */
@Slf4j
final class DeclareWarDialog {
  private DeclareWarDialog() {}

  private record Choice(Player player, String action, String label) {}

  static void show(final TripleAFrame frame) {
    final GameData data = frame.getGame().getData();
    final List<Choice> choices = new ArrayList<>();
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      for (final Player p : frame.getLocalPlayers().getLocalPlayers()) {
        if (p.isAi() || !(p instanceof AbstractBasePlayer)) {
          continue;
        }
        final GamePlayer gp = p.getGamePlayer();
        for (final PoliticalActionAttachment a : Declarations.available(data, gp)) {
          choices.add(new Choice(p, a.getName(), Declarations.label(a, gp)));
        }
        for (final PoliticalActionAttachment a : Treaties.available(data, gp)) {
          choices.add(new Choice(p, a.getName(), Treaties.label(a, gp)));
        }
      }
    }
    if (choices.isEmpty()) {
      JOptionPane.showMessageDialog(
          frame,
"""
None of your nations may declare war on a Major Power, or sign or end a treaty, now.
War on a Minor Power comes from a land unit's combat move into it.""",
          "Diplomacy",
          JOptionPane.INFORMATION_MESSAGE);
      return;
    }
    final Object[] labels = choices.stream().map(Choice::label).toArray();
    final Object chosen =
        JOptionPane.showInputDialog(
            frame,
"""
It is made at the next safe point:
after the current move, before the next battle, or between steps.
A treaty is signed only if the other nation accepts.""",
            "Diplomacy",
            JOptionPane.WARNING_MESSAGE,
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
                    ? "This game has no declarations at any time"
                    : diplomacy.requestWar(choice.player().getGamePlayer(), choice.action());
            if (error != null) {
              SwingUtilities.invokeLater(
                  () ->
                      JOptionPane.showMessageDialog(
                          frame, error, "Diplomacy", JOptionPane.ERROR_MESSAGE));
            }
          } catch (final RuntimeException e) {
            log.error("Could not ask for the declaration of war or treaty", e);
          }
        });
  }
}
