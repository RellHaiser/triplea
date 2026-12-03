package games.strategy.triplea.delegate;

import static games.strategy.triplea.Constants.UNIT_ATTACHMENT_NAME;
import static games.strategy.triplea.delegate.MockDelegateBridge.newDelegateBridge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import games.strategy.engine.data.NamedAttachable;
import games.strategy.engine.data.ProductionFrontier;
import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.ai.pro.data.ProPurchaseOption;
import games.strategy.triplea.ai.pro.data.ProPurchaseOptionMap;
import games.strategy.triplea.ai.pro.util.ProBuildStageUtils;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.triplea.java.collections.IntegerMap;

/**
 * Units built over several turns (e.g. Global War 1936 rule 8.3): a battleship bought at stage 3 of
 * the build queue and a factory under construction on the map, each paid one stage a turn.
 */
class BuildStagesTest extends AbstractDelegateTestCase {
  private UnitType battleship3;
  private UnitType battleship2;
  private UnitType factory3;
  private UnitType factory2;
  private ProductionRule buyBattleship;
  private ProductionRule advanceBattleship3;
  private ProductionRule advanceBattleship2;
  private ProductionRule advanceFactory3;
  private ProductionRule advanceFactory2;

  @BeforeEach
  void setupStages() throws Exception {
    battleship3 = bare("battleship_queue3");
    battleship2 = bare("battleship_queue2");
    factory3 = bare("factory_queue3");
    factory2 = bare("factory_queue2");
    link(battleship3, "battleship_queue2", null, -1, false);
    link(battleship2, "battleship", "battleship_queue3", -1, false);
    link(factory3, "factory_queue2", null, 3, true);
    link(factory2, "factory", "factory_queue3", 3, true);
    for (final UnitType t : List.of(factory3, factory2)) {
      t.getUnitAttachment().getPropertyOrThrow("canBeDamaged").setValue(true);
    }
    factory3.getUnitAttachment().getPropertyOrThrow("maxDamage").setValue(3);
    factory2.getUnitAttachment().getPropertyOrThrow("maxDamage").setValue(6);
    buyBattleship = rule("buyBattleship", battleship3);
    advanceBattleship3 = rule("advance3", token("advance_battleship_queue3", "battleship_queue3"));
    advanceBattleship2 = rule("advance2", token("advance_battleship_queue2", "battleship_queue2"));
    advanceFactory3 = rule("advanceF3", token("advance_factory_queue3", "factory_queue3"));
    advanceFactory2 = rule("advanceF2", token("advance_factory_queue2", "factory_queue2"));
    british.getResources().addResource(pus, 100);
  }

  private UnitType bare(final String name) {
    final UnitType type = new UnitType(name, gameData);
    type.addAttachment(
        UNIT_ATTACHMENT_NAME, new UnitAttachment(UNIT_ATTACHMENT_NAME, type, gameData));
    gameData.getUnitTypeList().addUnitType(type);
    return type;
  }

  private static void link(
      final UnitType type,
      final String next,
      final String previous,
      final int perStage,
      final boolean infrastructure)
      throws Exception {
    final UnitAttachment ua = type.getUnitAttachment();
    ua.getPropertyOrThrow("nextBuildStage").setValue(next);
    if (previous != null) {
      ua.getPropertyOrThrow("previousBuildStage").setValue(previous);
    }
    ua.getPropertyOrThrow("damagePerBuildStage").setValue(perStage);
    ua.getPropertyOrThrow("isInfrastructure").setValue(infrastructure);
    if (!infrastructure) {
      ua.getPropertyOrThrow("isSea").setValue(true);
    }
  }

  private UnitType token(final String name, final String stage) throws Exception {
    final UnitType type = new UnitType(name, gameData);
    final UnitAttachment ua = new UnitAttachment(UNIT_ATTACHMENT_NAME, type, gameData);
    type.addAttachment(UNIT_ATTACHMENT_NAME, ua);
    gameData.getUnitTypeList().addUnitType(type);
    ua.getPropertyOrThrow("buildStageAdvance").setValue(stage);
    return type;
  }

