package games.strategy.triplea.ui;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * Ships going in port (e.g. Global War 1936 rule 11.5): after non-combat movement, the player picks
 * how many of the ships in each sea zone go in port, and where.
 */
public final class InPortDialog {

  /** Like ships in {@code sea} that may go in port in {@code land}. */
  public record Option(Territory sea, Territory land, String ships, List<Unit> units) {}

  /** Ships going from {@code sea} in port in {@code land}. */
  public record Entry(Territory sea, Territory land) {}

  private static final int MAX_HEIGHT = 500;

  private InPortDialog() {}

  /**
   * Asks which ships go in port, none when they all stay at sea; empty to go back to movement. Call
   * on the event thread.
   */
  public static Optional<Map<Entry, Set<Unit>>> choose(
      final Component parent, final List<Option> options) {
    final JPanel list = new JPanel();
    list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
    final Map<Option, JSpinner> spinners = new LinkedHashMap<>();
    Territory sea = null;
    for (final Option option : options) {
      if (!option.sea().equals(sea)) {
        sea = option.sea();
        final JPanel heading = row();
        heading.add(new JLabel("<html><b>" + sea.getName() + "</b></html>"));
        list.add(heading);
      }
      final int count = option.units().size();
      final JSpinner spinner = new JSpinner(new SpinnerNumberModel(0, 0, count, 1));
      spinners.put(option, spinner);
      final JPanel row = row();
      row.add(spinner);
      row.add(
          new JLabel(
              "of " + count + " " + option.ships() + " in port in " + option.land().getName()));
      list.add(row);
    }
    final JScrollPane scroll = new JScrollPane(list);
    scroll.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
    final Dimension size = scroll.getPreferredSize();
    if (size.height > MAX_HEIGHT) {
      scroll.setPreferredSize(
          new Dimension(
              size.width + scroll.getVerticalScrollBar().getPreferredSize().width, MAX_HEIGHT));
    }
    final int answer =
        JOptionPane.showOptionDialog(
            parent,
            new Object[] {"Ships that go in port now stay there until your next turn.", scroll},
            "Ships in port",
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE,
            null,
            new String[] {"Go in port", "All stay at sea", "Back to movement"},
            "Go in port");
    if (answer == 1) {
      return Optional.of(Map.of());
    }
    return answer == 0
        ? Optional.of(
            entries(
                options, options.stream().map(o -> (Integer) spinners.get(o).getValue()).toList()))
        : Optional.empty();
  }

  private static JPanel row() {
    final JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    return row;
  }

  /** The ships that go in port, with {@code counts} of each option; each ship goes once. */
  static Map<Entry, Set<Unit>> entries(final List<Option> options, final List<Integer> counts) {
    final Map<Entry, Set<Unit>> out = new LinkedHashMap<>();
    final List<Unit> gone = new ArrayList<>();
    for (int i = 0; i < options.size(); i++) {
      final Option option = options.get(i);
      final List<Unit> going =
          option.units().stream().filter(u -> !gone.contains(u)).limit(counts.get(i)).toList();
      if (!going.isEmpty()) {
        gone.addAll(going);
        out.computeIfAbsent(new Entry(option.sea(), option.land()), k -> new LinkedHashSet<>())
            .addAll(going);
      }
    }
    return out;
  }
}
