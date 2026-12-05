package games.strategy.triplea.ui;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GameDataEvent;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.events.GameDataChangeListener;
import games.strategy.triplea.delegate.SupplyPaths;
import games.strategy.triplea.ui.panels.map.MapPanel;
import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.swing.SwingUtilities;

/**
 * Shades on the map what the current player's Supply Paths reach ({@link SupplyPaths}): land zones
 * green, sea zones in Naval Supply blue, sea zones blockaded against the player red. Kept up to
 * date while shown, as units move and turns pass.
 */
public final class SupplyOverlay {
  public static final String LEGEND =
      "Green: land zones the current player's Supply Paths reach. Blue: sea zones in its Naval"
          + " Supply. Red: sea zones blockaded against it.";
  private static final Color LAND = new Color(40, 200, 60);
  private static final Color SEA = new Color(40, 120, 255);
  private static final Color BLOCKADED = new Color(230, 30, 30);
  private static final int ALPHA = 90;

  private final GameData data;
  private final MapPanel mapPanel;
  private final Map<Territory, Color> drawn = new HashMap<>();
  private final GameDataChangeListener changes = change -> refreshLater();
  private boolean shown = false;
  private boolean pending = false;
  private GamePlayer player = null;

  public SupplyOverlay(final GameData data, final MapPanel mapPanel) {
    this.data = data;
    this.mapPanel = mapPanel;
    data.addGameDataEventListener(GameDataEvent.GAME_STEP_CHANGED, this::refreshLater);
  }

  public void setShown(final boolean value) {
    if (value == shown) {
      return;
    }
    shown = value;
    if (shown) {
      data.addDataChangeListener(changes);
    } else {
      data.removeDataChangeListener(changes);
    }
    refreshLater();
  }

  private void refreshLater() {
    if (pending || (!shown && drawn.isEmpty())) {
      return;
    }
    pending = true;
    SwingUtilities.invokeLater(this::refresh);
  }

  private void refresh() {
    pending = false;
    final Map<Territory, Color> wanted = new HashMap<>();
    if (shown) {
      try (GameData.Unlocker ignored = data.acquireReadLock()) {
        final GameStep step = data.getSequence().getStep();
        if (step != null && step.getPlayerId() != null && !step.getPlayerId().isNull()) {
          player = step.getPlayerId();
        }
        if (player != null) {
          final SupplyPaths.Supply supply = SupplyPaths.of(data, player);
          supply.land().forEach(t -> wanted.put(t, LAND));
          supply.sea().forEach(t -> wanted.put(t, SEA));
          supply.blockaded().forEach(t -> wanted.put(t, BLOCKADED));
        }
      }
    }
    for (final Territory t : Map.copyOf(drawn).keySet()) {
      if (!wanted.containsKey(t)) {
        mapPanel.clearTerritoryOverlay(t);
        drawn.remove(t);
      }
    }
    wanted.forEach(
        (t, color) -> {
          if (!Objects.equals(drawn.get(t), color)) {
            mapPanel.setTerritoryOverlayForTile(t, color, ALPHA);
            drawn.put(t, color);
          }
        });
    mapPanel.repaint();
  }
}
