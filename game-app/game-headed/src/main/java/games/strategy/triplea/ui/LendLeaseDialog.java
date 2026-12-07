package games.strategy.triplea.ui;

import games.strategy.engine.data.GamePlayer;
import games.strategy.triplea.delegate.LendLease;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/**
 * Lend-lease (e.g. Global War 1936 rule 8.7): after purchasing, the player picks at most one
 * Lend-lease for each nation it may send to; it is delivered in the place step.
 */
public final class LendLeaseDialog {
  private static final String NOTHING = "Nothing";

  private LendLeaseDialog() {}

  /**
   * Asks which Lend-lease to declare, with {@code ipp} to spend. Empty when the player declares
   * none; must be called on the event thread.
   */
  public static Optional<List<LendLease.Order>> choose(
      final Component parent,
      final Map<GamePlayer, List<LendLease.Choice>> choices,
      final int ipp) {
    final JPanel panel = new JPanel();
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    final JLabel total = new JLabel();
    panel.add(
        new JLabel(
            "<html>Lend-lease: at most one for each nation, delivered along a Supply Path at the"
                + " end of your Place Units Phase.</html>"));
    final JPanel list = new JPanel(new GridBagLayout());
    list.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
    final Map<GamePlayer, JComboBox<String>> boxes = new LinkedHashMap<>();
    int row = 0;
    for (final Map.Entry<GamePlayer, List<LendLease.Choice>> e : choices.entrySet()) {
      final JComboBox<String> box = new JComboBox<>();
      box.addItem(NOTHING);
      for (final LendLease.Choice c : e.getValue()) {
        box.addItem(c.text() + (c.cost() > 0 ? " (" + c.cost() + " IPP)" : ""));
      }
      boxes.put(e.getKey(), box);
      final GridBagConstraints left = new GridBagConstraints();
      left.gridx = 0;
      left.gridy = row;
      left.anchor = GridBagConstraints.WEST;
      left.insets = new Insets(2, 0, 2, 8);
      list.add(new JLabel(e.getKey().getName()), left);
      final GridBagConstraints right = new GridBagConstraints();
      right.gridx = 1;
      right.gridy = row++;
      right.fill = GridBagConstraints.HORIZONTAL;
      list.add(box, right);
    }
    final Runnable update =
        () -> {
          final int cost = cost(choices, boxes);
          total.setText(
              "<html>Cost "
                  + cost
                  + " of "
                  + ipp
                  + " IPP"
                  + (cost > ipp ? " <b>(not enough IPP)</b>" : "")
                  + "</html>");
        };
    boxes.values().forEach(b -> b.addActionListener(e -> update.run()));
    update.run();
    final JScrollPane scroll = new JScrollPane(list);
    scroll.setBorder(null);
    panel.add(scroll);
    panel.add(total);
    final int answer =
        JOptionPane.showOptionDialog(
            parent,
            panel,
            "Declare Lend-lease",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE,
            null,
            new String[] {"Declare", "None"},
            "Declare");
    if (answer != 0) {
      return Optional.empty();
    }
    final List<LendLease.Order> orders = new ArrayList<>();
    boxes.forEach(
        (recipient, box) -> {
          final int i = box.getSelectedIndex();
          if (i > 0) {
            orders.add(choices.get(recipient).get(i - 1).order());
          }
        });
    return Optional.of(orders);
  }

  private static int cost(
      final Map<GamePlayer, List<LendLease.Choice>> choices,
      final Map<GamePlayer, JComboBox<String>> boxes) {
    int cost = 0;
    for (final Map.Entry<GamePlayer, JComboBox<String>> e : boxes.entrySet()) {
      final int i = e.getValue().getSelectedIndex();
      if (i > 0) {
        cost += choices.get(e.getKey()).get(i - 1).cost();
      }
    }
    return cost;
  }
}
