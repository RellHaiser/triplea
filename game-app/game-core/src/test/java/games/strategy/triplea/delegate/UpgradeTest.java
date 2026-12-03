package games.strategy.triplea.delegate;

import static games.strategy.triplea.Constants.UNIT_ATTACHMENT_NAME;
import static games.strategy.triplea.delegate.MockDelegateBridge.advanceToStep;
import static games.strategy.triplea.delegate.MockDelegateBridge.newDelegateBridge;
import static org.assertj.core.api.Assertions.assertThat;

import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.Constants;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.triplea.java.collections.IntegerMap;

/**
 * Upgrades (e.g. Global War 1936 rules 8.4 and 12.3): a unit bought in the purchase step that turns
 * one of the player's units into another type where it stands, in the place step. Here infantry
 * upgrade to armour (at most 2 a turn) and factories to "factory2".
 */
class UpgradeTest extends AbstractDelegateTestCase {
  private UnitType upgradeInfantry;
  private UnitType upgradeFactory;
  private UnitType factory2;
  private PlaceDelegate delegate;

  @BeforeEach
  void setupUpgrades() throws Exception {
    upgradeInfantry = token("upgrade_infantry", "armour", "infantry", 2);
    upgradeFactory = token("upgrade_factory", "factory2", "factory", -1);
    factory2 = gameData.getUnitTypeList().getUnitTypeOrThrow("factory2");
    delegate = new PlaceDelegate();
    delegate.initialize("place");
    delegate.setDelegateBridgeAndPlayer(newDelegateBridge(british));
    delegate.start();
    gameData.addDelegate(delegate);
  }

  private UnitType token(final String name, final String to, final String from, final int perTurn)
      throws Exception {
    final UnitType type = new UnitType(name, gameData);
    final UnitAttachment ua = new UnitAttachment(UNIT_ATTACHMENT_NAME, type, gameData);
    type.addAttachment(UNIT_ATTACHMENT_NAME, ua);
    gameData.getUnitTypeList().addUnitType(type);
    ua.setUpgradesTo(to).setUpgradesFrom(from);
    ua.getPropertyOrThrow("maxBuiltPerTurn").setValue(perTurn);
    return type;
  }

  private static int count(final Territory t, final UnitType type) {
    return t.getUnitCollection().countMatches(Matches.unitIsOfType(type));
  }

  private int inHand(final UnitType type) {
    return british.getUnitCollection().countMatches(Matches.unitIsOfType(type));
  }

  @Test
  void anUpgradeTurnsAUnitWhereItStands() {
    uk.getUnitCollection().addAll(infantry.create(2, british));
    final int infantryBefore = count(uk, infantry);
    final int armourBefore = count(uk, armour);
    assertValid(delegate.placeUnits(create(british, upgradeInfantry, 1), uk));
    assertThat(count(uk, infantry)).isEqualTo(infantryBefore - 1);
    assertThat(count(uk, armour)).isEqualTo(armourBefore + 1);
    assertThat(count(uk, upgradeInfantry)).as("the upgrade is never placed").isZero();
    assertThat(inHand(upgradeInfantry)).isZero();
  }

  @Test
  void atMostTwoAreUsedATurn() {
    uk.getUnitCollection().addAll(infantry.create(3, british));
    westCanada.getUnitCollection().addAll(infantry.create(1, british));
    final List<Unit> tokens = create(british, upgradeInfantry, 3);
    assertThat(delegate.getPlaceableUnits(tokens, uk).getUnits()).hasSize(2);
    assertValid(delegate.placeUnits(tokens.subList(0, 2), uk));
    assertThat(delegate.getPlaceableUnits(tokens.subList(2, 3), westCanada).getUnits()).isEmpty();
  }

  @Test
  void onlyUnitsThereAtTheStartOfTheStepAreUpgraded() {
    uk.getUnitCollection().removeAll(uk.getMatches(Matches.unitIsOfType(infantry)));
    assertValid(delegate.placeUnits(create(british, infantry, 2), uk));
    assertThat(delegate.getPlaceableUnits(create(british, upgradeInfantry, 1), uk).getUnits())
        .as("units placed this turn")
        .isEmpty();
  }

