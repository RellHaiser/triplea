package games.strategy.triplea.delegate.power.calculator;

import static games.strategy.triplea.Constants.TERRITORYEFFECT_ATTACHMENT_NAME;
import static games.strategy.triplea.Constants.UNIT_ATTACHMENT_NAME;
import static games.strategy.triplea.delegate.battle.steps.MockGameData.givenGameData;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.gameparser.GameParseException;
import games.strategy.triplea.attachments.TerritoryEffectAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.attachments.UnitSupportAttachment;
import games.strategy.triplea.delegate.battle.BattleState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.triplea.java.collections.IntegerMap;

/**
 * The "Only Highest Combat Bonus And Penalty Apply" property and {@code whenNotSupported} support
 * rules (Global War 1936 rules 0.5 and 13.1.3).
 */
class OnlyHighestCombatModifiersTest {

  @Nested
  class Apply {
    @Test
    void noModifiersKeepTheValue() {
      assertThat(CombatModifiers.apply(3, List.of())).isEqualTo(3);
    }

    @Test
    void onlyTheHighestBonusApplies() {
      assertThat(CombatModifiers.apply(3, List.of(1, 2, 1))).isEqualTo(5);
    }

    @Test
    void onlyTheHighestPenaltyApplies() {
      assertThat(CombatModifiers.apply(3, List.of(-1, -1))).isEqualTo(2);
    }

    @Test
    void highestBonusAndHighestPenaltyBothApply() {
      assertThat(CombatModifiers.apply(3, List.of(2, -1, 1, -2))).isEqualTo(3);
    }

    @Test
    void penaltiesNeverTakeAValueBelowOne() {
      assertThat(CombatModifiers.apply(2, List.of(-2))).isEqualTo(1);
      assertThat(CombatModifiers.apply(1, List.of(-1, -1))).isEqualTo(1);
    }

    @Test
    void unitsWithoutAValueAreNotModified() {
      assertThat(CombatModifiers.apply(0, List.of(1))).isZero();
    }
  }

  @Nested
  class Strength {
    private final GamePlayer player = mock(GamePlayer.class);
    private final GameData gameData = givenGameData().withDiceSides(12).build();

    private Unit givenUnit(final String name, final int attack, final int defense) {
      final UnitType unitType = new UnitType(name, gameData);
      final UnitAttachment unitAttachment = new UnitAttachment("attachment", unitType, gameData);
      unitType.addAttachment(UNIT_ATTACHMENT_NAME, unitAttachment);
      unitAttachment.setAttack(attack).setDefense(defense);
      return unitType.createTemp(1, player).get(0);
    }

    private List<TerritoryEffect> givenTerrain(final UnitType unitType, final int... modifiers) {
      final List<TerritoryEffect> effects = new ArrayList<>();
      for (int i = 0; i < modifiers.length; i++) {
        final TerritoryEffect effect = new TerritoryEffect("terrain" + i, gameData);
        final TerritoryEffectAttachment attachment =
            new TerritoryEffectAttachment("attachment" + i, effect, gameData);
        effect.addAttachment(TERRITORYEFFECT_ATTACHMENT_NAME, attachment);
        attachment.setCombatOffenseEffect(new IntegerMap<>(Map.of(unitType, modifiers[i])));
        attachment.setCombatDefenseEffect(new IntegerMap<>(Map.of(unitType, modifiers[i])));
        effects.add(effect);
      }
      return effects;
    }

    @Test
    void terrainPenaltiesDoNotStack() {
      final Unit unit = givenUnit("armor", 3, 3);
      final List<TerritoryEffect> terrain = givenTerrain(unit.getType(), -1, -2);

      assertThat(
              new MainOffenseCombatValue.MainOffenseStrength(
                      12, terrain, AvailableSupports.EMPTY_RESULT, AvailableSupports.EMPTY_RESULT)
                  .getStrength(unit)
                  .getValue())
          .as("Without the property the penalties add up: 3 - 1 - 2")
          .isZero();
      assertThat(
              new MainOffenseCombatValue.MainOffenseStrength(
                      12,
                      terrain,
                      AvailableSupports.EMPTY_RESULT,
                      AvailableSupports.EMPTY_RESULT,
                      true)
                  .getStrength(unit)
                  .getValue())
          .as("With the property only the -2 applies: 3 - 2")
          .isEqualTo(1);
    }

    /**
     * An artillery-class unit is -1 unless paired 1:1 with an infantry-class unit: a {@code
     * whenNotSupported} rule attached to the infantry with bonus -1 for the artillery.
     */
    private UnitSupportAttachment givenPairingPenalty(final Unit infantry, final Unit artillery)
        throws GameParseException {
      return new UnitSupportAttachment("pairing", infantry.getType(), gameData)
          .setBonus(-1)
          .setBonusType("pairing")
          .setDice("strength")
          .setNumber(1)
          .setSide("offence:defence")
          .setFaction("allied")
          .setPlayers(List.of(player))
          .setUnitType(Set.of(artillery.getType()))
          .setWhenNotSupported(true);
    }

    private AvailableSupports friendlySupport(
        final Collection<Unit> units, final UnitSupportAttachment rule) {
      return AvailableSupports.getSupport(
          new SupportCalculator(units, List.of(rule), BattleState.Side.OFFENSE, true));
    }

    @Test
    void unpairedArtilleryGetsThePenalty() throws GameParseException {
      final Unit infantry = givenUnit("infantry", 2, 3);
      final Unit artillery1 = givenUnit("artillery", 3, 3);
      final Unit artillery2 = artillery1.getType().createTemp(1, player).get(0);
      final UnitSupportAttachment rule = givenPairingPenalty(infantry, artillery1);

      final AvailableSupports support =
          friendlySupport(List.of(infantry, artillery1, artillery2), rule);
      assertThat(support.giveSupportModifiersToUnit(artillery1))
          .as("The first artillery pairs with the infantry")
          .isEmpty();
      assertThat(support.giveSupportModifiersToUnit(artillery2))
          .as("The second artillery has no infantry left to pair with")
          .containsExactly(-1);
    }

    @Test
    void artilleryAloneGetsThePenalty() throws GameParseException {
      final Unit infantry = givenUnit("infantry", 2, 3);
      final Unit artillery = givenUnit("artillery", 3, 3);
      final UnitSupportAttachment rule = givenPairingPenalty(infantry, artillery);

      assertThat(friendlySupport(List.of(artillery), rule).giveSupportToUnit(artillery))
          .isEqualTo(-1);
    }

    @Test
    void unpairedPenaltyDoesNotStackWithTerrain() throws GameParseException {
      final Unit infantry = givenUnit("infantry", 2, 3);
      final Unit artillery = givenUnit("artillery", 3, 3);
      final UnitSupportAttachment rule = givenPairingPenalty(infantry, artillery);
      final List<TerritoryEffect> mountains = givenTerrain(artillery.getType(), -1);

      assertThat(
              new MainOffenseCombatValue.MainOffenseStrength(
                      12,
                      mountains,
                      friendlySupport(List.of(artillery), rule),
                      AvailableSupports.EMPTY_RESULT,
                      true)
                  .getStrength(artillery)
                  .getValue())
          .as("Unpaired in mountains: 3 - 1, not 3 - 2")
          .isEqualTo(2);
    }
  }
}
