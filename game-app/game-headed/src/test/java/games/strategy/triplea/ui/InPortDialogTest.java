package games.strategy.triplea.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InPortDialogTest {
  private final Territory sea = mock(Territory.class);
  private final Territory hawaii = mock(Territory.class);
  private final Territory maui = mock(Territory.class);
  private final List<Unit> ships = List.of(mock(Unit.class), mock(Unit.class), mock(Unit.class));
  private final List<InPortDialog.Option> options =
      List.of(
          new InPortDialog.Option(sea, hawaii, "destroyer", ships),
          new InPortDialog.Option(sea, maui, "destroyer", ships));

  @Test
  void eachShipGoesInPortOnce() {
    assertThat(InPortDialog.entries(options, List.of(2, 3)))
        .isEqualTo(
            Map.of(
                new InPortDialog.Entry(sea, hawaii), Set.copyOf(ships.subList(0, 2)),
                new InPortDialog.Entry(sea, maui), Set.of(ships.get(2))));
  }

  @Test
  void noneChosen() {
    assertThat(InPortDialog.entries(options, List.of(0, 0))).isEmpty();
  }
}