  private ProductionRule rule(final String name, final UnitType result) {
    return new ProductionRule(
        name,
        gameData,
        new IntegerMap<>(Map.<NamedAttachable, Integer>of(result, 1)),
        new IntegerMap<>(Map.<Resource, Integer>of(pus, 6)));
  }

  private PurchaseDelegate purchaseDelegate() {
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(newDelegateBridge(british));
    purchase.start();
    return purchase;
  }

  private static IntegerMap<ProductionRule> buy(final ProductionRule rule, final int quantity) {
    return IntegerMap.of(Map.of(rule, quantity));
  }

  private int inHand(final UnitType type) {
    return british.getUnitCollection().countMatches(Matches.unitIsOfType(type));
  }

  private static int count(final Territory t, final UnitType type) {
    return t.getUnitCollection().countMatches(Matches.unitIsOfType(type));
  }

  private void damage(final Unit unit, final Territory t, final int damage) {
    gameData.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(unit, damage)), List.of(t)));
  }

  @Test
  void aBattleshipIsPaidOneStageATurn() {
    final int battleshipsBefore = inHand(battleship);
    final int pusBefore = british.getResources().getQuantity(pus);
    PurchaseDelegate purchase = purchaseDelegate();
    assertThat(purchase.purchase(buy(buyBattleship, 1))).isNull();
    assertThat(inHand(battleship3)).isEqualTo(1);
    assertThat(british.getResources().getQuantity(pus)).isEqualTo(pusBefore - 6);
    // not paid again the turn it was started
    assertThat(purchase.purchase(buy(advanceBattleship3, 1))).isNotNull();
    purchase.end();

    purchase = purchaseDelegate();
    assertThat(purchase.purchase(buy(advanceBattleship3, 1))).isNull();
    assertThat(inHand(battleship3)).isZero();
    assertThat(inHand(battleship2)).isEqualTo(1);
    assertThat(purchase.purchase(buy(advanceBattleship2, 1))).as("once a turn").isNotNull();
    assertThat(inHand((UnitType) advanceBattleship3.getResults().keySet().iterator().next()))
        .as("the payment is never held")
        .isZero();
    purchase.end();

    purchase = purchaseDelegate();
    assertThat(purchase.purchase(buy(advanceBattleship2, 1))).isNull();
    assertThat(inHand(battleship2)).isZero();
    assertThat(inHand(battleship)).isEqualTo(battleshipsBefore + 1);
    assertThat(british.getResources().getQuantity(pus)).isEqualTo(pusBefore - 18);
  }

  @Test
  void noMorePaymentsThanUnitsUnderConstruction() {
    british.getUnitCollection().addAll(battleship3.create(1, british));
    assertThat(purchaseDelegate().purchase(buy(advanceBattleship3, 2))).isNotNull();
    assertThat(purchaseDelegate().purchase(buy(advanceBattleship2, 1))).isNotNull();
  }

  @Test
  void aShipUnderConstructionIsNotPlaced() {
    final List<Unit> queued = battleship2.create(1, british);
    british.getUnitCollection().addAll(queued);
    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place");
    place.setDelegateBridgeAndPlayer(newDelegateBridge(british));
    place.start();
    gameData.addDelegate(place);
    assertThat(place.getPlaceableUnits(queued, northSea).getUnits()).isEmpty();
    assertError(place.placeUnits(queued, northSea));
    assertThat(inHand(battleship2)).isEqualTo(1);
    // a finished battleship is
    final List<Unit> finished = battleship.create(1, british);
    british.getUnitCollection().addAll(finished);
    assertValid(place.placeUnits(finished, northSea));
  }

  @Test
  void aFactoryUnderConstructionIsPaidWhereItStandsAndProducesNothingThisTurn() {
    westCanada.getUnitCollection().addAll(factory2.create(1, british));
    final int factoriesBefore = count(westCanada, factory);
    assertThat(purchaseDelegate().purchase(buy(advanceFactory2, 1))).isNull();
    assertThat(count(westCanada, factory2)).isZero();
    assertThat(count(westCanada, factory)).isEqualTo(factoriesBefore + 1);
    assertThat(
            westCanada.getMatches(Matches.unitIsOfType(factory)).stream()
                .filter(u -> u.getProductionLimit() == 0)
                .count())
        .isEqualTo(1);
  }

  @Test
  void aDamagedFactoryUnderConstructionIsNotPaid() {
    westCanada.getUnitCollection().addAll(factory3.create(1, british));
    damage(westCanada.getMatches(Matches.unitIsOfType(factory3)).get(0), westCanada, 1);
    assertThat(purchaseDelegate().purchase(buy(advanceFactory3, 1))).isNotNull();
  }

  @Test
  void bombingPushesAFactoryUnderConstructionBack() {
    // rule 8.3.2: at stage 2 with 5 damage it goes back to stage 3 with 2 damage
    westCanada.getUnitCollection().addAll(factory2.create(1, british));
    final Unit unit = westCanada.getMatches(Matches.unitIsOfType(factory2)).get(0);
    damage(unit, westCanada, 5);
    BuildStages.pushBack(newDelegateBridge(british), List.of(unit), westCanada);
    assertThat(count(westCanada, factory2)).isZero();
    final Unit back = westCanada.getMatches(Matches.unitIsOfType(factory3)).get(0);
    assertThat(back.getUnitDamage()).isEqualTo(2);
    assertThat(back.getOwner()).isEqualTo(british);
  }

  @Test
  void bombingRemovesAFactoryPushedPastItsFirstStage() {
    // "had it suffered 6 in damage, it would have been removed from the build queue"
    westCanada.getUnitCollection().addAll(factory2.create(1, british));
    final Unit unit = westCanada.getMatches(Matches.unitIsOfType(factory2)).get(0);
    damage(unit, westCanada, 6);
    BuildStages.pushBack(newDelegateBridge(british), List.of(unit), westCanada);
    assertThat(count(westCanada, factory2)).isZero();
    assertThat(count(westCanada, factory3)).isZero();
  }

  @Test
  void lessThanAStagesDamageStays() {
    westCanada.getUnitCollection().addAll(factory2.create(1, british));
    final Unit unit = westCanada.getMatches(Matches.unitIsOfType(factory2)).get(0);
    damage(unit, westCanada, 2);
    BuildStages.pushBack(newDelegateBridge(british), List.of(unit), westCanada);
    assertThat(westCanada.getUnits()).contains(unit);
    assertThat(unit.getUnitDamage()).isEqualTo(2);
  }

  @Test
  void paymentsLeftCountsTheStages() {
    assertThat(BuildStages.paymentsLeft(battleship3)).isEqualTo(2);
    assertThat(BuildStages.paymentsLeft(battleship2)).isEqualTo(1);
    assertThat(BuildStages.paymentsLeft(battleship)).isZero();
    assertThat(battleship3.getUnitAttachment().getFinishedType(battleship3)).isEqualTo(battleship);
  }

  @Test
  void theAiPaysWhatIsNearestCompletionFirstAndStartsACapitalShip() {
    british.setProductionFrontier(
        new ProductionFrontier(
            "stages",
            gameData,
            List.of(
                buyBattleship,
                advanceBattleship3,
                advanceBattleship2,
                advanceFactory3,
                advanceFactory2)));
    british.getUnitCollection().addAll(battleship3.create(1, british));
    british.getUnitCollection().addAll(battleship2.create(2, british));
    final ProPurchaseOptionMap options = new ProPurchaseOptionMap(british, gameData);
    assertThat(options.getStagePaymentOptions()).hasSize(4);
    assertThat(options.getBuildStageStartOptions())
        .extracting(ProPurchaseOption::getUnitType)
        .containsExactly(battleship3);
    assertThat(options.getAllOptions())
        .as("kept out of the other lists")
        .extracting(ProPurchaseOption::getUnitType)
        .doesNotContain(battleship3);

    assertThat(ProBuildStageUtils.payments(gameData, british, options.getStagePaymentOptions()))
        .extracting(ProBuildStageUtils.Payment::stage, ProBuildStageUtils.Payment::count)
        .containsExactly(tuple(battleship2, 2), tuple(battleship3, 1));
    assertThat(
            ProBuildStageUtils.capitalShipToStart(
                options.getBuildStageStartOptions(), options.getStagePaymentOptions(), british))
        .map(ProPurchaseOption::getUnitType)
        .contains(battleship3);
  }
}
