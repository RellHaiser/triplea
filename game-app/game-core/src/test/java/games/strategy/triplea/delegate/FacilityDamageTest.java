package games.strategy.triplea.delegate;

import static games.strategy.triplea.delegate.MockDelegateBridge.newDelegateBridge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import games.strategy.engine.data.NamedAttachable;
import games.strategy.engine.data.RepairFrontier;
import games.strategy.engine.data.RepairRule;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.Constants;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.ai.pro.util.ProFacilityRepairUtils;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.triplea.java.collections.IntegerMap;

/**
 * Damaged and captured factories (e.g. Global War 1936 rule 13.2.1): a factory "useless if damaged"
 * produces nothing, others produce 1 less per damage point; factories in one territory produce
 * together; a factory repaired this turn produces at its start-of-turn capacity; a captured factory
 * changes type and changes back for its original owner. West Canada's factory stands in.
 */
class FacilityDamageTest extends AbstractDelegateTestCase {
  private Unit westCanadaFactory;
  private RepairRule repairFactory;

  @BeforeEach
  void setupFactories() throws Exception {
    gameData
        .getProperties()
        .set(Constants.DAMAGE_FROM_BOMBING_DONE_TO_UNITS_INSTEAD_OF_TERRITORIES, true);
    damageable(factory, 3, 10, 10);
    westCanadaFactory = westCanada.getMatches(Matches.unitIsOfType(factory)).get(0);
    repairFactory =
        new RepairRule(
            "repairFactory",
            gameData,
            new IntegerMap<>(Map.<NamedAttachable, Integer>of(factory, 1)),
            new IntegerMap<>(Map.<Resource, Integer>of(pus, 1)));
    british.setRepairFrontier(new RepairFrontier("repair", gameData, List.of(repairFactory)));
  }

  private static void damageable(
      final UnitType type, final int capacity, final int maxDamage, final int maxOperational)
      throws Exception {
    final UnitAttachment ua = type.getUnitAttachment();
    ua.getPropertyOrThrow("canProduceXUnits").setValue(capacity);
    ua.getPropertyOrThrow("canBeDamaged").setValue(true);
    ua.getPropertyOrThrow("maxDamage").setValue(maxDamage);
    ua.getPropertyOrThrow("maxOperationalDamage").setValue(maxOperational);
  }

