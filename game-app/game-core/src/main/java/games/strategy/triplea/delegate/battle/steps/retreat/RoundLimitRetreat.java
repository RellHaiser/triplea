package games.strategy.triplea.delegate.battle.steps.retreat;

import static games.strategy.triplea.delegate.battle.BattleState.Side.DEFENSE;
import static games.strategy.triplea.delegate.battle.BattleState.Side.OFFENSE;
import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ALIVE;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.delegate.ExecutionStack;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.battle.BattleActions;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.steps.BattleStep;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.AllArgsConstructor;

/**
 * At the last round of a battle whose round limit comes from its site's terrain ({@code
 * maxBattleRounds}, e.g. 3 rounds in cities), an attacker that has not won must retreat. Units that
 * cannot retreat (amphibious assaults, or no friendly zone to retreat to) are eliminated.
 */
@AllArgsConstructor
public class RoundLimitRetreat implements BattleStep {

  private static final long serialVersionUID = 4419213021765372907L;

  private final BattleState battleState;

  private final BattleActions battleActions;

  @Override
  public List<StepDetails> getAllStepDetails() {
    return applies() ? List.of(new StepDetails(getName(), this)) : List.of();
  }

  private boolean applies() {
    return battleState.isRoundLimitRetreat()
        && battleState.getStatus().isLastRound()
        && !battleState.getStatus().isOver();
  }

  private String getName() {
    return battleState.getPlayer(OFFENSE).getName() + " must retreat: round limit";
  }

  @Override
  public Order getOrder() {
    return Order.ROUND_LIMIT_RETREAT;
  }

  @Override
  public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
    if (!applies()
        || battleState.filterUnits(ALIVE, OFFENSE).stream()
            .noneMatch(Matches.unitIsNotInfrastructure())
        || battleState.filterUnits(ALIVE, DEFENSE).stream()
            .noneMatch(Matches.unitIsNotInfrastructure())) {
      return; // the battle is decided; the end-of-battle check deals with it
    }
    final GamePlayer attacker = battleState.getPlayer(OFFENSE);
    final Retreater retreater =
        battleState.getStatus().isAmphibious()
            ? new RetreaterPartialAmphibious(battleState)
            : new RetreaterGeneral(battleState);
    final Collection<Unit> retreatUnits = retreater.getRetreatUnits();
    final Collection<Territory> sites =
        retreatUnits.isEmpty() ? List.of() : retreater.getPossibleRetreatSites(retreatUnits);
    final Collection<Unit> retreated = new ArrayList<>();
    if (!sites.isEmpty()) {
      final Territory retreatTo =
          battleActions
              .queryRetreatTerritory(
                  battleState,
                  bridge,
                  attacker,
                  sites,
                  attacker.getName() + " must retreat: the battle has reached its round limit")
              .orElse(sites.iterator().next());
      final Retreater.RetreatChanges changes = retreater.computeChanges(retreatTo);
      bridge.addChange(changes.getChange());
      retreated.addAll(retreatUnits);
      changes
          .getHistoryText()
          .forEach(
              child ->
                  bridge.getHistoryWriter().addChildToEvent(child.getText(), child.getUnits()));
    }
    final Collection<Unit> trapped = new ArrayList<>(battleState.filterUnits(ALIVE, OFFENSE));
    trapped.removeAll(retreated);
    if (!trapped.isEmpty()) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              MyFormatter.unitsToText(trapped)
                  + " could not retreat at the round limit and are eliminated",
              trapped);
      battleActions.removeUnits(trapped, bridge, battleState.getBattleSite(), OFFENSE);
    }
  }
}
