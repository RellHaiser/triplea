package games.strategy.triplea.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ui.ConvoyRaidsDialog.Line;
import games.strategy.triplea.ui.ConvoyRaidsDialog.Raid;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConvoyRaidsDialogTest {
  private final Unit idle = ship(List.of());
  private final Unit raiding = ship(List.of("B", "A"));
  private final ConvoyRaidsDialog.Option option = option(List.of(idle, raiding));

  private static Unit ship(final List<String> lines) {
    final Unit ship = mock(Unit.class);
    lenient().when(ship.getConvoyRaid()).thenReturn(lines);
    return ship;
  }

  private static ConvoyRaidsDialog.Option option(final List<Unit> ships) {
    return new ConvoyRaidsDialog.Option(
        mock(Territory.class),
        Map.of("submarine", ships),
        List.of(new Line("A", "A"), new Line("B", "B"), new Line("C", "C")));
  }

  @Test
  void theOrderShownIsTheOneDeclared() {
    assertThat(List.of(option.order(0), option.order(1), option.order(2))).containsExactly(2, 1, 0);
    final ConvoyRaidsDialog.Option none = option(List.of(idle));
    assertThat(List.of(none.order(0), none.order(1), none.order(2))).containsExactly(1, 2, 3);
  }

  @Test
  void nothingChanges() {
    assertThat(ConvoyRaidsDialog.raids(option, List.of(1), List.of(2, 1, 0))).isEmpty();
  }

  @Test
  void anotherShipRaidsTheSameLines() {
    assertThat(ConvoyRaidsDialog.raids(option, List.of(2), List.of(2, 1, 0)))
        .containsExactly(new Raid(List.of(idle), List.of("B", "A")));
  }

  @Test
  void theOrderChanges() {
    assertThat(ConvoyRaidsDialog.raids(option, List.of(1), List.of(1, 0, 2)))
        .containsExactly(new Raid(List.of(raiding), List.of("A", "C")));
  }

  @Test
  void withoutLinesNoShipRaids() {
    assertThat(ConvoyRaidsDialog.raids(option, List.of(2), List.of(0, 0, 0)))
        .containsExactly(new Raid(List.of(raiding), List.of()));
  }
}
