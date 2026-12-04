package games.strategy.triplea.delegate;

import static games.strategy.triplea.Constants.UNIT_ATTACHMENT_NAME;
import static games.strategy.triplea.delegate.MockDelegateBridge.newDelegateBridge;
import static org.assertj.core.api.Assertions.assertThat;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.Constants;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.ai.pro.util.ProMatches;
import games.strategy.triplea.attachments.UnitAttachment;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.triplea.java.collections.IntegerMap;

/**
 * Repairs limited by repair slots (e.g. Global War 1936 rules 8.6, 12.2): a dockyard in the United
 * Kingdom repairs damaged battleships in the North Sea that stayed there all turn.
 */
class ShipRepairsTest extends AbstractDelegateTestCase {
  private UnitType dockyard;
  private Unit yard;

  @BeforeEach
  void setupDockyard() throws Exception {
    dockyard = new UnitType("dockyard", gameData);
    final UnitAttachment ua = new UnitAttachment(UNIT_ATTACHMENT_NAME, dockyard, gameData);
    dockyard.addAttachment(UNIT_ATTACHMENT_NAME, ua);
    gameData.getUnitTypeList().addUnitType(dockyard);
    ua.getPropertyOrThrow("isInfrastructure").setValue(true);
    ua.getPropertyOrThrow("repairsUnits").setValue("2:battleship");
    ua.getPropertyOrThrow("repairSlots").setValue(1);
    ua.getPropertyOrThrow("canBeDamaged").setValue(true);
    ua.getPropertyOrThrow("maxDamage").setValue(2);
    battleship.getUnitAttachment().getPropertyOrThrow("hitPoints").setValue(3);
    northSea.getUnitCollection().removeAll(northSea.getUnits());
    yard = dockyard.create(british);
    uk.getUnitCollection().add(yard);
  }

  private Unit damagedBattleship(final int hits) {
    final Unit ship = battleship.create(british);
    northSea.getUnitCollection().add(ship);
    gameData.performChange(ChangeFactory.unitsHit(IntegerMap.of(Map.of(ship, hits)), List.of()));
    return ship;
  }

  private void repair() {
    ShipRepairs.repair(newDelegateBridge(british), british);
  }

  @Test
  void aShipThatStayedIsRepairedUpToTheSlots() throws Exception {
    final Unit ship = damagedBattleship(2);
    repair();
    assertThat(ship.getHits()).as("one slot").isEqualTo(1);
    dockyard.getUnitAttachment().getPropertyOrThrow("repairSlots").setValue(5);
    gameData.performChange(ChangeFactory.unitsHit(IntegerMap.of(Map.of(ship, 2)), List.of()));
    repair();
    assertThat(ship.getHits()).as("two hits at most a turn").isZero();
  }

  @Test
  void theSlotsAreShared() {
    final Unit first = damagedBattleship(2);
    final Unit second = damagedBattleship(1);
    repair();
    assertThat(first.getHits() + second.getHits()).isEqualTo(2);
    assertThat(first.getHits()).as("the most damaged first").isEqualTo(1);
  }

  @Test
  void aShipThatMovedOrFoughtIsNotRepaired() {
    final Unit moved = damagedBattleship(1);
    final Unit fought = damagedBattleship(1);
    gameData.performChange(
        ChangeFactory.unitPropertyChange(moved, BigDecimal.ONE, Unit.PropertyName.ALREADY_MOVED));
    gameData.performChange(
        ChangeFactory.unitPropertyChange(fought, true, Unit.PropertyName.WAS_IN_COMBAT));
    repair();
    assertThat(moved.getHits()).isEqualTo(1);
    assertThat(fought.getHits()).isEqualTo(1);
  }

  @Test
  void aDamagedDockyardRepairsNothing() {
    final Unit ship = damagedBattleship(1);
    gameData.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(yard, 1)), List.of(uk)));
    repair();
    assertThat(ship.getHits()).isEqualTo(1);
  }

  @Test
  void onlyTheListedTypesAndTheOwnersShips() {
    final Unit enemy = battleship.create(germans);
    northSea.getUnitCollection().add(enemy);
    gameData.performChange(ChangeFactory.unitsHit(IntegerMap.of(Map.of(enemy, 1)), List.of()));
    repair();
    assertThat(enemy.getHits()).isEqualTo(1);
    assertThat(ShipRepairs.plan(gameData, british, ShipRepairs.unitStayedThisTurn())).isEmpty();
  }

  @Test
  void aYardRepairsOnlyInTheSeaZonesItFaces() {
    final Unit ship = damagedBattleship(1);
    final Territory other =
        gameData.getMap().getTerritories().stream()
            .filter(t -> t.isWater() && !t.equals(northSea))
            .findFirst()
            .orElseThrow();
    gameData.performChange(
        ChangeFactory.unitPropertyChange(yard, List.of(other), Unit.PropertyName.SEA_FACING));
    repair();
    assertThat(ship.getHits()).as("facing another sea zone").isEqualTo(1);
    gameData.performChange(
        ChangeFactory.unitPropertyChange(
            yard, List.of(other, northSea), Unit.PropertyName.SEA_FACING));
    repair();
    assertThat(ship.getHits()).as("facing both").isZero();
    assertThat(BorderDefenses.describe(yard, uk)).isPresent();
  }

  @Test
  void aYardKeepsItsSeaZonesWhenItChangesType() {
    gameData.performChange(
        ChangeFactory.unitPropertyChange(yard, List.of(northSea), Unit.PropertyName.SEA_FACING));
    final Unit replacement = dockyard.create(british);
    gameData.performChange(
        UnitUtils.translateAttributesToOtherUnits(yard, List.of(replacement), uk));
    assertThat(replacement.getSeaFacing()).containsExactly(northSea);
  }

  @Test
  void theUsualRepairsLeaveSlotFacilitiesAlone() {
    gameData.getProperties().set(Constants.TWO_HITPOINT_UNITS_REQUIRE_REPAIR_FACILITIES, true);
    final Unit ship = damagedBattleship(1);
    MoveDelegate.repairMultipleHitPointUnits(newDelegateBridge(british), british);
    assertThat(ship.getHits()).isEqualTo(1);
  }

  @Test
  void theAiKeepsAShipToBeRepairedWhereItIs() {
    final Unit ship = damagedBattleship(1);
    final Unit undamaged = battleship.create(british);
    northSea.getUnitCollection().add(undamaged);
    assertThat(ShipRepairs.heldForRepair(gameData, british)).containsExactly(ship);
    assertThat(ProMatches.unitCanBeMovedAndIsOwned(british).test(ship)).isFalse();
    assertThat(ProMatches.unitCanBeMovedAndIsOwned(british).test(undamaged)).isTrue();
  }

  @Test
  void shipsAreRepairedAtTheEndOfTheNonCombatMove() {
    final Unit ship = damagedBattleship(1);
    final MoveDelegate move = new MoveDelegate();
    move.initialize("MoveDelegate", "MoveDelegate");
    move.setDelegateBridgeAndPlayer(newDelegateBridge(british));
    MockDelegateBridge.advanceToStep(move.getBridge(), "britishNonCombatMove");
    move.start();
    assertThat(ship.getHits()).isEqualTo(1);
    move.end();
    assertThat(ship.getHits()).isZero();
  }
}