  @Test
  void aUnitMadeByAnUpgradeIsNotUpgradedAgain() throws Exception {
    final UnitType upgradeArmour = token("upgrade_armour", "fighter", "armour", -1);
    uk.getUnitCollection().removeAll(uk.getMatches(Matches.unitIsOfType(armour)));
    uk.getUnitCollection().addAll(infantry.create(1, british));
    assertValid(delegate.placeUnits(create(british, upgradeInfantry, 1), uk));
    assertThat(count(uk, armour)).isEqualTo(1);
    assertThat(delegate.getPlaceableUnits(create(british, upgradeArmour, 1), uk).getUnits())
        .isEmpty();
  }

  @Test
  void unitsAreUpgradedInAnAllysTerritoryToo() {
    russia.getUnitCollection().addAll(infantry.create(1, british));
    assertThat(russia.isOwnedBy(british)).isFalse();
    assertValid(delegate.placeUnits(create(british, upgradeInfantry, 1), russia));
    assertThat(
            russia
                .getUnitCollection()
                .countMatches(Matches.unitIsOfType(armour).and(Matches.unitIsOwnedBy(british))))
        .isEqualTo(1);
  }

  @Test
  void anUpgradeNeedsAUnitToUpgrade() {
    final List<Unit> tokens = create(british, upgradeInfantry, 1);
    assertThat(count(egypt, infantry)).isZero();
    assertError(delegate.placeUnits(tokens, egypt));
    assertError(delegate.placeUnits(tokens, northSea));
  }

  @Test
  void undoGivesTheUnitAndTheUpgradeBack() {
    advanceToStep(delegate.getBridge(), "britishPlace");
    uk.getUnitCollection().addAll(infantry.create(1, british));
    final int infantryBefore = count(uk, infantry);
    final int armourBefore = count(uk, armour);
    assertValid(delegate.placeUnits(create(british, upgradeInfantry, 1), uk));
    assertThat(delegate.undoMove(0)).isNull();
    assertThat(count(uk, infantry)).isEqualTo(infantryBefore);
    assertThat(count(uk, armour)).isEqualTo(armourBefore);
    assertThat(inHand(upgradeInfantry)).isEqualTo(1);
    // and it can be used again
    assertValid(
        delegate.placeUnits(
            british.getUnitCollection().getMatches(Matches.unitIsOfType(upgradeInfantry)), uk));
  }

  @Test
  void anUpgradedFactoryKeepsItsDamageAndThisTurnsCapacity() throws Exception {
    gameData
        .getProperties()
        .set(Constants.DAMAGE_FROM_BOMBING_DONE_TO_UNITS_INSTEAD_OF_TERRITORIES, true);
    for (final UnitType type : List.of(factory, factory2)) {
      final UnitAttachment ua = type.getUnitAttachment();
      ua.getPropertyOrThrow("canBeDamaged").setValue(true);
      ua.getPropertyOrThrow("maxDamage").setValue(6);
      ua.getPropertyOrThrow("maxOperationalDamage").setValue(6);
    }
    factory.getUnitAttachment().getPropertyOrThrow("canProduceXUnits").setValue(2);
    final Unit old = westCanada.getMatches(Matches.unitIsOfType(factory)).get(0);
    gameData.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(old, 1)), List.of(westCanada)));

    assertValid(delegate.placeUnits(create(british, upgradeFactory, 1), westCanada));
    assertThat(count(westCanada, factory)).isZero();
    final Unit upgraded = westCanada.getMatches(Matches.unitIsOfType(factory2)).get(0);
    assertThat(upgraded.getUnitDamage()).isEqualTo(1);
    assertThat(upgraded.getOriginalOwner()).isEqualTo(british);
    assertThat(upgraded.getProductionLimit()).as("what the old factory produced").isEqualTo(1);
    assertThat(
            UnitUtils.getProductionPotentialOfTerritory(
                westCanada.getUnits(), westCanada, british, true, true))
        .isEqualTo(1);
  }

  @Test
  void aFacilityIsUpgradedOnlyInATerritoryHeldSinceTheStartOfTheTurn() {
    final List<Unit> factories = westCanada.getMatches(Matches.unitIsOfType(factory));
    assertThat(PlacementLimits.upgradeSources(upgradeFactory, westCanada, british, factories, true))
        .hasSize(1);
    assertThat(
            PlacementLimits.upgradeSources(upgradeFactory, westCanada, british, factories, false))
        .isEmpty();
    // units need no such territory
    final List<Unit> infantryThere = infantry.create(1, british);
    assertThat(
            PlacementLimits.upgradeSources(
                upgradeInfantry, westCanada, british, infantryThere, false))
        .hasSize(1);
  }
}
