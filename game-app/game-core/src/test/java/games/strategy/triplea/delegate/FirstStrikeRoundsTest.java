package games.strategy.triplea.delegate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.UnitAttachment;
import org.junit.jupiter.api.Test;

/**
 * The {@code firstStrikeRounds} unit option (Global War 1936: artillery strike first in round 1).
 */
class FirstStrikeRoundsTest {

  private static Unit givenFirstStrikeUnit(final int firstStrikeRounds) {
    final Unit unit = mock(Unit.class);
    final UnitAttachment unitAttachment = mock(UnitAttachment.class);
    when(unit.getUnitAttachment()).thenReturn(unitAttachment);
    when(unitAttachment.getIsFirstStrike()).thenReturn(true);
    when(unitAttachment.getFirstStrikeRounds()).thenReturn(firstStrikeRounds);
    return unit;
  }

  @Test
  void firstStrikeOnlyInItsRounds() {
    final Unit artillery = givenFirstStrikeUnit(1);
    assertThat(Matches.unitIsFirstStrike(1).test(artillery)).isTrue();
    assertThat(Matches.unitIsFirstStrike(2).test(artillery)).isFalse();
  }

  @Test
  void firstStrikeEveryRoundWhenUnlimited() {
    assertThat(Matches.unitIsFirstStrike(5).test(givenFirstStrikeUnit(-1))).isTrue();
    assertThat(Matches.unitIsFirstStrike(5).test(givenFirstStrikeUnit(0)))
        .as("unset in a mock")
        .isTrue();
  }

  @Test
  void roundLimitedFirstStrikeIsNotASubmarineAbility() {
    assertThat(Matches.unitHasSubBattleAbilities().test(givenFirstStrikeUnit(1))).isFalse();
    assertThat(Matches.unitHasSubBattleAbilities().test(givenFirstStrikeUnit(-1))).isTrue();
  }
}
