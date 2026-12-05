package games.strategy.triplea.delegate;

import static games.strategy.triplea.Constants.UNIT_ATTACHMENT_NAME;
import static org.assertj.core.api.Assertions.assertThat;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Supply Paths (e.g. Global War 1936 rule 1.11) on the delegate test map: British Supply Paths from
 * Egypt by land, and from the United Kingdom by sea to South Africa.
 */
class SupplyPathsTest extends AbstractDelegateTestCase {
  private Territory frenchWestAfrica;
  private UnitType minorPort;
  private UnitType majorPort;
  private Territory westSpainSeaZone;

  @BeforeEach
  void setUpSupply() throws Exception {
    frenchWestAfrica = gameData.getMap().getTerritoryOrNull("French West Africa");
    westSpainSeaZone = gameData.getMap().getTerritoryOrNull("West Spain Sea Zone");
    minorPort = port("minorPort", 2);
    majorPort = port("majorPort", 4);
    british.getPlayerAttachment().getPropertyOrThrow("homeCountry").setValue("United Kingdom");
    for (final Territory t : List.of(uk, egypt, kenya, southAfrica, frenchWestAfrica)) {
      own(t, british);
    }
    own(congo, japanese);
  }

  private UnitType port(final String name, final int range) throws Exception {
    final UnitType type = new UnitType(name, gameData);
    final UnitAttachment ua = new UnitAttachment(UNIT_ATTACHMENT_NAME, type, gameData);
    type.addAttachment(UNIT_ATTACHMENT_NAME, ua);
    gameData.getUnitTypeList().addUnitType(type);
    ua.getPropertyOrThrow("isInfrastructure").setValue(true);
    ua.getPropertyOrThrow("supplyRange").setValue(range);
    return type;
  }

  private void own(final Territory t, final GamePlayer player) {
    gameData.performChange(ChangeFactory.changeOwner(t, player));
  }

  private Unit place(final UnitType type, final Territory where, final Territory facing) {
    final Unit unit = type.create(british);
    where.getUnitCollection().add(unit);
    gameData.performChange(
        ChangeFactory.unitPropertyChange(unit, List.of(facing), Unit.PropertyName.SEA_FACING));
    return unit;
  }

  private static void link(final String option, final Territory a, final Territory b) {
    for (final Territory[] pair : List.of(new Territory[] {a, b}, new Territory[] {b, a})) {
      final TerritoryAttachment ta = TerritoryAttachment.get(pair[0]).orElseThrow();
      final Set<Territory> joined =
          new HashSet<>(option.equals("railroads") ? ta.getRailroads() : ta.getRivers());
      joined.add(pair[1]);
      if (option.equals("railroads")) {
        ta.setRailroadsForTesting(joined);
      } else {
        ta.setRiversForTesting(joined);
      }
    }
  }

  private SupplyPaths.Supply supply() {
    return SupplyPaths.of(gameData, british);
  }

  @Test
  void byLandAlongRailroadsAndRiversHeldSinceTheStartOfTheTurn() throws Exception {
    british.getPlayerAttachment().getPropertyOrThrow("homeCountry").setValue("Anglo Sudan Egypt");
    link("railroads", egypt, kenya);
    link("rivers", kenya, southAfrica);
    link("railroads", egypt, congo);
    assertThat(supply().land()).contains(egypt, kenya, southAfrica).doesNotContain(congo);
    assertThat(supply().land()).as("no railroad to Libya").doesNotContain(libya);

    gameData.getBattleDelegate().getBattleTracker().addToConquered(kenya);
    assertThat(supply().land())
        .as("Kenya taken this turn")
        .contains(egypt)
        .doesNotContain(kenya, southAfrica);
  }

  @Test
  void bySeaWithinRangeRefreshedAtFacilitiesThenByLandAgain() {
    place(majorPort, uk, northSea);
    final Unit landing = place(minorPort, southAfrica, southAfricaSeaZone);
    link("railroads", southAfrica, kenya);
    // North Sea (free), West Spain 1, West Africa 2, Congo 3, Angola 4: South Africa's sea zone is
    // 5
    assertThat(supply().sea())
        .contains(northSea, westSpainSeaZone, angolaSeaZone)
        .doesNotContain(southAfricaSeaZone);
    assertThat(supply().land()).containsExactly(uk);

    final Unit refresh = place(minorPort, frenchWestAfrica, westAfricaSea);
    assertThat(supply().sea())
        .as("a minor facility refreshes to 2")
        .doesNotContain(southAfricaSeaZone);
    frenchWestAfrica.getUnitCollection().remove(refresh);
    place(majorPort, frenchWestAfrica, westAfricaSea);
    assertThat(supply().sea()).as("a major one to 4").contains(southAfricaSeaZone);
    assertThat(supply().land())
        .as("landed, then by rail")
        .contains(uk, frenchWestAfrica, southAfrica, kenya);

    landing.setUnitDamage(1);
    assertThat(supply().land()).as("a damaged facility").doesNotContain(southAfrica);
  }

  @Test
  void threeEnemySurfaceWarshipsBlockade() {
    battleship.getUnitAttachment().setIsSurfaceWarship(true);
    place(majorPort, uk, northSea);
    final List<Unit> german = battleship.create(3, germans);
    westSpainSeaZone.getUnitCollection().addAll(german.subList(0, 2));
    assertThat(SupplyPaths.isBlockaded(gameData, westSpainSeaZone, british)).isFalse();
    westSpainSeaZone.getUnitCollection().add(german.get(2));
    assertThat(SupplyPaths.isBlockaded(gameData, westSpainSeaZone, british))
        .as("at war: %s", gameData.getRelationshipTracker().isAtWar(germans, british))
        .isTrue();
    assertThat(supply().sea()).doesNotContain(westSpainSeaZone);
    assertThat(supply().blockaded()).contains(westSpainSeaZone);

    westSpainSeaZone.getUnitCollection().add(battleship.create(british));
    assertThat(SupplyPaths.isBlockaded(gameData, westSpainSeaZone, british))
        .as("an enemy surface warship breaks it")
        .isFalse();

    northSea.getUnitCollection().addAll(battleship.create(3, germans));
    assertThat(supply().sea()).as("the port's only sea zone blockaded").isEmpty();
  }
}
