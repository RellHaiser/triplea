package games.strategy.triplea.delegate;

/**
 * Logic for placing units.
 *
 * <p>Known limitations. Doesnt take into account limits on number of factories that can be
 * produced. The situation where one has two non original factories a,b each with production 2. If
 * sea zone e neighbors a,b and sea zone f neighbors b. Then producing 2 in e could make it such
 * that you cannot produce in f The reason is that the production in e could be assigned to the
 * factory in b, leaving no capacity to produce in f. If anyone ever accidently runs into this
 * situation then they can undo the production, produce in f first, and then produce in e.
 */
public class PlaceDelegate extends AbstractPlaceDelegate {
  @Override
  public void start() {
    super.start();
    // the influence roll (e.g. Global War 1936 rules 15.2, 15.4), before anything is placed
    if (Influence.inUse(getData())) {
      Influence.roll(bridge, bridge.getGamePlayer());
    }
    // the units strategic objectives give to place at a factory (e.g. Global War 1936 rule 3.3)
    if (ObjectivePlacements.inUse(getData())) {
      ObjectivePlacements.hand(bridge, bridge.getGamePlayer());
    }
    // purchased units placed at another nation's factories (e.g. Global War 1936 rule 3.3,
    // Triumph of Capitalism)
    if (Objectives.inUse(getData())) {
      ObjectiveBonuses.placeBought(bridge, bridge.getGamePlayer());
    }
  }
}
