package games.strategy.engine.data;

import games.strategy.triplea.ai.AbstractAi;
import games.strategy.triplea.delegate.remote.IAbstractPlaceDelegate;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import games.strategy.triplea.delegate.remote.IPurchaseDelegate;
import games.strategy.triplea.delegate.remote.ITechDelegate;

/**
 * A seat left to a passive person in the milestone 8 playtests ({@link Gw1936Playtests}): it buys,
 * researches and moves nothing, and answers the battle questions as the AI's defaults do. It is not
 * an AI ({@link #isAi()} is false), so the game records it as a person and the other players' AI
 * plays beside it as beside a person it cannot count on.
 */
final class Gw1936PassivePlayer extends AbstractAi {
  static final String LABEL = "Passive person (playtest)";

  Gw1936PassivePlayer(final String name) {
    super(name, LABEL);
  }

  @Override
  protected void purchase(
      final boolean purchaseForBid,
      final int pusToSpend,
      final IPurchaseDelegate purchaseDelegate,
      final GameData data,
      final GamePlayer player) {}

  @Override
  protected void tech(
      final ITechDelegate techDelegate, final GameData data, final GamePlayer player) {}

  @Override
  protected void move(
      final boolean nonCombat,
      final IMoveDelegate moveDel,
      final GameData data,
      final GamePlayer player) {}

  @Override
  protected void place(
      final boolean placeForBid,
      final IAbstractPlaceDelegate placeDelegate,
      final GameState data,
      final GamePlayer player) {}

  @Override
  public boolean isAi() {
    return false;
  }
}
