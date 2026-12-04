package games.strategy.triplea.delegate;

import static org.assertj.core.api.Assertions.assertThat;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.ResourceLoader;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.ui.mapdata.MapData;
import java.awt.Point;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Units on a border are drawn there (e.g. Global War 1936 fortifications, coastal artillery and
 * naval facilities): which borders they sit on, and the map's border_place.txt and
 * border_lines.txt.
 */
class BorderDrawingTest extends AbstractDelegateTestCase {
  @TempDir Path mapFolder;

  private Unit unit(final UnitType type, final Territory where) {
    final Unit unit = type.create(british);
    where.getUnitCollection().add(unit);
    return unit;
  }

  @Test
  void whichBordersAUnitSitsOn() {
    final UnitType fort = GameDataTestUtil.infantry(gameData);
    fort.getUnitAttachment().setBorderDefenseEffect(new TerritoryEffect("fortified", gameData));
    final Territory zone = westCanada;
    final List<Territory> neighbours = gameData.getMap().getNeighbors(zone).stream().toList();
    final Unit facing = unit(fort, zone);
    gameData.performChange(
        ChangeFactory.unitPropertyChange(
            facing, neighbours.get(0), Unit.PropertyName.BORDER_FACING));
    assertThat(BorderDefenses.facing(facing, zone)).containsExactly(neighbours.get(0));
    assertThat(BorderDefenses.facing(unit(fort, zone), zone))
        .as("a fortification facing no border it was given")
        .isEmpty();

    final Unit yard = unit(battleship, uk);
    gameData.performChange(
        ChangeFactory.unitPropertyChange(yard, List.of(northSea), Unit.PropertyName.SEA_FACING));
    assertThat(BorderDefenses.facing(yard, uk)).containsExactly(northSea);
    assertThat(BorderDefenses.facing(unit(battleship, northSea), northSea)).isEmpty();
  }

  @Test
  void whichBordersLightUpForAUnit() throws Exception {
    final UnitType fort = GameDataTestUtil.infantry(gameData);
    fort.getUnitAttachment().setBorderDefenseEffect(new TerritoryEffect("fortified", gameData));
    final Territory zone = westCanada;
    final TerritoryAttachment ta = TerritoryAttachment.get(zone).orElseThrow();
    final List<Territory> neighbours =
        gameData.getMap().getNeighbors(zone).stream()
            .sorted(Comparator.comparing(Territory::getName))
            .toList();
    final Unit fortification = unit(fort, zone);
    assertThat(BorderDefenses.guardsEveryBorder(fortification, zone))
        .as("facing no border it was given")
        .isTrue();
    assertThat(BorderDefenses.shownBorders(fortification, zone)).isEmpty();

    ta.getPropertyOrThrow("borderDefense")
        .setValue("infantry:" + neighbours.get(0).getName() + ":" + neighbours.get(1).getName());
    assertThat(BorderDefenses.guardsEveryBorder(fortification, zone)).isFalse();
    assertThat(BorderDefenses.shownBorders(fortification, zone))
        .as("listed on two borders: both light up")
        .containsExactly(neighbours.get(0), neighbours.get(1));
    assertThat(BorderDefenses.facing(fortification, zone)).as("drawn in the stack").isEmpty();

    final Unit faced = unit(fort, zone);
    gameData.performChange(
        ChangeFactory.unitPropertyChange(
            faced, neighbours.get(2), Unit.PropertyName.BORDER_FACING));
    assertThat(BorderDefenses.shownBorders(faced, zone)).containsExactly(neighbours.get(2));

    ta.setWholeZoneBorderDefenseForTesting(true);
    assertThat(BorderDefenses.guardsEveryBorder(fortification, zone))
        .as("in a city or Special Fortification Area")
        .isTrue();
    assertThat(BorderDefenses.guardsEveryBorder(faced, zone)).isTrue();
    assertThat(BorderDefenses.shownBorders(faced, zone)).isEmpty();
    assertThat(BorderDefenses.guardsEveryBorder(unit(battleship, zone), zone))
        .as("not a border defense")
        .isFalse();
  }

  @Test
  void theMapSaysWhereUnitsOnABorderAreDrawn() throws IOException {
    write("polygons.txt", "United Kingdom  <  (0,0) (10,0) (10,10)  >");
    write("centers.txt", "United Kingdom  (5,5)");
    write("map.properties", "map.width=100");
    write(
        "border_place.txt",
        "United Kingdom|North Sea Zone  (40,50)\nUnited Kingdom|North Sea Zone|X  (44,54)");
    write("border_lines.txt", "United Kingdom|North Sea Zone  <  (1,2) (3,4) (5,6)  >");
    final MapData mapData = new MapData(new ResourceLoader(mapFolder));

    assertThat(mapData.getBorderPlacePoint(uk, List.of(northSea))).contains(new Point(40, 50));
    assertThat(mapData.getBorderPlacePoint(uk, List.of(northSea, germany)))
        .as("two borders without a spot of their own: the first one's")
        .contains(new Point(40, 50));
    assertThat(mapData.getBorderPlacePoint(uk, List.of(germany))).isEmpty();
    assertThat(mapData.getBorderPlacePoint(uk, List.of())).isEmpty();
    assertThat(mapData.getBorderLines(uk, northSea)).hasSize(1);
    assertThat(mapData.getBorderLines(uk, northSea).get(0).npoints).isEqualTo(3);
    assertThat(mapData.getBorderLines(uk, germany)).isEmpty();

    final Unit yard = unit(battleship, uk);
    assertThat(mapData.getDrawnBorders(yard, uk)).as("not on a border").isEmpty();
    gameData.performChange(
        ChangeFactory.unitPropertyChange(yard, List.of(northSea), Unit.PropertyName.SEA_FACING));
    assertThat(mapData.getDrawnBorders(yard, uk)).containsExactly(northSea);
    gameData.performChange(
        ChangeFactory.unitPropertyChange(yard, List.of(germany), Unit.PropertyName.SEA_FACING));
    assertThat(mapData.getDrawnBorders(yard, uk)).as("no spot: in the middle").isEmpty();
  }

  private void write(final String name, final String text) throws IOException {
    Files.writeString(mapFolder.resolve(name), text + "\n", StandardCharsets.UTF_8);
  }
}
