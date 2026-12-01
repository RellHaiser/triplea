package games.strategy.triplea.delegate.battle.steps.fire;

import games.strategy.triplea.delegate.DiceRoll;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Tracks the state through a Fire round (dice roll, select casualties, remove casualties) */
@Data
public class FireRoundState implements Serializable {
  private static final long serialVersionUID = -3888678807586940147L;

  private DiceRoll dice;

  private CasualtyDetails casualties;

  /** The Target Selection hits in the dice (null in rounds saved before Target Selection). */
  private List<TargetSelection.Hit> targetSelectionHits = new ArrayList<>();

  public List<TargetSelection.Hit> getTargetSelectionHits() {
    return targetSelectionHits == null ? List.of() : targetSelectionHits;
  }
}
