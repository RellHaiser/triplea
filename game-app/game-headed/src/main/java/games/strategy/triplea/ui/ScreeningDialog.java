package games.strategy.triplea.ui;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.delegate.Screening;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * Dividing units into screening and continuing forces (e.g. Global War 1936 rule 9.4.2): the player
 * sets how many of the like units in each zone are held back.
 */
public final class ScreeningDialog {

  /** Like units in {@code zone}, whose {@code enemies} stop them, that can be held back. */
  public record Option(Territory zone, String enemies, String name, List<Unit> units) {

    int continuing() {
      return (int) units.stream().filter(Screening::isDesignated).count();
    }
  }

  /** The units to hold back as continuing forces, and those that will fight after all. */
  public record Changes(List<Unit> continuing, List<Unit> screening) {}

  private static final int MAX_HEIGHT = 500;

  private ScreeningDialog() {}

  /** Asks for the continuing forces, returning the units that change; call on the event thread. */
  public static Optional<Changes> choose(final Component parent, final List<Option> options) {
    final JPanel list = new JPanel();
    list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
    final List<JSpinner> spinners = new ArrayList<>();
    Territory zone = null;
    for (final Option option : options) {
      if (!option.zone().equals(zone)) {
        zone = option.zone();
        row(list)
            .add(
                new JLabel("<html><b>" + zone.getName() + "</b>: " + option.enemies() + "</html>"));
      }
      final JPanel row = row(list);
      final JSpinner spinner =
          new JSpinner(new SpinnerNumberModel(option.continuing(), 0, option.units().size(), 1));
      spinners.add(spinner);
      row.add(spinner);
      row.add(new JLabel("of " + option.units().size() + " " + option.name() + " held back"));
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
        JOptionPane.showConfirmDialog(
            parent,
            new Object[] {
              "Units held back are the continuing force. Your other units in the zone are the"
                  + " screening force, and fight first.",
              "If they eliminate all enemies that stop it, the continuing force moves on, and may"
                  + " land troops.",
              "Otherwise it retreats. An aircraft-only force needs all enemy Fighters eliminated.",
              scroll
            },
            "Screening",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE);
    return answer == JOptionPane.OK_OPTION
        ? Optional.of(changes(options, spinners.stream().map(s -> (Integer) s.getValue()).toList()))
        : Optional.empty();
  }

  private static JPanel row(final JPanel list) {
    final JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    list.add(row);
    return row;
  }

  /** The units that change, for the number to hold back of each option. */
  static Changes changes(final List<Option> options, final List<Integer> wanted) {
    final Changes changes = new Changes(new ArrayList<>(), new ArrayList<>());
    for (int i = 0; i < options.size(); i++) {
      final List<Unit> units = new ArrayList<>(options.get(i).units());
      units.sort(Comparator.comparing(u -> !Screening.isDesignated(u)));
      for (int j = 0; j < units.size(); j++) {
        final boolean continuing = j < wanted.get(i);
        if (continuing != Screening.isDesignated(units.get(j))) {
          (continuing ? changes.continuing() : changes.screening()).add(units.get(j));
        }
      }
    }
    return changes;
  }
}
