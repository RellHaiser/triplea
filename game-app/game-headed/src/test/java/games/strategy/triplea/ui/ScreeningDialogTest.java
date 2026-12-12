package games.strategy.triplea.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScreeningDialogTest {
  private final Unit fighting = ship(0);
  private final Unit heldBack = ship(1);
  // moved on after a screening battle, and is held back again
  private final Unit heldBackAgain = ship(5);
  private final List<ScreeningDialog.Option> options =
      List.of(
          new ScreeningDialog.Option(
              mock(Territory.class),
              "1 destroyer",
              "transport",
              List.of(fighting, heldBack, heldBackAgain)));

  private static Unit ship(final int continuing) {
    final Unit ship = mock(Unit.class);
    lenient().when(ship.getContinuing()).thenReturn(continuing);
    return ship;
  }

  @Test
  void shipsStayHeldBack() {
    assertThat(ScreeningDialog.changes(options, List.of(2)))
        .isEqualTo(new ScreeningDialog.Changes(List.of(), List.of()));
  }

  @Test
  void moreShipsAreHeldBack() {
    assertThat(ScreeningDialog.changes(options, List.of(3)))
        .isEqualTo(new ScreeningDialog.Changes(List.of(fighting), List.of()));
  }

  @Test
  void shipsFightAfterAll() {
    assertThat(ScreeningDialog.changes(options, List.of(0)))
        .isEqualTo(new ScreeningDialog.Changes(List.of(), List.of(heldBack, heldBackAgain)));
  }
}
