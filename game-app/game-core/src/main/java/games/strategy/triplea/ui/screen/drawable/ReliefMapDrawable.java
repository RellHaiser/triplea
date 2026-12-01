package games.strategy.triplea.ui.screen.drawable;

import games.strategy.triplea.image.TileImageFactory;
import games.strategy.triplea.ui.UiContext;
import java.awt.Image;

/** Draws a relief map tile. */
public class ReliefMapDrawable extends MapTileDrawable {
  /** The Show Map Blends setting under which {@link #noImage} was found. */
  private boolean noImageWithBlends;

  public ReliefMapDrawable(final int x, final int y, final UiContext uiContext) {
    super(x, y, uiContext);
  }

  @Override
  protected Image getImage() {
    // Whether a tile has an image depends on the blend setting (a blended tile is drawn even where
    // the map has no relief tile), so a missing image is only remembered for the setting it was
    // found under; otherwise the tile would stay unblended after Show Map Blends is turned on.
    if (noImage && noImageWithBlends == TileImageFactory.getShowMapBlends()) {
      return null;
    }
    if (!TileImageFactory.getShowReliefImages()) {
      return null;
    }
    final Image image = uiContext.getTileImageFactory().getReliefTile(x, y);
    noImage = image == null;
    noImageWithBlends = TileImageFactory.getShowMapBlends();
    return image;
  }

  @Override
  public DrawLevel getLevel() {
    return DrawLevel.RELIEF_LEVEL;
  }
}
