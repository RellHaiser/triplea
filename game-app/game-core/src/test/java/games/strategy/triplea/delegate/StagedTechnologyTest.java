package games.strategy.triplea.delegate;

import static games.strategy.triplea.Constants.UNIT_ATTACHMENT_NAME;
import static games.strategy.triplea.delegate.MockDelegateBridge.newDelegateBridge;
import static games.strategy.triplea.delegate.MockDelegateBridge.whenGetRandom;
import static games.strategy.triplea.delegate.MockDelegateBridge.withDiceValues;
import static org.assertj.core.api.Assertions.assertThat;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.TechnologyFrontier;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.ai.pro.util.ProStagedTechUtils;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TechAbilityAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.data.TechResults;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.triplea.java.collections.IntegerMap;

/**
 * Technology researched in stages (e.g. Global War 1936 rule 8.2): free rolls from undamaged
 * laboratories (Major Factories), one roll a technology a turn, Stage III not before a round, and
 * technology shared with partners.
 */
class StagedTechnologyTest extends AbstractDelegateTestCase {
  private static final int STAGE_III_ROUND = 5;

  private UnitType lab;
  private TechnologyFrontier radar;
  private TechnologyFrontier factories;
  private TechnologyFrontier doctrine;
  private PlayerAttachment britishAttachment;

  @BeforeEach
  void setupTechnology() throws Exception {
    gameData.getProperties().set(Constants.STAGED_TECHNOLOGY, true);
    lab = new UnitType("lab", gameData);
    final UnitAttachment ua = new UnitAttachment(UNIT_ATTACHMENT_NAME, lab, gameData);
    lab.addAttachment(UNIT_ATTACHMENT_NAME, ua);
    gameData.getUnitTypeList().addUnitType(lab);
    ua.getPropertyOrThrow("isInfrastructure").setValue(true);
    ua.getPropertyOrThrow("canBeDamaged").setValue(true);
    ua.getPropertyOrThrow("maxDamage").setValue(5);
    ua.getPropertyOrThrow("techRolls").setValue(1);
    uk.getUnitCollection().addAll(List.of(lab.create(british), lab.create(british)));

    radar = technology("Radar", 4);
    factories = technology("Factories", 4);
    doctrine = technology("Doctrine", 5);
    final TechAbilityAttachment complete = attachment(factories.getTechs().get(3));
    complete.getPropertyOrThrow("productionBonus").setValue("2:" + factory.getName());
    complete.getPropertyOrThrow("repairSlotsBonus").setValue("3:" + lab.getName());
    attachment(doctrine.getTechs().get(3))
        .getPropertyOrThrow("unitsBecome")
        .setValue(infantry.getName() + ":" + armour.getName());

    britishAttachment = PlayerAttachment.get(british);
    if (britishAttachment == null) {
      britishAttachment = new PlayerAttachment(Constants.PLAYER_ATTACHMENT_NAME, british, gameData);
      british.addAttachment(Constants.PLAYER_ATTACHMENT_NAME, britishAttachment);
    }
  }

  /** A technology of four stages, each needing {@code roll}; Stage III not before a round. */
  private TechnologyFrontier technology(final String name, final int roll) throws Exception {
    final TechnologyFrontier tech = new TechnologyFrontier(name, gameData);
    final List<String> names =
        List.of(name + " Stage I", name + " Stage II", name + " Stage III", name);
    for (int i = 0; i < names.size(); i++) {
      final TechAdvance advance = new GenericTechAdvance(names.get(i), null, gameData);
      gameData.getTechnologyFrontier().addAdvance(advance);
      tech.addAdvance(advance);
      // the players' tech attachments were made before this technology (a map lists it first)
      for (final GamePlayer p : List.of(british, japanese)) {
        p.getTechAttachment().setGenericTech(advance.getProperty(), false);
      }
      final TechAbilityAttachment taa = attachment(advance);
      taa.getPropertyOrThrow("stageRoll").setValue(roll);
      if (i == 2) {
        taa.getPropertyOrThrow("stageNotBeforeRound").setValue(STAGE_III_ROUND);
      }
    }
    british.getTechnologyFrontierList().addTechnologyFrontier(tech);
    return tech;
  }

  private TechAbilityAttachment attachment(final TechAdvance advance) {
    TechAbilityAttachment taa = TechAbilityAttachment.get(advance);
    if (taa == null) {
      taa = new TechAbilityAttachment(Constants.TECH_ABILITY_ATTACHMENT_NAME, advance, gameData);
      advance.addAttachment(Constants.TECH_ABILITY_ATTACHMENT_NAME, taa);
    }
    return taa;
  }

  private StagedTechnology.Option option(final GamePlayer player, final TechnologyFrontier tech) {
    return StagedTechnology.options(gameData, player).stream()
        .filter(o -> o.technology().equals(tech))
        .findFirst()
        .orElseThrow();
  }

  private void give(final GamePlayer player, final TechnologyFrontier tech, final int stages) {
    final IDelegateBridge bridge = newDelegateBridge(player);
    for (int i = 0; i < stages; i++) {
      StagedTechnology.grant(bridge, player, tech.getTechs().get(i));
    }
  }

  private TechnologyDelegate delegate(final IDelegateBridge bridge) {
    final TechnologyDelegate delegate = new TechnologyDelegate();
    delegate.initialize("tech", "tech");
    delegate.setDelegateBridgeAndPlayer(bridge);
    delegate.start();
    return delegate;
  }

