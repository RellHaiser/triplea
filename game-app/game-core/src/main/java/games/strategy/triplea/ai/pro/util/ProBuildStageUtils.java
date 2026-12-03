package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.ai.pro.data.ProPurchaseOption;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.BuildStages;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Units built in stages (e.g. Global War 1936 rule 8.3) for the AI: it pays every stage it can,
 * those nearest completion first, before buying anything else, and starts at most one capital ship
 * a turn with what is left over. It never starts a facility built in stages.
 */
public final class ProBuildStageUtils {
  private ProBuildStageUtils() {}

  /** A stage payment and how many units under construction it may be paid for now. */
  public record Payment(ProPurchaseOption option, UnitType stage, int count) {}

  /** The stage payments {@code player} may make now, those nearest completion first. */
  public static List<Payment> payments(
      final GameState data, final GamePlayer player, final List<ProPurchaseOption> options) {
    return options.stream()
        .filter(o -> o.getQuantity() == 1)
        .map(
            o -> {
              final UnitType stage = stage(o);
              return new Payment(
                  o, stage, BuildStages.payable(data, player, stage, Set.of()).size());
            })
        .filter(p -> p.count() > 0)
        .sorted(
            Comparator.comparingInt((Payment p) -> BuildStages.paymentsLeft(p.stage()))
                .thenComparing(p -> p.stage().getName()))
        .toList();
  }

  /**
   * The capital ship (a ship built in stages) to start: the most attack and defence per PU over all
   * its stages, among the {@code starts} (purchases of a first stage) whose every stage can be paid
   * with {@code payments} (stage payment options).
   */
  public static Optional<ProPurchaseOption> capitalShipToStart(
      final List<ProPurchaseOption> starts,
      final List<ProPurchaseOption> payments,
      final GamePlayer player) {
    return starts.stream()
        .filter(
            o ->
                o.getQuantity() == 1
                    && !o.getUnitType().getUnitAttachment().isInfrastructure()
                    && totalCost(o, payments) > 0)
        .max(
            Comparator.comparingDouble((ProPurchaseOption o) -> value(o, payments, player))
                .thenComparing(o -> o.getUnitType().getName(), Comparator.reverseOrder()));
  }

  /** The unit type a stage payment option moves along the build queue. */
  public static UnitType stage(final ProPurchaseOption payment) {
    return payment.getUnitType().getUnitAttachment().getBuildStageAdvance();
  }

  /**
   * What a unit started by {@code start} costs over all its stages, or 0 if a stage can't be paid.
   */
  static int totalCost(final ProPurchaseOption start, final List<ProPurchaseOption> payments) {
    int total = start.getCost();
    UnitType current = start.getUnitType();
    while (current.getUnitAttachment().getNextBuildStage() != null) {
      final UnitType at = current;
      final Optional<ProPurchaseOption> payment =
          payments.stream().filter(p -> at.equals(stage(p))).findFirst();
      if (payment.isEmpty()) {
        return 0;
      }
      total += payment.get().getCost();
      current = current.getUnitAttachment().getNextBuildStage();
    }
    return total;
  }

  private static double value(
      final ProPurchaseOption start,
      final List<ProPurchaseOption> payments,
      final GamePlayer player) {
    final UnitType type = start.getUnitType();
    final UnitAttachment finished =
        type.getUnitAttachment().getFinishedType(type).getUnitAttachment();
    final double strength =
        (finished.getAttack(player) + finished.getDefense(player))
            * Math.max(1, finished.getHitPoints());
    return strength / totalCost(start, payments);
  }
}
