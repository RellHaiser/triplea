package games.strategy.triplea.ai.pro.data;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Resource;
import games.strategy.triplea.Constants;
import org.triplea.java.collections.IntegerMap;

/** Tracks available resources during an AI purchase analysis. */
public class ProResourceTracker {

  private final IntegerMap<Resource> resources;
  private IntegerMap<Resource> tempPurchases = new IntegerMap<>();
  // held back for a later part of the purchase (e.g. a purchase profile's naval share)
  private IntegerMap<Resource> held = new IntegerMap<>();

  public ProResourceTracker(final GamePlayer player) {
    resources = player.getResources().getResourcesCopy();
  }

  public ProResourceTracker(final int pus, final GameState data) {
    resources = new IntegerMap<>();
    resources.add(data.getResourceList().getResourceOrThrow(Constants.PUS), pus);
  }

  public boolean hasEnough(final ProPurchaseOption ppo) {
    return hasEnough(ppo.getCosts());
  }

  public boolean hasEnough(final IntegerMap<Resource> amount) {
    return getRemaining().greaterThanOrEqualTo(amount);
  }

  public void purchase(final ProPurchaseOption ppo) {
    resources.subtract(ppo.getCosts());
  }

  public void removePurchase(final ProPurchaseOption ppo) {
    if (ppo != null) {
      resources.add(ppo.getCosts());
    }
  }

  public void tempPurchase(final ProPurchaseOption ppo) {
    tempPurchases.add(ppo.getCosts());
  }

  public void removeTempPurchase(final ProPurchaseOption ppo) {
    if (ppo != null) {
      tempPurchases.subtract(ppo.getCosts());
    }
  }

  public void confirmTempPurchases() {
    resources.subtract(tempPurchases);
    clearTempPurchases();
  }

  public void clearTempPurchases() {
    tempPurchases = new IntegerMap<>();
  }

  /**
   * Holds back {@code pus} PUs (at most those remaining) from what the purchase may spend, until
   * {@link #release}; replaces what was held before.
   */
  public void hold(final int pus, final GameState data) {
    held = new IntegerMap<>();
    final Resource resource = data.getResourceList().getResourceOrThrow(Constants.PUS);
    held.put(resource, Math.max(0, Math.min(pus, getRemaining().getInt(resource))));
  }

  /** Makes everything held back available again. */
  public void release() {
    held = new IntegerMap<>();
  }

  public boolean isEmpty() {
    final IntegerMap<Resource> remaining = getRemaining();
    return !remaining.isEmpty() && remaining.allValuesEqual(0);
  }

  public int getRemainingPUs(final GameState data) {
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    return getRemaining().getInt(pus);
  }

  public int getTempPUs(final GameState data) {
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    return tempPurchases.getInt(pus);
  }

  @Override
  public String toString() {
    return getRemaining().toString().replaceAll("\n", " ");
  }

  private IntegerMap<Resource> getRemaining() {
    final IntegerMap<Resource> combinedResources = new IntegerMap<>(resources);
    combinedResources.subtract(tempPurchases);
    combinedResources.subtract(held);
    return combinedResources;
  }
}
