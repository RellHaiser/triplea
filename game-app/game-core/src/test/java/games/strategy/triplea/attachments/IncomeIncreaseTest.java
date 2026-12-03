package games.strategy.triplea.attachments;

import static games.strategy.triplea.delegate.MockDelegateBridge.withValues;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.gameparser.GameParseException;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.history.IDelegateHistoryWriter;
import games.strategy.triplea.Constants;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Income below Full Production: the player attachment's income shortfall, the trigger option
 * incomeIncrease that reduces it, and the condition declaredWarOn.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class IncomeIncreaseTest {
  private static final FireTriggerParams FIRE =
      new FireTriggerParams("before", "step", false, false, false, false);

  @Mock IDelegateBridge bridge;
  @Mock IDelegateHistoryWriter historyWriter;

  private GameData gameData;
  private GamePlayer ussr;
  private PlayerAttachment ussrAttachment;

  @BeforeEach
  void setUp() throws Exception {
    gameData = new GameData();
    when(bridge.getData()).thenReturn(gameData);
    when(bridge.getHistoryWriter()).thenReturn(historyWriter);
    doAnswer(
            invocation -> {
              gameData.performChange(invocation.getArgument(0, Change.class));
              return null;
            })
        .when(bridge)
        .addChange(any());
    ussr = addPlayer("USSR");
    ussrAttachment = ussr.getPlayerAttachment();
    ussrAttachment.getPropertyOrThrow("incomeShortfall").setValue("42");
  }

  private GamePlayer addPlayer(final String name) {
    final GamePlayer player = new GamePlayer(name, gameData);
    gameData.getPlayerList().addPlayerId(player);
    player.addAttachment(
        Constants.PLAYER_ATTACHMENT_NAME,
        new PlayerAttachment(Constants.PLAYER_ATTACHMENT_NAME, player, gameData));
    return player;
  }

  private void fire(final String increase) throws Exception {
    final TriggerAttachment trigger = new TriggerAttachment("triggerAttachment", ussr, gameData);
    trigger.getPropertyOrThrow("incomeIncrease").setValue(increase);
    TriggerAttachment.triggerIncomeIncrease(Set.of(trigger), bridge, FIRE);
  }

  @Test
  void diceReduceTheShortfall() throws Exception {
    when(bridge.getRandom(anyInt(), anyInt(), any(), any(), anyString())).thenAnswer(withValues(6));
    fire("1D12");
    assertThat(ussrAttachment.getIncomeShortfall()).isEqualTo(35);
  }

  @Test
  void severalDiceAreAdded() throws Exception {
    when(bridge.getRandom(anyInt(), anyInt(), any(), any(), anyString()))
        .thenAnswer(withValues(0, 11));
    fire("2D12");
    assertThat(ussrAttachment.getIncomeShortfall()).isEqualTo(29);
  }

  @Test
  void fullProductionClearsTheShortfall() throws Exception {
    fire("full");
    assertThat(ussrAttachment.getIncomeShortfall()).isZero();
  }

  @Test
  void incomeNeverPassesFullProduction() throws Exception {
    ussrAttachment.getPropertyOrThrow("incomeShortfall").setValue("3");
    fire("5");
    assertThat(ussrAttachment.getIncomeShortfall()).isZero();
  }

  @Test
  void noDiceAtFullProduction() throws Exception {
    ussrAttachment.getPropertyOrThrow("incomeShortfall").setValue("0");
    fire("1D12");
    verify(bridge, never()).getRandom(anyInt(), anyInt(), any(), any(), anyString());
    assertThat(ussrAttachment.getIncomeShortfall()).isZero();
  }

  @Test
  void aNegativeIncreaseIsADecrease() throws Exception {
    fire("-10");
    assertThat(ussrAttachment.getIncomeShortfall()).isEqualTo(52);
  }

  @Test
  void badValuesAreRejected() {
    final TriggerAttachment trigger = new TriggerAttachment("triggerAttachment", ussr, gameData);
    assertThatThrownBy(() -> trigger.getPropertyOrThrow("incomeIncrease").setValue("D12"))
        .hasRootCauseInstanceOf(GameParseException.class);
  }

  @Test
  void declaredWarOnLooksAtTheConditionsPlayers() throws Exception {
    final GamePlayer germany = addPlayer("Germany");
    final GamePlayer italy = addPlayer("Italy");
    final GamePlayer poland = addPlayer("Poland");
    final RulesAttachment condition = new RulesAttachment("conditionAttachment", ussr, gameData);
    condition.getPropertyOrThrow("players").setValue("Germany:Italy");
    condition.getPropertyOrThrow("declaredWarOn").setValue("USSR");

    assertThat(condition.isSatisfied(null, bridge)).isFalse();
    germany.getPlayerAttachment().getPropertyOrThrow("declaredWarOn").setValue(List.of(poland));
    assertThat(condition.isSatisfied(null, bridge)).isFalse();
    italy.getPlayerAttachment().getPropertyOrThrow("declaredWarOn").setValue(List.of(ussr));
    assertThat(condition.isSatisfied(null, bridge)).isTrue();
  }
}
