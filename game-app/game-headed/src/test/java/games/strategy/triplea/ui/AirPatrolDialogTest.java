package games.strategy.triplea.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import java.util.List;
import org.junit.jupiter.api.Test;

class AirPatrolDialogTest {
  private final Unit plain = aircraft(0);
  private final Unit newPatrol = aircraft(5);
  private final Unit oldPatrol = aircraft(1);
  private final List<AirPatrolDialog.Option> options =
      List.of(
          new AirPatrolDialog.Option(
              mock(Territory.class), "fighter", List.of(plain, newPatrol, oldPatrol), 1, 3));

  private static Unit aircraft(final int patrol) {
    final Unit aircraft = mock(Unit.class);
    lenient().when(aircraft.getPatrol()).thenReturn(patrol);
    return aircraft;
  }

  @Test
  void aircraftStayOnPatrol() {
    assertThat(AirPatrolDialog.changes(options, List.of(2)))
        .isEqualTo(new AirPatrolDialog.Changes(List.of(), List.of()));
  }

  @Test
  void newPatrolsAreTakenOffFirst() {
    assertThat(AirPatrolDialog.changes(options, List.of(1)))
        .isEqualTo(new AirPatrolDialog.Changes(List.of(), List.of(newPatrol)));
  }

  @Test
  void otherAircraftGoOnPatrol() {
    assertThat(AirPatrolDialog.changes(options, List.of(3)))
        .isEqualTo(new AirPatrolDialog.Changes(List.of(plain), List.of()));
  }
}
