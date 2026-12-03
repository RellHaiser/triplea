package games.strategy.triplea.delegate.battle.steps.change;

import static games.strategy.triplea.delegate.battle.BattleState.Side.OFFENSE;
import static games.strategy.triplea.delegate.battle.FakeBattleState.givenBattleStateBuilder;
import static games.strategy.triplea.delegate.battle.steps.BattleStepsTest.givenAnyUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.history.IDelegateHistoryWriter;
import games.strategy.triplea.delegate.ExecutionStack;
import games.strategy.triplea.delegate.battle.BattleActions;
import games.strategy.triplea.delegate.battle.BattleState;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Amphibious assaults: the second wave sits out the first round, and joins only if another
 * attacking land unit survived it.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AmphibiousSecondWaveTest {

  @Mock ExecutionStack executionStack;
  @Mock IDelegateBridge delegateBridge;
  @Mock BattleActions battleActions;
  @Mock Territory battleSite;
  @Mock GamePlayer attacker;
  @Mock IDelegateHistoryWriter historyWriter;

  private BattleState givenBattle(final List<Unit> attackers, final Set<Unit> secondWave) {
    when(delegateBridge.getHistoryWriter()).thenReturn(historyWriter);
    when(attacker.getName()).thenReturn("attacker");
    attackers.forEach(unit -> when(unit.getOwner()).thenReturn(attacker));
    final BattleState battleState =
        spy(
            givenBattleStateBuilder()
                .battleSite(battleSite)
                .attacker(attacker)
                .battleRound(1)
                .attackingUnits(attackers)
                .defendingUnits(List.of(givenAnyUnit()))
                .build());
    doReturn(secondWave).when(battleState).getUnitsSittingOutRound();
    return battleState;
  }

  @Test
  void nothingWithoutASecondWave() {
    final BattleState battleState = givenBattle(List.of(givenAnyUnit()), Set.of());
    final AmphibiousSecondWave step = new AmphibiousSecondWave(battleState, battleActions);

    assertThat(step.getAllStepDetails()).isEmpty();
    step.execute(executionStack, delegateBridge);
    verify(battleState, never()).endSittingOut();
    verify(battleActions, never()).removeUnits(anyCollection(), any(), any(), any());
  }

  @Test
  void secondWaveJoinsWhenALandUnitSurvived() {
    final Unit infantry = givenAnyUnit();
    final Unit armor = givenAnyUnit();
    final BattleState battleState = givenBattle(List.of(infantry, armor), Set.of(armor));
    final AmphibiousSecondWave step = new AmphibiousSecondWave(battleState, battleActions);

    assertThat(step.getAllStepDetails()).hasSize(1);
    step.execute(executionStack, delegateBridge);
    verify(battleState).endSittingOut();
    verify(battleActions, never()).removeUnits(anyCollection(), any(), any(), any());
  }

  @Test
  void secondWaveIsLostWhenNoOtherLandUnitSurvived() {
    final Unit armor = givenAnyUnit();
    final BattleState battleState = givenBattle(List.of(armor), Set.of(armor));
    new AmphibiousSecondWave(battleState, battleActions).execute(executionStack, delegateBridge);

    verify(battleState).endSittingOut();
    verify(battleActions).removeUnits(List.of(armor), delegateBridge, battleSite, OFFENSE);
  }

  @Test
  void nothingAfterTheFirstRound() {
    final Unit armor = givenAnyUnit();
    final BattleState battleState =
        spy(
            givenBattleStateBuilder()
                .battleRound(2)
                .attackingUnits(List.of(armor))
                .defendingUnits(List.of(givenAnyUnit()))
                .build());
    doReturn(Set.of(armor)).when(battleState).getUnitsSittingOutRound();
    new AmphibiousSecondWave(battleState, battleActions).execute(executionStack, delegateBridge);
    verify(battleActions, never()).removeUnits(anyCollection(), any(), any(), any());
  }
}
