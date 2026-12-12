package games.strategy.triplea.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.delegate.EscortsAndRaiders.Role;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EscortsAndRaidersDialogTest {
  private final Unit plain = ship(false, 0);
  private final Unit escort = ship(true, 0);
  private final Unit newRaider = ship(false, 1);
  private final Unit raider = ship(false, 2);
  private final List<EscortsAndRaidersDialog.Option> options =
      List.of(
          new EscortsAndRaidersDialog.Option(
              mock(Territory.class),
              "battlecruiser",
              List.of(plain, escort, newRaider, raider),
              4,
              1,
              4));

  private static Unit ship(final boolean isEscort, final int raider) {
    final Unit ship = mock(Unit.class);
    lenient().when(ship.isEscort()).thenReturn(isEscort);
    lenient().when(ship.getRaider()).thenReturn(raider);
    return ship;
  }

  @Test
  void shipsKeepTheirDesignations() {
    assertThat(EscortsAndRaidersDialog.changes(options, List.of(1), List.of(2))).isEmpty();
  }

  @Test
  void raidersThatHaveMovedStayRaiders() {
    assertThat(EscortsAndRaidersDialog.changes(options, List.of(0), List.of(1)))
        .isEqualTo(Map.of(Role.NONE, List.of(newRaider, escort)));
  }

  @Test
  void shipsWithoutADesignationAreTakenFirst() {
    assertThat(EscortsAndRaidersDialog.changes(options, List.of(2), List.of(2)))
        .isEqualTo(Map.of(Role.ESCORT, List.of(plain)));
  }
}