  @Test
  void rollsComeFromUndamagedLabsInTheirOwnersTerritories() {
    assertThat(StagedTechnology.rolls(gameData, british)).isEqualTo(2);
    final Unit first = uk.getUnitCollection().getMatches(u -> u.getType().equals(lab)).get(0);
    gameData.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(first, 1)), List.of(uk)));
    assertThat(StagedTechnology.rolls(gameData, british)).as("damaged").isEqualTo(1);
    germany.getUnitCollection().add(lab.create(british));
    assertThat(StagedTechnology.rolls(gameData, british)).as("in enemy hands").isEqualTo(1);
    assertThat(StagedTechnology.rolls(gameData, germans)).isZero();
  }

  @Test
  void noRollsBelowTheMinimumIncome() throws Exception {
    final int income = StagedTechnology.income(gameData, british);
    britishAttachment.getPropertyOrThrow("techMinimumIncome").setValue(income + 1);
    assertThat(StagedTechnology.rolls(gameData, british)).isZero();
    assertThat(StagedTechnology.canRoll(gameData, british, Set.of())).isFalse();
    britishAttachment.getPropertyOrThrow("techMinimumIncome").setValue(income);
    assertThat(StagedTechnology.rolls(gameData, british)).isEqualTo(2);
  }

  @Test
  void aRollAtLeastTheStagesRollGainsIt() {
    final IDelegateBridge bridge = newDelegateBridge(british);
    whenGetRandom(bridge).thenAnswer(withDiceValues(4, 4));
    final TechResults results =
        StagedTechnology.roll(bridge, british, List.of(radar, doctrine), Set.of());
    assertThat(results.isError()).isFalse();
    assertThat(results.getAdvances()).containsExactly("Radar Stage I");
    assertThat(option(british, radar).stage()).isEqualTo(1);
    assertThat(option(british, radar).next().getName()).isEqualTo("Radar Stage II");
    assertThat(option(british, doctrine).stage()).as("needs 5").isZero();
  }

  @Test
  void eachTechnologyOnceATurnAndNoMoreThanTheRolls() {
    final IDelegateBridge bridge = newDelegateBridge(british);
    whenGetRandom(bridge).thenAnswer(withDiceValues(1));
    final TechnologyDelegate delegate = delegate(bridge);
    assertThat(delegate.rollStagedTech(List.of(radar, factories, doctrine)).isError())
        .as("three technologies, two rolls")
        .isTrue();
    assertThat(delegate.rollStagedTech(List.of(radar, radar)).isError()).isTrue();
    assertThat(delegate.rollStagedTech(List.of(radar)).isError()).isFalse();
    assertThat(delegate.getStagedRolled()).containsExactly("Radar");
    assertThat(delegate.rollStagedTech(List.of(radar)).isError()).as("again").isTrue();
    assertThat(StagedTechnology.canRoll(gameData, british, delegate.getStagedRolled())).isTrue();
    delegate.end();
    delegate.start();
    assertThat(delegate.getStagedRolled()).as("a new turn").isEmpty();
  }

  @Test
  void stageIiiNotBeforeItsRound() {
    give(british, radar, 2);
    assertThat(option(british, radar).available()).isFalse();
    final IDelegateBridge bridge = newDelegateBridge(british);
    assertThat(StagedTechnology.roll(bridge, british, List.of(radar), Set.of()).isError()).isTrue();
    gameData.getSequence().setRoundOffset(STAGE_III_ROUND - gameData.getSequence().getRound());
    assertThat(option(british, radar).available()).isTrue();
    gameData.getSequence().setRoundOffset(0);
  }

  @Test
  void partnersShareRollsAndAdvances() throws Exception {
    britishAttachment.getPropertyOrThrow("shareTechnology").setValue(japanese.getName());
    assertThat(japan.getOwner()).isEqualTo(japanese);
    japan.getUnitCollection().add(lab.create(japanese));
    assertThat(StagedTechnology.rolls(gameData, british)).isEqualTo(3);
    give(british, radar, 1);
    assertThat(radar.getTechs().get(0).hasTech(japanese.getTechAttachment())).isTrue();
  }

  @Test
  void aCompletedTechnologyGivesItsEffects() {
    final Unit held = infantry.create(british);
    british.getUnitCollection().add(held);
    final Unit standing = infantry.create(british);
    uk.getUnitCollection().add(standing);
    final int armourBefore = uk.getUnitCollection().getUnitCount(armour, british);
    give(british, factories, 3);
    assertThat(gameData.getTechTracker().getProductionBonus(british, factory)).isZero();
    give(british, factories, 4);
    assertThat(gameData.getTechTracker().getProductionBonus(british, factory)).isEqualTo(2);
    assertThat(gameData.getTechTracker().getRepairSlotsBonus(british, lab)).isEqualTo(3);
    assertThat(option(british, factories).isComplete()).isTrue();
    give(british, doctrine, 4);
    assertThat(uk.getUnitCollection()).doesNotContain(standing);
    assertThat(uk.getUnitCollection().getUnitCount(armour, british)).isGreaterThan(armourBefore);
    assertThat(british.getUnitCollection().getMatches(u -> u.getType().equals(infantry))).isEmpty();
  }

  @Test
  void theAiRollsForWhatGivesItSomethingFirst() {
    final List<TechnologyFrontier> chosen = ProStagedTechUtils.choose(gameData, british, Set.of());
    assertThat(chosen).hasSize(2).contains(factories, doctrine);
    final List<TechnologyFrontier> rest =
        ProStagedTechUtils.choose(gameData, british, Set.of("Factories"));
    assertThat(rest).hasSize(1).contains(doctrine);
    final List<String> all = new ArrayList<>(List.of("Factories", "Doctrine", "Radar"));
    assertThat(ProStagedTechUtils.choose(gameData, british, all)).isEmpty();
  }
}
