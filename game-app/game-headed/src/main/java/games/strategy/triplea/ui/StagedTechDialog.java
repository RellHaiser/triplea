package games.strategy.triplea.ui;

import games.strategy.engine.data.TechnologyFrontier;
import games.strategy.triplea.delegate.StagedTechnology;
import java.awt.Component;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/**
 * Staged technology (e.g. Global War 1936 rule 8.2): the player picks the technologies to roll for
 * this turn, at most one roll each and no more than its rolls.
 */
public final class StagedTechDialog {
  private StagedTechDialog() {}

  /**
   * Asks which of {@code options} to roll for with {@code rolls} rolls. Empty when the player
   * chooses not to roll; must be called on the event thread.
   */
  public static Optional<List<TechnologyFrontier>> choose(
      final Component parent, final List<StagedTechnology.Option> options, final int rolls) {
    final JPanel panel = new JPanel();
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    panel.add(
        new JLabel(
            "<html>"
                + rolls
                + (rolls == 1 ? " technology roll" : " technology rolls")
                + " this turn, at most one for each technology.</html>"));
    final JPanel list = new JPanel(new GridLayout(0, 1));
    list.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
    final Map<JCheckBox, StagedTechnology.Option> boxes = new LinkedHashMap<>();
    for (final StagedTechnology.Option o : options) {
      final JCheckBox box = new JCheckBox(describe(o));
      box.setEnabled(o.available());
      boxes.put(box, o);
      list.add(box);
    }
    final Runnable limit =
        () -> {
          final long chosen = boxes.keySet().stream().filter(JCheckBox::isSelected).count();
          boxes.forEach(
              (box, o) -> box.setEnabled(o.available() && (box.isSelected() || chosen < rolls)));
        };
    boxes.keySet().forEach(box -> box.addItemListener(e -> limit.run()));
    limit.run();
    final JScrollPane scroll = new JScrollPane(list);
    scroll.setBorder(null);
    panel.add(scroll);
    final int answer =
        JOptionPane.showOptionDialog(
            parent,
            panel,
            "Research technology",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE,
            null,
            new String[] {"Roll", "Do not roll"},
            "Roll");
    if (answer != 0) {
      return Optional.empty();
    }
    final List<TechnologyFrontier> chosen = new ArrayList<>();
    boxes.forEach(
        (box, o) -> {
          if (box.isSelected()) {
            chosen.add(o.technology());
          }
        });
    return Optional.of(chosen);
  }

  /** E.g. "Radar: Stage II next, needs 7+". */
  public static String describe(final StagedTechnology.Option o) {
    if (o.isComplete()) {
      return o.getName() + ": complete";
    }
    final String next = o.next().getName();
    return o.getName()
        + ": "
        + next
        + " next, needs "
        + o.roll()
        + "+"
        + (o.available() ? "" : " (not yet)");
  }
}
