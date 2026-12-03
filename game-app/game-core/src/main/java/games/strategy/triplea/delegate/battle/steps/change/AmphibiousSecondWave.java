package games.strategy.triplea.delegate.battle.steps.change;

import static games.strategy.triplea.delegate.battle.BattleState.Side.OFFENSE;
import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ALIVE;

import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.delegate.ExecutionStack;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.battle.BattleActions;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.steps.BattleStep;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.AllArgsConstructor;

/**
 * At the end of the first round of an amphibious assault, the second wave (units with the unit
 * option amphibiousSecondWave, which sat out the round) joins the battle if any other attacking
 * land unit survived the round. Otherwise the second wave is lost: it cannot retreat from an
 * amphibious assault (Global War 1936, rule 10.8.3).
 */
@AllArgsConstructor
public class AmphibiousSecondWave implements BattleStep {

  private static final long serialVersionUID = -2215086410386170617L;

  private final BattleState battleState;

  private final BattleActions battleActions;

  @Override
  public List<StepDetails> getAllStepDetails() {
    return applies() ? List.of(new StepDetails(getName(), this)) : List.of();
  }

  private boolean applies() {
    return battleState.getStatus().getRound() == 1
        && !battleState.getStatus().isOver()
        && !battleState.getUnitsSittingOutRound().isEmpty();
  }

  private String getName() {
    return battleState.getPlayer(OFFENSE).getName() + " amphibious second wave";
  }

  @Override
  public Order getOrder() {
    return Order.AMPHIBIOUS_SECOND_WAVE;
  }

  @Override
  public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
    if (!applies()) {
      return;
    }
    final Set<Unit> secondWave = battleState.getUnitsSittingOutRound();
    final boolean landUnitSurvived =
        battleState.filterUnits(ALIVE, OFFENSE).stream()
            .filter(Matches.unitIsLand().and(Matches.unitIsNotInfrastructure()))
            .anyMatch(u -> !secondWave.contains(u));
    battleState.endSittingOut();
    if (landUnitSurvived) {
      return;
    }
    final List<Unit> lost = new ArrayList<>(secondWave);
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            MyFormatter.unitsToText(lost)
                + " are lost: no other land unit survived the first round of the amphibious"
                + " assault",
            lost);
    battleActions.removeUnits(lost, bridge, battleState.getBattleSite(), OFFENSE);
  }
}
