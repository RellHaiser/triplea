package games.strategy.triplea.ui;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.delegate.EscortsAndRaiders;
import games.strategy.triplea.delegate.EscortsAndRaiders.Role;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * Designating escorts and raiders (e.g. Global War 1936 rules 9.4.4 and 9.4.5) in combat movement:
 * the player sets how many of the like warships in each sea zone are escorts and raiders.
 */
public final class EscortsAndRaidersDialog {

  /**
   * Like warships in {@code sea}, which may have from {@code minRaiders} to {@code maxRaiders}
   * raiders (those that cannot be taken off first) and up to {@code maxEscorts} escorts.
   */
  public record Option(
      Territory sea,
      String ships,
      List<Unit> units,
      int maxEscorts,
      int minRaiders,
      int maxRaiders) {

    int count(final Role role) {
      return (int) units.stream().filter(u -> EscortsAndRaiders.role(u) == role).count();
    }
  }

  private static final int MAX_HEIGHT = 500;

  private EscortsAndRaidersDialog() {}

  /** Asks for the designations, returning the ships that change; call on the event thread. */
  public static Optional<Map<Role, List<Unit>>> choose(
      final Component parent, final List<Option> options) {
    final JPanel list = new JPanel();
    list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
    final Map<Option, JSpinner> escorts = new LinkedHashMap<>();
    final Map<Option, JSpinner> raiders = new LinkedHashMap<>();
    Territory sea = null;
    for (final Option option : options) {
      if (!option.sea().equals(sea)) {
        sea = option.sea();
        final JPanel heading = row();
        heading.add(new JLabel("<html><b>" + sea.getName() + "</b></html>"));
        list.add(heading);
      }
      final JPanel row = row();
      row.add(new JLabel(option.units().size() + " " + option.ships() + ":"));
      escorts.put(option, spinner(row, "escorts", option.count(Role.ESCORT), 0, option.maxEscorts));
      if (option.maxRaiders() > 0) {
        raiders.put(
            option,
            spinner(
                row, "raiders", option.count(Role.RAIDER), option.minRaiders, option.maxRaiders));
      }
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
    while (true) {
      final int answer =
          JOptionPane.showConfirmDialog(
              parent,
              new Object[] {
                "Escorts do not attack, and are escorts until they move or go in port.",
                "Raiders attack ships alone, and cannot go in port. They are taken off only before"
                    + " your first move.",
                scroll
              },
              "Escorts and raiders",
              JOptionPane.OK_CANCEL_OPTION,
              JOptionPane.PLAIN_MESSAGE);
      if (answer != JOptionPane.OK_OPTION) {
        return Optional.empty();
      }
      final Optional<String> tooMany =
          options.stream()
              .filter(o -> value(escorts.get(o)) + value(raiders.get(o)) > o.units().size())
              .map(o -> "There are only " + o.units().size() + " " + o.ships() + " in " + o.sea())
              .findFirst();
      if (tooMany.isEmpty()) {
        return Optional.of(
            changes(
                options,
                options.stream().map(o -> value(escorts.get(o))).toList(),
                options.stream().map(o -> value(raiders.get(o))).toList()));
      }
      JOptionPane.showMessageDialog(
          parent, tooMany.get(), "Escorts and raiders", JOptionPane.ERROR_MESSAGE);
    }
  }

  private static int value(final @Nullable JSpinner spinner) {
    return spinner == null ? 0 : (Integer) spinner.getValue();
  }

  private static JSpinner spinner(
      final JPanel row, final String label, final int value, final int min, final int max) {
    final JSpinner spinner =
        new JSpinner(new SpinnerNumberModel(value, min, Math.max(value, max), 1));
    row.add(spinner);
    row.add(new JLabel(label));
    return spinner;
  }

  private static JPanel row() {
    final JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    return row;
  }

  /**
   * The ships whose designation changes, by their new one, for the numbers of escorts and raiders
   * wanted of each option. Ships keep the designation they have where they can.
   */
  static Map<Role, List<Unit>> changes(
      final List<Option> options, final List<Integer> escorts, final List<Integer> raiders) {
    final Map<Role, List<Unit>> out = new EnumMap<>(Role.class);
    for (int i = 0; i < options.size(); i++) {
      final List<Unit> left = new ArrayList<>(options.get(i).units());
      // raiders that cannot be taken off stay first
      left.sort(Comparator.comparingInt(Unit::getRaider).reversed());
      final List<Unit> newRaiders = take(left, Role.RAIDER, raiders.get(i));
      final List<Unit> newEscorts = take(left, Role.ESCORT, escorts.get(i));
      add(out, Role.RAIDER, newRaiders);
      add(out, Role.ESCORT, newEscorts);
      add(out, Role.NONE, left);
    }
    return out;
  }

  /** Takes {@code count} ships: those of the role first, then those without one. */
  private static List<Unit> take(final List<Unit> ships, final Role role, final int count) {
    final List<Unit> taken = new ArrayList<>();
    for (final Role from : List.of(role, Role.NONE, Role.ESCORT, Role.RAIDER)) {
      ships.stream()
          .filter(u -> EscortsAndRaiders.role(u) == from && !taken.contains(u))
          .limit(count - taken.size())
          .toList()
          .forEach(taken::add);
    }
    ships.removeAll(taken);
    return taken;
  }

  private static void add(
      final Map<Role, List<Unit>> out, final Role role, final List<Unit> ships) {
    final List<Unit> changed =
        ships.stream().filter(u -> EscortsAndRaiders.role(u) != role).toList();
    if (!changed.isEmpty()) {
      out.computeIfAbsent(role, k -> new ArrayList<>()).addAll(changed);
    }
  }
}
