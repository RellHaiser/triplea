package games.strategy.triplea.ui;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.delegate.ConvoyRaids;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * Declaring convoy raids (e.g. Global War 1936 rule 10.9) in combat movement: for each sea zone the
 * player sets how many of its ships raid, which convoy lines, and the order the losses are taken
 * from them.
 */
public final class ConvoyRaidsDialog {

  /** A convoy line that can be raided, and how it is described to the player. */
  public record Line(String name, String description) {}

  /** The ships in {@code sea} that can raid, by type, and the lines there. */
  public record Option(Territory sea, Map<String, List<Unit>> ships, List<Line> lines) {

    /** The place of line {@code index} in the order the ships raid now, or 0. */
    int order(final int index) {
      final List<String> raided =
          ships.values().stream()
              .flatMap(List::stream)
              .filter(ConvoyRaids::isRaiding)
              .map(Unit::getConvoyRaid)
              .findFirst()
              .orElse(null);
      return raided == null ? index + 1 : raided.indexOf(lines.get(index).name()) + 1;
    }
  }

  /** {@code ships} raid {@code lines} (none: they raid nothing). */
  public record Raid(List<Unit> ships, List<String> lines) {}

  private static final int MAX_HEIGHT = 500;

  private ConvoyRaidsDialog() {}

  /** Asks for the raids, returning those that change; call on the event thread. */
  public static Optional<List<Raid>> choose(final Component parent, final List<Option> options) {
    final JPanel list = new JPanel();
    list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
    final Map<Option, List<JSpinner>> counts = new LinkedHashMap<>();
    final Map<Option, List<JSpinner>> orders = new LinkedHashMap<>();
    for (final Option option : options) {
      row(list).add(new JLabel("<html><b>" + option.sea().getName() + "</b></html>"));
      final List<JSpinner> ships = new ArrayList<>();
      option
          .ships()
          .forEach(
              (type, units) -> {
                final int raiding = (int) units.stream().filter(ConvoyRaids::isRaiding).count();
                final JPanel row = row(list);
                ships.add(spinner(row, raiding, units.size()));
                row.add(new JLabel("of " + units.size() + " " + type + " raid"));
              });
      counts.put(option, ships);
      final List<JSpinner> lines = new ArrayList<>();
      for (int i = 0; i < option.lines().size(); i++) {
        final JPanel row = row(list);
        row.add(new JLabel("     "));
        lines.add(spinner(row, option.order(i), option.lines().size()));
        row.add(new JLabel(option.lines().get(i).description()));
      }
      orders.put(option, lines);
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
              "Ships and aircraft that raid convoys take no part in battles. The raids are made after"
                  + " them.",
              "Number the convoy lines in the order to take losses from (0: not raided).",
              scroll
            },
            "Convoy raids",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE);
    if (answer != JOptionPane.OK_OPTION) {
      return Optional.empty();
    }
    final List<Raid> raids = new ArrayList<>();
    options.forEach(o -> raids.addAll(raids(o, values(counts.get(o)), values(orders.get(o)))));
    return Optional.of(raids);
  }

  private static List<Integer> values(final List<JSpinner> spinners) {
    return spinners.stream().map(s -> (Integer) s.getValue()).toList();
  }

  private static JSpinner spinner(final JPanel row, final int value, final int max) {
    final JSpinner spinner = new JSpinner(new SpinnerNumberModel(value, 0, max, 1));
    row.add(spinner);
    return spinner;
  }

  private static JPanel row(final JPanel list) {
    final JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    list.add(row);
    return row;
  }

  /**
   * The changes in a sea zone, with {@code counts} of its ships by type raiding its lines in the
   * order given (0: not raided). Ships that raid already are taken first.
   */
  static List<Raid> raids(
      final Option option, final List<Integer> counts, final List<Integer> order) {
    final List<String> lines =
        IntStream.range(0, order.size())
            .boxed()
            .filter(i -> order.get(i) > 0)
            .sorted(Comparator.comparing(order::get))
            .map(i -> option.lines().get(i).name())
            .toList();
    final List<Unit> raiding = new ArrayList<>();
    final List<Unit> others = new ArrayList<>();
    int type = 0;
    for (final List<Unit> units : option.ships().values()) {
      final List<Unit> sorted = new ArrayList<>(units);
      sorted.sort(Comparator.comparing((Unit u) -> !ConvoyRaids.isRaiding(u)));
      final int count = lines.isEmpty() ? 0 : counts.get(type);
      raiding.addAll(sorted.subList(0, count));
      others.addAll(sorted.subList(count, sorted.size()));
      type++;
    }
    raiding.removeIf(u -> u.getConvoyRaid().equals(lines));
    others.removeIf(u -> !ConvoyRaids.isRaiding(u));
    final List<Raid> raids = new ArrayList<>();
    if (!others.isEmpty()) {
      raids.add(new Raid(others, List.of()));
    }
    if (!raiding.isEmpty()) {
      raids.add(new Raid(raiding, lines));
    }
    return raids;
  }
}