  private void damage(final Unit unit, final Territory t, final int damage) {
    gameData.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(unit, damage)), List.of(t)));
  }

  private int production(final Territory t) {
    return UnitUtils.getProductionPotentialOfTerritory(t.getUnits(), t, british, true, true);
  }

  @Test
  void aFactoryProducesOneLessPerDamagePoint() {
    assertThat(production(westCanada)).isEqualTo(3);
    damage(westCanadaFactory, westCanada, 2);
    assertThat(production(westCanada)).isEqualTo(1);
    damage(westCanadaFactory, westCanada, 5);
    assertThat(production(westCanada)).isZero();
  }

  @Test
  void aFactoryUselessIfDamagedProducesNothing() throws Exception {
    factory.getUnitAttachment().getPropertyOrThrow("maxOperationalDamage").setValue(0);
    assertThat(production(westCanada)).isEqualTo(3);
    damage(westCanadaFactory, westCanada, 1);
    assertThat(production(westCanada)).isZero();
  }

  @Test
  void factoriesInOneTerritoryProduceTogether() {
    westCanada.getUnitCollection().addAll(factory.create(1, british));
    assertThat(production(westCanada)).as("the biggest factory").isEqualTo(3);
    gameData.getProperties().set(Constants.SUM_FACTORY_PRODUCTION, true);
    assertThat(production(westCanada)).isEqualTo(6);
    damage(westCanadaFactory, westCanada, 2);
    assertThat(production(westCanada)).isEqualTo(4);
  }

  @Test
  void aRepairRaisesProductionFromTheNextTurn() {
    gameData.getProperties().set(Constants.PRODUCTION_FIXED_AT_START_OF_TURN, true);
    damage(westCanadaFactory, westCanada, 2);
    final PurchaseDelegate purchase = purchaseDelegate();
    final int pusBefore = british.getResources().getQuantity(pus);
    assertThat(
            purchase.purchaseRepair(
                Map.of(westCanadaFactory, IntegerMap.of(Map.of(repairFactory, 2)))))
        .isNull();
    assertThat(british.getResources().getQuantity(pus)).isEqualTo(pusBefore - 2);
    assertThat(westCanadaFactory.getUnitDamage()).isZero();
    assertThat(production(westCanada)).as("this turn").isEqualTo(1);
    // a second repair this turn keeps the start-of-turn limit
    damage(westCanadaFactory, westCanada, 1);
    purchase.purchaseRepair(Map.of(westCanadaFactory, IntegerMap.of(Map.of(repairFactory, 1))));
    assertThat(westCanadaFactory.getProductionLimit()).isEqualTo(1);
    purchase.end();
    purchaseDelegate();
    assertThat(production(westCanada)).as("next turn").isEqualTo(3);
    assertThat(westCanadaFactory.getProductionLimit()).isEqualTo(-1);
  }

  @Test
  void withoutThePropertyARepairCountsAtOnce() {
    damage(westCanadaFactory, westCanada, 2);
    purchaseDelegate()
        .purchaseRepair(Map.of(westCanadaFactory, IntegerMap.of(Map.of(repairFactory, 2))));
    assertThat(production(westCanada)).isEqualTo(3);
  }

  private PurchaseDelegate purchaseDelegate() {
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(newDelegateBridge(british));
    purchase.start();
    return purchase;
  }

  @Test
  void aCapturedFactoryChangesTypeAndRevertsForItsOriginalOwner() throws Exception {
    gameData.getProperties().set(Constants.UNITS_CAN_BE_CHANGED_ON_CAPTURE, true);
    final UnitType minor = gameData.getUnitTypeList().getUnitTypeOrThrow("factory2");
    damageable(minor, 1, 10, 0);
    factory
        .getUnitAttachment()
        .getPropertyOrThrow("whenCapturedChangesInto")
        .setValue("any:any:true:factory2:1");
    minor
        .getUnitAttachment()
        .getPropertyOrThrow("whenCapturedChangesInto")
        .setValue("any:original:true:factory:1");
    gameData.performChange(OriginalOwnerTracker.addOriginalOwnerChange(westCanadaFactory, british));
    damage(westCanadaFactory, westCanada, 4);

    BattleTracker.captureOrDestroyUnits(
        westCanada, germans, germans, newDelegateBridge(germans), null);
    final Unit captured = westCanada.getMatches(Matches.unitCanProduceUnits()).get(0);
    assertThat(captured.getType()).isEqualTo(minor);
    assertThat(captured.getOwner()).isEqualTo(germans);
    assertThat(captured.getUnitDamage()).as("in its current state of damage").isEqualTo(4);
    assertThat(captured.getOriginalOwner()).isEqualTo(british);

    // taken by a third nation it stays a minor factory
    BattleTracker.captureOrDestroyUnits(
        westCanada, russians, russians, newDelegateBridge(russians), null);
    final Unit again = westCanada.getMatches(Matches.unitCanProduceUnits()).get(0);
    assertThat(again.getType()).isEqualTo(minor);
    assertThat(again.getOwner()).isEqualTo(russians);

    // its original owner gets the original factory back, still damaged (taken from Germany:
    // Russia is Britain's ally)
    BattleTracker.captureOrDestroyUnits(
        westCanada, germans, germans, newDelegateBridge(germans), null);
    assertThat(westCanada.getMatches(Matches.unitCanProduceUnits()).get(0).getType())
        .isEqualTo(minor);
    BattleTracker.captureOrDestroyUnits(
        westCanada, british, british, newDelegateBridge(british), null);
    final Unit back = westCanada.getMatches(Matches.unitCanProduceUnits()).get(0);
    assertThat(back.getType()).isEqualTo(factory);
    assertThat(back.getOwner()).isEqualTo(british);
    assertThat(back.getUnitDamage()).isEqualTo(4);
  }

  @Test
  void theAiRepairsWhereProductionComesBack() {
    gameData.getProperties().set(Constants.PRODUCTION_FIXED_AT_START_OF_TURN, true);
    // West Canada's factory produces 1 of its 3 and the United Kingdom's none: a full repair gives
    // back 2 for 2 PUs in West Canada and 3 for 10 in the UK
    final Unit ukFactory = uk.getMatches(Matches.unitIsOfType(factory)).get(0);
    damage(westCanadaFactory, westCanada, 2);
    damage(ukFactory, uk, 10);
    final List<ProFacilityRepairUtils.Repair> plan =
        ProFacilityRepairUtils.plan(gameData, british, 30);
    assertThat(plan)
        .extracting(ProFacilityRepairUtils.Repair::unit, ProFacilityRepairUtils.Repair::points)
        .containsExactly(tuple(westCanadaFactory, 2), tuple(ukFactory, 10));
    // at most half the PUs on factories: with 10, 3 left after West Canada would give the UK
    // nothing back, so it is not repaired
    assertThat(ProFacilityRepairUtils.plan(gameData, british, 10))
        .extracting(ProFacilityRepairUtils.Repair::unit)
        .containsExactly(westCanadaFactory);
  }
}
