package games.strategy.triplea.delegate;

import static games.strategy.triplea.delegate.MockDelegateBridge.newDelegateBridge;
import static games.strategy.triplea.delegate.remote.IAbstractPlaceDelegate.BidMode.NOT_BID;
import static org.assertj.core.api.Assertions.assertThat;

import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.data.PlaceableUnits;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.triplea.java.collections.IntegerMap;

/**
 * Purchase and placement caps (e.g. Global War 1936 rule 12.1): units bought at most so many per
 * turn, units placed without a factory and their limits per territory, and Home Country placement.
 * Infantry stand in for militia here.
 */
class PlacementLimitsTest extends AbstractDelegateTestCase {
  private AbstractPlaceDelegate delegate;
  private UnitAttachment militia;

  @BeforeEach
  void setupDelegate() throws Exception {
    delegate = new PlaceDelegate();
    delegate.initialize("place");
    delegate.setDelegateBridgeAndPlayer(newDelegateBridge(british));
    delegate.start();
    gameData.addDelegate(delegate);
    militia =
        infantry
            .getUnitAttachment()
            .setPlacedWithoutFactory(true)
            .setMaxPlacedPerTurnPerTerritory("IPP:1");
  }

  @Test
  void placedWithoutAFactoryUpToTheTerritorysProduction() {
    // Egypt has no factory and produces 2
    assertValid(delegate.placeUnits(create(british, infantry, 2), egypt, NOT_BID));
    assertError(delegate.placeUnits(create(british, infantry, 1), egypt, NOT_BID));
    assertThat(egypt.getUnitCollection().countMatches(Matches.unitIsOfType(infantry))).isEqualTo(2);
  }

  @Test
  void otherUnitsStillNeedAFactory() {
    assertError(delegate.placeUnits(create(british, fighter, 1), egypt, NOT_BID));
    final PlaceableUnits placeable =
        delegate.getPlaceableUnits(
            concat(create(british, infantry, 3), create(british, fighter, 1)), egypt);
    assertThat(placeable.getUnits()).hasSize(2).allMatch(Matches.unitIsOfType(infantry));
    assertThat(placeable.getMaxUnits()).isEqualTo(2);
  }

  @Test
  void theyUseNoFactoryCapacity() throws Exception {
    // West Canada's factory places 2 units; infantry come on top
    militia.setMaxPlacedPerTurnPerTerritory("5");
    final List<Unit> units = concat(create(british, infantry, 3), create(british, fighter, 2));
    assertThat(delegate.getPlaceableUnits(units, westCanada).getMaxUnits()).isEqualTo(5);
    assertValid(delegate.placeUnits(units, westCanada, NOT_BID));
    assertError(delegate.placeUnits(create(british, fighter, 1), westCanada, NOT_BID));
  }

  @Test
  void fewerInTerritoriesNotOriginallyOwned() throws Exception {
    militia.setMaxPlacedPerTurnNotOriginal(1);
    TerritoryAttachment.get(egypt)
        .orElseThrow()
        .getPropertyOrThrow("originalOwner")
        .setValue(british);
    assertValid(delegate.canUnitsBePlaced(egypt, create(british, infantry, 2), british));
    TerritoryAttachment.get(egypt)
        .orElseThrow()
        .getPropertyOrThrow("originalOwner")
        .setValue(germans);
    assertError(delegate.canUnitsBePlaced(egypt, create(british, infantry, 2), british));
    assertValid(delegate.canUnitsBePlaced(egypt, create(british, infantry, 1), british));
  }

  @Test
  void homeCountry() throws Exception {
    british.getPlayerAttachment().getPropertyOrThrow("homeCountry").setValue("United Kingdom");
    militia.setHomeCountryPlacement("outside");
    assertError(delegate.canUnitsBePlaced(uk, create(british, infantry, 1), british));
    assertValid(delegate.canUnitsBePlaced(egypt, create(british, infantry, 1), british));
    // also for units built at factories
    fighter.getUnitAttachment().setHomeCountryPlacement("inside");
    assertValid(delegate.canUnitsBePlaced(uk, create(british, fighter, 1), british));
    assertError(delegate.canUnitsBePlaced(westCanada, create(british, fighter, 1), british));
  }

  @Test
  void limitOutsideHomeCountry() throws Exception {
    british.getPlayerAttachment().getPropertyOrThrow("homeCountry").setValue("United Kingdom");
    militia.setMaxPlacedPerTurnPerTerritory("10").setMaxOutsideHomeCountry("IPP:1");
    egypt.getUnitCollection().addAll(infantry.create(1, british));
    // Egypt holds at most 2, one there already
    assertError(delegate.canUnitsBePlaced(egypt, create(british, infantry, 2), british));
    assertValid(delegate.canUnitsBePlaced(egypt, create(british, infantry, 1), british));
    // no limit in Home Country
    assertValid(delegate.canUnitsBePlaced(uk, create(british, infantry, 10), british));
    // only for the players listed
    militia.getPropertyOrThrow("maxOutsideHomeCountryPlayers").setValue("Germans");
    assertValid(delegate.canUnitsBePlaced(egypt, create(british, infantry, 2), british));
  }

  @Test
  void notInTerritoriesConqueredThisTurnOrNotOwned() {
    assertThat(PlacementLimits.factorylessCapacity(infantry, egypt, british, List.of(), true))
        .isEqualTo(2);
    assertThat(PlacementLimits.factorylessCapacity(infantry, egypt, british, List.of(), false))
        .isZero();
    assertError(delegate.canUnitsBePlaced(germany, create(british, infantry, 1), british));
  }

  @Test
  void badLimitsAreRejected() {
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> militia.setMaxPlacedPerTurnPerTerritory("IPP+1"))
        .isInstanceOf(games.strategy.engine.data.gameparser.GameParseException.class);
  }

  @Test
  void purchaseLimitPerTurn() {
    infantry.getUnitAttachment().setMaxBuiltPerTurn(2);
    british.getResources().addResource(pus, 100);
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(newDelegateBridge(british));
    purchase.start();
    final ProductionRule buyInfantry =
        gameData.getProductionRuleList().getProductionRule("buyInfantry");
    assertThat(purchase.purchase(IntegerMap.of(Map.of(buyInfantry, 3)))).contains("per turn");
    assertThat(purchase.purchase(IntegerMap.of(Map.of(buyInfantry, 1)))).isNull();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(buyInfantry, 1)))).isNull();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(buyInfantry, 1))))
        .contains("2 bought already");
    // a new turn
    purchase.end();
    purchase.start();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(buyInfantry, 2)))).isNull();
  }

  private static List<Unit> concat(final List<Unit> a, final List<Unit> b) {
    final List<Unit> all = new ArrayList<>(a);
    all.addAll(b);
    return all;
  }
}
