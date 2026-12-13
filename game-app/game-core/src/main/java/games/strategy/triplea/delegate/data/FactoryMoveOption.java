package games.strategy.triplea.delegate.data;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import java.io.Serializable;
import lombok.Getter;

/**
 * A factory a nation may move by rail now, and where to (e.g. Global War 1936 rule 15.3, the USSR's
 * Factory Movement): {@code railMoves} Strategic Rail Moves; {@code anywhere} for the one move a
 * Player Turn outside the Home Country restriction ("Access to the Mediterranean").
 */
@Getter
public final class FactoryMoveOption implements Serializable {
  private static final long serialVersionUID = 1L;

  private final Unit factory;
  private final Territory from;
  private final Territory to;
  private final int railMoves;
  private final boolean anywhere;

  public FactoryMoveOption(
      final Unit factory,
      final Territory from,
      final Territory to,
      final int railMoves,
      final boolean anywhere) {
    this.factory = factory;
    this.from = from;
    this.to = to;
    this.railMoves = railMoves;
    this.anywhere = anywhere;
  }

  /** The factory and where it is, as a player sees it. */
  public String factoryLabel() {
    return factory.getType().getName().replace('_', ' ')
        + " in "
        + from.getName()
        + (factory.getUnitDamage() > 0 ? " (damage " + factory.getUnitDamage() + ")" : "");
  }

  /** Where it goes, as a player sees it. */
  public String destinationLabel() {
    return to.getName()
        + " ("
        + railMoves
        + (railMoves == 1 ? " Strategic Rail Move" : " Strategic Rail Moves")
        + (anywhere ? ", outside the Home Country restriction" : "")
        + ")";
  }

  @Override
  public String toString() {
    return factoryLabel() + " to " + destinationLabel();
  }
}
