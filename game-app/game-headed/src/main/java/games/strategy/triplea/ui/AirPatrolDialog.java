package games.strategy.triplea.ui;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.delegate.AirPatrol;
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
 * Putting aircraft on Maritime Air Patrol (e.g. Global War 1936 rule 9.3.1), and taking them off:
 * the player sets how many of the like aircraft over each sea zone are on patrol.
 */
public final class AirPatrolDialog {

  /**
   * Like aircraft over {@code sea} that are on patrol or can be, of which at least {@code min} stay
   * on patrol, and at most {@code max} can be.
   */
  public record Option(Territory sea, String aircraft, List<Unit> units, int min, int max) {

    int onPatrol() {
      return (int) units.stream().filter(AirPatrol::isOnPatrol).count();
    }
  }

  /** The aircraft to put on patrol, and those to take off. */
  public record Changes(List<Unit> on, List<Unit> off) {}

  private static final int MAX_HEIGHT = 500;

  private AirPatrolDialog() {}

  /** Asks for the patrols, returning the aircraft that change; call on the event thread. */
  public static Optional<Changes> choose(
      final Component parent, final List<Option> options, final boolean nonCombat) {
    final JPanel list = new JPanel();
    list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
    final List<JSpinner> spinners = new ArrayList<>();
    Territory sea = null;
    for (final Option option : options) {
      if (!option.sea().equals(sea)) {
        sea = option.sea();
        row(list).add(new JLabel("<html><b>" + sea.getName() + "</b></html>"));
      }
      final JPanel row = row(list);
      final JSpinner spinner =
          new JSpinner(new SpinnerNumberModel(option.onPatrol(), option.min(), option.max(), 1));
      spinners.add(spinner);
      row.add(spinner);
      row.add(new JLabel("of " + option.units().size() + " " + option.aircraft() + " on patrol"));
    }
    final JScrollPane scroll = new JScrollPane(list);
    scroll.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
    final Dimension size = scroll.getPreferredSize();
    if (size.height > MAX_HEIGHT) {
      scroll.setPreferredSize(
          new Dimension(
              size.width + scroll.getVerticalScrollBar().getPreferredSize().width, MAX_HEIGHT));
    }
    final Object[] message =
        nonCombat
            ? new Object[] {
              "Aircraft taken off patrol land on the carriers in their sea zone.",
              "To land elsewhere, move them there. A patrol ended now starts again only next turn.",
              scroll
            }
            : new Object[] {
              "Aircraft on patrol stay over the sea zone until you move them in non-combat"
                  + " movement.",
              "They are lost if they are ever farther than their patrol range from a landing spot.",
              scroll
            };
    final int answer =
        JOptionPane.showConfirmDialog(
            parent,
            message,
            "Maritime Air Patrol",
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

  /**
   * The aircraft that change, for the number wanted on patrol of each option. Those on patrol stay
   * first, and of them the ones that cannot be taken off.
   */
  static Changes changes(final List<Option> options, final List<Integer> wanted) {
    final Changes changes = new Changes(new ArrayList<>(), new ArrayList<>());
    for (int i = 0; i < options.size(); i++) {
      final List<Unit> units = new ArrayList<>(options.get(i).units());
      units.sort(
          Comparator.comparingInt(u -> !AirPatrol.isOnPatrol(u) ? 2 : AirPatrol.isNew(u) ? 1 : 0));
      for (int j = 0; j < units.size(); j++) {
        final Unit unit = units.get(j);
        final boolean onPatrol = j < wanted.get(i);
        if (onPatrol != AirPatrol.isOnPatrol(unit)) {
          (onPatrol ? changes.on() : changes.off()).add(unit);
        }
      }
    }
    return changes;
  }
}
