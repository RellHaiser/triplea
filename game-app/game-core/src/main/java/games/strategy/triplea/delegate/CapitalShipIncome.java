package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TriggerAttachment;
import java.util.Collection;
import lombok.experimental.UtilityClass;

/**
 * Income increases for Capital Ships started or completed (e.g. the Global War 1936 national
 * sheets: each Capital Ship Germany completes and places on the map gives Great Britain +1 IPP;
 * each one Japan starts gives the USA +1). PlayerAttachment capitalShipIncome on the builder:
 * {@code start:Player:amount} (bought: in the build queue) or {@code complete:Player:amount}
 * (placed on the map). As other income increases caused by another nation, at once and up to Full
 * Production (rule 5.2).
 */
@UtilityClass
public final class CapitalShipIncome {
  public static final String START = "start";
  public static final String COMPLETE = "complete";

  /** Whether {@code type} is a Capital Ship, or one under construction. */
  public static boolean isCapitalShip(final UnitType type) {
    UnitType finished = type;
    for (int i = 0; i < 20 && finished.getUnitAttachment().getNextBuildStage() != null; i++) {
      finished = finished.getUnitAttachment().getNextBuildStage();
    }
    return finished.getUnitAttachment().isCapitalShip();
  }

  /**
   * The increases for the Capital Ships among {@code units} that {@code builder} has started
   * ({@link #START}: bought) or completed ({@link #COMPLETE}: placed, finished).
   */
  public static void apply(
      final IDelegateBridge bridge,
      final GamePlayer builder,
      final Collection<Unit> units,
      final String when) {
    final PlayerAttachment pa = PlayerAttachment.get(builder);
    if (pa == null || pa.getCapitalShipIncome().isEmpty()) {
      return;
    }
    final long ships =
        units.stream()
            .filter(u -> isCapitalShip(u.getType()))
            .filter(u -> START.equals(when) || u.getUnitAttachment().getNextBuildStage() == null)
            .count();
    for (final String entry : pa.getCapitalShipIncome()) {
      final String[] parts = entry.split(":");
      if (parts.length != 3 || !parts[0].equals(when)) {
        continue;
      }
      final GamePlayer gainer = bridge.getData().getPlayerList().getPlayerId(parts[1]);
      if (gainer == null) {
        continue;
      }
      for (long i = 0; i < ships; i++) {
        TriggerAttachment.applyIncomeIncrease(
            parts[2],
            builder.getName() + (START.equals(when) ? " starts" : " completes") + " a Capital Ship",
            gainer,
            bridge);
      }
    }
  }
}
