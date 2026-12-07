package games.strategy.triplea.ui;

import games.strategy.engine.data.GamePlayer;
import games.strategy.triplea.delegate.Diplomacy;
import java.awt.Component;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/**
 * Diplomacy (e.g. Global War 1936 rule 8.8): after Lend-lease, the player may recall diplomats,
 * picks the neutral nations to roll for, and may make an anti-diplomacy roll.
 */
public final class DiplomacyDialog {

  /** What the player may do this turn. */
  public record State(
      Map<GamePlayer, Integer> relationships,
      int capacity,
      int rolls,
      int hit,
      Map<GamePlayer, Integer> targets,
      List<Diplomacy.AntiTarget> anti) {}

  private DiplomacyDialog() {}

  /** Asks for the player's diplomacy; empty when it makes none. Call on the event thread. */
  public static Optional<Diplomacy.Orders> choose(final Component parent, final State state) {
    final JPanel panel = new JPanel();
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    panel.add(
        new JLabel(
            "<html>Diplomacy: "
                + state.rolls()
                + " roll(s), one for each undamaged Major Factory, each for a different nation;"
                + " a roll of "
                + state.hit()
                + " or less moves the nation one stage up.<br>At most "
                + state.capacity()
                + " diplomatic relationship(s), one for each Major Factory.</html>"));
    final JPanel list = new JPanel();
    list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
    list.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
    final Map<GamePlayer, JCheckBox> recalls = new LinkedHashMap<>();
    if (!state.relationships().isEmpty()) {
      list.add(new JLabel("Recall diplomats:"));
      state
          .relationships()
          .forEach(
              (n, stage) -> {
                final JCheckBox box = new JCheckBox(n.getName() + " (stage " + stage + ")");
                recalls.put(n, box);
                list.add(box);
              });
    }
    final Map<GamePlayer, JCheckBox> rolls = new LinkedHashMap<>();
    if (!state.targets().isEmpty() && state.rolls() > 0) {
      list.add(new JLabel("Roll for:"));
      state
          .targets()
          .forEach(
              (n, stage) -> {
                final JCheckBox box = new JCheckBox(n.getName() + " (stage " + stage + ")");
                rolls.put(n, box);
                list.add(box);
              });
    }
    final JComboBox<String> anti = new JComboBox<>();
    anti.addItem("None");
    for (final Diplomacy.AntiTarget a : state.anti()) {
      anti.addItem(
          a.major().getName()
              + "'s diplomacy with "
              + a.neutral().getName()
              + " (stage "
              + a.stage()
              + ")");
    }
    if (!state.anti().isEmpty()) {
      list.add(new JLabel("Anti-diplomacy roll against:"));
      list.add(anti);
    }
    final JLabel status = new JLabel();
    final Runnable update =
        () -> {
          final long chosen = rolls.values().stream().filter(JCheckBox::isSelected).count();
          final long kept =
              state.relationships().keySet().stream()
                  .filter(n -> !recalls.get(n).isSelected())
                  .count();
          final long fresh =
              rolls.entrySet().stream()
                  .filter(e -> e.getValue().isSelected())
                  .filter(
                      e ->
                          !state.relationships().containsKey(e.getKey())
                              || recalls.get(e.getKey()).isSelected())
                  .count();
          status.setText(
              "<html>Rolls "
                  + chosen
                  + " of "
                  + state.rolls()
                  + (chosen > state.rolls() ? " <b>(too many)</b>" : "")
                  + "; relationships "
                  + kept
                  + (fresh > 0 ? " (+" + fresh + " if successful)" : "")
                  + " of "
                  + state.capacity()
                  + (kept + fresh > state.capacity() ? " <b>(too many: recall)</b>" : "")
                  + "</html>");
        };
    recalls.values().forEach(b -> b.addActionListener(e -> update.run()));
    rolls.values().forEach(b -> b.addActionListener(e -> update.run()));
    update.run();
    final JScrollPane scroll = new JScrollPane(list);
    scroll.setBorder(null);
    panel.add(scroll);
    panel.add(status);
    final int answer =
        JOptionPane.showOptionDialog(
            parent,
            panel,
            "Diplomacy",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE,
            null,
            new String[] {"Make diplomacy", "None"},
            "Make diplomacy");
    if (answer != 0) {
      return Optional.empty();
    }
    final List<GamePlayer> recalled = new ArrayList<>();
    recalls.forEach(
        (n, b) -> {
          if (b.isSelected()) {
            recalled.add(n);
          }
        });
    final List<GamePlayer> targets = new ArrayList<>();
    rolls.forEach(
        (n, b) -> {
          if (b.isSelected()) {
            targets.add(n);
          }
        });
    final int i = anti.getSelectedIndex();
    final Diplomacy.AntiTarget against = i > 0 ? state.anti().get(i - 1) : null;
    return Optional.of(
        new Diplomacy.Orders(
            recalled,
            targets,
            against == null ? null : against.major(),
            against == null ? null : against.neutral()));
  }
}
