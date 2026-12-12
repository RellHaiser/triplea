package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.ProductionFrontier;
import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import java.util.List;
import lombok.experimental.UtilityClass;

/**
 * Units cheaper in a nation's first Production Phase at war with a Major Power, a special ability
 * of kind "warDiscount" ({@link Abilities}); rule 15.3, For the Motherland: "In the first
 * Production Phase that USSR is at war with a Major Power all units cost -1 IPP."
 *
 * <p>Fields: "discount" (IPP) and "rules", the production rules made cheaper (each has a twin
 * "rule_less<discount>"; the generator lists the units of rule 13.1 and their stage payments, not
 * facilities or upgrades). At the start of the first purchase step in which the nation is at war
 * with a Major Power the twins replace the rules in its production frontier (the round is recorded
 * in abilitiesUsed, "name=round"); at the end of that step the full-price rules come back.
 */
@UtilityClass
public final class WarDiscount {

  public static final String KIND = "warDiscount";

  private static boolean atWarWithMajorPower(final GameState data, final GamePlayer p) {
    return data.getPlayerList().getPlayers().stream()
        .anyMatch(
            q -> {
              final PlayerAttachment pa = PlayerAttachment.get(q);
              return pa != null && pa.isMajorPower() && data.getRelationshipTracker().isAtWar(p, q);
            });
  }

  /** The start of {@code player}'s purchase step. */
  public static void purchaseStart(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    if (GameStepPropertiesHelper.isBid(data)) {
      return;
    }
    final int round = data.getSequence().getRound();
    for (final Ability a : Abilities.of(player, KIND)) {
      final boolean used = Abilities.recorded(player, a.name()).isPresent();
      if (!used && atWarWithMajorPower(data, player)) {
        Abilities.record(bridge, player, a.name(), String.valueOf(round));
        bridge
            .getHistoryWriter()
            .startEvent(
                player.getName()
                    + " uses "
                    + a.name()
                    + ": its units cost "
                    + a.integer("discount")
                    + " IPP less in this Production Phase");
      }
      final boolean now =
          Abilities.recorded(player, a.name())
              .map(r -> r.equals(String.valueOf(round)))
              .orElse(false);
      swap(bridge, player, a, now);
    }
  }

  /** The end of {@code player}'s purchase step: full price again. */
  public static void purchaseEnd(final IDelegateBridge bridge, final GamePlayer player) {
    for (final Ability a : Abilities.of(player, KIND)) {
      if (swap(bridge, player, a, false)) {
        bridge
            .getHistoryWriter()
            .startEvent(player.getName() + " builds at full price again (" + a.name() + ")");
      }
    }
  }

  /** Puts the cheaper (or full-price) rules in the frontier; whether anything changed. */
  private static boolean swap(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Ability a,
      final boolean cheaper) {
    final GameData data = bridge.getData();
    final ProductionFrontier frontier = player.getProductionFrontier();
    final int n = a.integer("discount");
    if (frontier == null || n <= 0) {
      return false;
    }
    final CompositeChange change = new CompositeChange();
    final List<ProductionRule> rules = frontier.getRules();
    for (final String name : a.list("rules")) {
      final ProductionRule rule = data.getProductionRuleList().getProductionRule(name);
      final ProductionRule twin =
          data.getProductionRuleList().getProductionRule(name + "_less" + n);
      if (rule == null || twin == null) {
        continue;
      }
      final ProductionRule out = cheaper ? rule : twin;
      final ProductionRule in = cheaper ? twin : rule;
      if (rules.contains(out)) {
        change.add(ChangeFactory.removeProductionRule(out, frontier));
        if (!rules.contains(in)) {
          change.add(ChangeFactory.addProductionRule(in, frontier));
        }
      }
    }
    if (change.isEmpty()) {
      return false;
    }
    bridge.addChange(change);
    return true;
  }
}
