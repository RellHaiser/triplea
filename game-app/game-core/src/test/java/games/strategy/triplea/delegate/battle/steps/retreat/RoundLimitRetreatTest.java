package games.strategy.triplea.delegate.battle.steps.retreat;

import static games.strategy.triplea.Constants.TERRITORY_ATTACHMENT_NAME;
import static games.strategy.triplea.delegate.battle.BattleState.Side.OFFENSE;
import static games.strategy.triplea.delegate.battle.FakeBattleState.givenBattleStateBuilder;
import static games.strategy.triplea.delegate.battle.steps.BattleStepsTest.givenAnyUnit;
import static games.strategy.triplea.delegate.battle.steps.MockGameData.givenGameData;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitCollection;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.history.IDelegateHistoryWriter;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.ExecutionStack;
import games.strategy.triplea.delegate.battle.BattleActions;
import games.strategy.triplea.delegate.battle.BattleState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** Battles with a terrain round limit (maxBattleRounds): the attacker must retreat at the limit. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RoundLimitRetreatTest {

  @Mock ExecutionStack executionStack;
  @Mock IDelegateBridge delegateBridge;
  @Mock BattleActions battleActions;
  @Mock Territory battleSite;
  @Mock GamePlayer attacker;
  @Mock UnitCollection battleSiteCollection;
  @Mock IDelegateHistoryWriter historyWriter;

  private static Territory givenLandRetreatSite() {
    final Territory retreatSite = mock(Territory.class);
    final UnitCollection collection = mock(UnitCollection.class);
    when(retreatSite.getUnitCollection()).thenReturn(collection);
    when(collection.getHolder()).thenReturn(retreatSite);
    final TerritoryAttachment territoryAttachment = mock(TerritoryAttachment.class);
    when(territoryAttachment.getTerritoryEffect()).thenReturn(List.of());
    when(retreatSite.getAttachment(TERRITORY_ATTACHMENT_NAME)).thenReturn(territoryAttachment);
    return retreatSite;
  }

  private BattleState givenBattle(
      final int round, final Collection<Unit> attackers, final List<Territory> retreatSites) {
    when(delegateBridge.getHistoryWriter()).thenReturn(historyWriter);
    when(attacker.getName()).thenReturn("attacker");
    when(battleSite.getUnitCollection()).thenReturn(battleSiteCollection);
    when(battleSiteCollection.getHolder()).thenReturn(battleSite);
    attackers.forEach(unit -> when(unit.getOwner()).thenReturn(attacker));
    return spy(
        givenBattleStateBuilder()
            .battleSite(battleSite)
            .attacker(attacker)
            .battleRound(round)
            .maxBattleRounds(3)
            .roundLimitRetreat(true)
            .attackingUnits(attackers)
            .defendingUnits(List.of(givenAnyUnit()))
            .attackerRetreatTerritories(retreatSites)
            .gameData(givenGameData().build())
            .build());
  }

  @Test
  void nothingBeforeTheLimit() {
    final BattleState battleState = givenBattle(2, Set.of(givenAnyUnit()), List.of());
    final RoundLimitRetreat step = new RoundLimitRetreat(battleState, battleActions);

    assertThat(step.getAllStepDetails()).isEmpty();
    step.execute(executionStack, delegateBridge);
    verify(battleActions, never())
        .queryRetreatTerritory(any(), any(), any(), anyCollection(), anyString());
    verify(battleActions, never()).removeUnits(anyCollection(), any(), any(), any());
  }

  @Test
  void attackerRetreatsAtTheLimit() {
    final Collection<Unit> attackers = Set.of(givenAnyUnit());
    final Territory retreatSite = givenLandRetreatSite();
    final BattleState battleState = givenBattle(3, attackers, List.of(retreatSite));
    // declining is not allowed: the first retreat site is used
    when(battleActions.queryRetreatTerritory(
            eq(battleState), eq(delegateBridge), eq(attacker), eq(List.of(retreatSite)), any()))
        .thenReturn(Optional.empty());
    final RoundLimitRetreat step = new RoundLimitRetreat(battleState, battleActions);

    assertThat(step.getAllStepDetails()).hasSize(1);
    step.execute(executionStack, delegateBridge);
    verify(battleState).retreatUnits(OFFENSE, attackers);
    verify(battleActions, never()).removeUnits(anyCollection(), any(), any(), any());
  }

  @Test
  void attackerWithNowhereToRetreatIsEliminated() {
    final Collection<Unit> attackers = Set.of(givenAnyUnit());
    final BattleState battleState = givenBattle(3, attackers, List.of());
    new RoundLimitRetreat(battleState, battleActions).execute(executionStack, delegateBridge);

    verify(battleActions).removeUnits(List.copyOf(attackers), delegateBridge, battleSite, OFFENSE);
  }

  @Test
  void nothingWhenTheDefenderIsGone() {
    final BattleState battleState =
        spy(
            givenBattleStateBuilder()
                .battleRound(3)
                .maxBattleRounds(3)
                .roundLimitRetreat(true)
                .attackingUnits(List.of(givenAnyUnit()))
                .defendingUnits(List.of())
                .build());
    new RoundLimitRetreat(battleState, battleActions).execute(executionStack, delegateBridge);
    verify(battleActions, never()).removeUnits(anyCollection(), any(), any(), any());
  }
}
