package games.strategy.engine.data;

import static org.assertj.core.api.Assertions.assertThat;

import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.data.gameparser.GameParser;
import games.strategy.engine.framework.ServerGame;
import games.strategy.triplea.ResourceLoader;
import games.strategy.triplea.delegate.TerritoryEffectHelper;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.battle.MustFightBattle;
import games.strategy.triplea.delegate.power.calculator.CombatValueBuilder;
import games.strategy.triplea.delegate.power.calculator.PowerStrengthAndRolls;
import games.strategy.triplea.odds.calculator.AggregateResults;
import games.strategy.triplea.odds.calculator.ConcurrentBattleCalculator;
import games.strategy.triplea.ui.mapdata.MapData;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Smoke test for the Global War 1936 game XMLs, which are generated outside this repository.
 *
 * <p>Set {@code GW1936_XML} to the generated game XML to enable it, for example:
 *
 * <pre>
 * GW1936_XML=/path/to/build/maps/gw1936_test/map/games/gw1936_test.xml \
 *   ./gradlew :smoke-testing:test --tests games.strategy.engine.data.Gw1936SmokeTest
 * </pre>
 *
 * <p>Optional {@code GW1936_ROUNDS} sets how many all-AI rounds to play (default 3).
 */
@Slf4j
@EnabledIfEnvironmentVariable(named = "GW1936_XML", matches = ".+")
class Gw1936SmokeTest {
  private static Path xml;
  private static int rounds;

  @BeforeAll
  static void setUp() throws IOException {
    GameTestUtils.setUp();
    xml = Path.of(System.getenv("GW1936_XML"));
    final String roundsValue = System.getenv("GW1936_ROUNDS");
    rounds = roundsValue == null || roundsValue.isBlank() ? 3 : Integer.parseInt(roundsValue);
  }

  @Test
  void parses() {
    final GameData data =
        GameParser.parse(xml, false).orElseThrow(() -> new AssertionError("parse failed: " + xml));
    assertThat(data.getDiceSides()).isEqualTo(12);
    assertThat(data.getPlayerList().getPlayers()).isNotEmpty();
    assertThat(data.getMap().getTerritories()).isNotEmpty();
  }

  /** The map folder (the parent of games/) loads, and covers every territory and player. */
  @Test
  void mapFilesCoverTheGame() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Path mapFolder = xml.toAbsolutePath().getParent().getParent();
    final MapData mapData = new MapData(new ResourceLoader(mapFolder));

    assertThat(mapData.getMapDimensions().width).isPositive();
    for (final Territory territory : data.getMap().getTerritories()) {
      assertThat(mapData.getPolygons(territory)).as("polygons for %s", territory).isNotEmpty();
      assertThat(mapData.getCenter(territory)).as("center for %s", territory).isNotNull();
      assertThat(mapData.getPlacementPoints(territory))
          .as("placement points for %s", territory)
          .isNotEmpty();
    }
    assertThat(mapData.getTerritories())
        .as("polygons.txt names must match the game XML")
        .containsExactlyInAnyOrderElementsOf(
            data.getMap().getTerritories().stream().map(Territory::getName).toList());
    for (final GamePlayer player : data.getPlayerList().getPlayers()) {
      assertThat(mapData.getPlayerColor(player.getName()))
          .as("color for %s", player.getName())
          .isNotNull();
    }
  }

  @Test
  void allAiGameRunsWithoutErrors() {
    final ServerGame game = GameTestUtils.setUpGameWithAis(xml);
    game.setStopGameOnDelegateExecutionStop(true);
    try {
      while (!game.isGameOver() && game.getData().getSequence().getRound() <= rounds) {
        game.runNextStep();
      }
      log.info(
          "GW1936 all-AI game reached round {} (game over: {})",
          game.getData().getSequence().getRound(),
          game.isGameOver());
      logSummary(game.getData());
      assertThat(game.getData().getSequence().getRound()).isGreaterThan(rounds);
    } finally {
      // Resets ProAI's static battle calculator so later tests see the right GameData.
      game.stopGame();
    }
  }

  /** Logs who is at war with whom, and territories and units per player. */
  private static void logSummary(final GameData data) {
    final List<GamePlayer> players = data.getPlayerList().getPlayers();
    for (int i = 0; i < players.size(); i++) {
      for (int j = i + 1; j < players.size(); j++) {
        if (data.getRelationshipTracker().isAtWar(players.get(i), players.get(j))) {
          log.info(
              "GW1936 summary: {} at war with {}",
              players.get(i).getName(),
              players.get(j).getName());
        }
      }
    }
    for (final GamePlayer player : players) {
      final long territories =
          data.getMap().getTerritories().stream()
              .filter(t -> !t.isWater() && t.isOwnedBy(player))
              .count();
      final long units =
          data.getMap().getTerritories().stream()
              .mapToLong(t -> t.getUnitCollection().getUnitCount(player))
              .sum();
      final int purchasable =
          player.getProductionFrontier() == null
              ? 0
              : player.getProductionFrontier().getRules().size();
      log.info(
          "GW1936 summary: {} owns {} land zones and {} units, {} PUs, {} purchase options",
          player.getName(),
          territories,
          units,
          player.getResources().getQuantity("PUs"),
          purchasable);
    }
  }

  /**
   * Rule 0.5 (only the highest bonus and penalty), 13.1.1 (infantry +1 paired with artillery) and
   * 13.1.3 (artillery -1 unless paired), on the full map.
   */
  @Test
  void combatValuesFollowTheModifierRules() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory albania = data.getMap().getTerritoryOrNull("Albania");
    final Territory paris = data.getMap().getTerritoryOrNull("Paris");
    Assumptions.assumeTrue(albania != null && paris != null, "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final List<Unit> attackers = new ArrayList<>();
    attackers.addAll(data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, germany));
    attackers.addAll(data.getUnitTypeList().getUnitTypeOrThrow("artillery").createTemp(2, germany));

    // Albania is mountains (-1 to attacking land units)
    final PowerStrengthAndRolls inMountains = strengths(data, attackers, albania, true);
    assertThat(inMountains.getStrength(attackers.get(0)))
        .as("infantry: 2, +1 paired with artillery, -1 mountains")
        .isEqualTo(2);
    assertThat(
            List.of(
                inMountains.getStrength(attackers.get(1)),
                inMountains.getStrength(attackers.get(2))))
        .as("artillery: 3 -1 mountains; the unpaired one's -1 does not add to it")
        .containsExactly(2, 2);

    // Paris is a city: +1 to defending infantry-class units
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final List<Unit> defenders =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, france);
    assertThat(strengths(data, defenders, paris, false).getStrength(defenders.get(0)))
        .as("infantry defending in a city: 4 + 1")
        .isEqualTo(5);
  }

  /**
   * Rule 1.7.7: a city battle lasts at most 3 rounds, after which the attacker must retreat (here,
   * with nowhere to go, it is eliminated). The same battle in open country lasts longer.
   */
  @Test
  void cityBattlesLastAtMostThreeRounds() throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory paris = data.getMap().getTerritoryOrNull("Paris");
    Assumptions.assumeTrue(paris != null, "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final Territory openCountry =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(france))
            .filter(t -> TerritoryEffectHelper.getEffects(t).isEmpty())
            .findFirst()
            .orElseThrow();
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");

    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    calculator.setGameData(data).get();
    final AggregateResults inParis =
        calculator.calculate(
            germany,
            france,
            paris,
            infantry.createTemp(12, germany),
            infantry.createTemp(12, france),
            List.of(),
            TerritoryEffectHelper.getEffects(paris),
            false,
            200);
    final AggregateResults inOpenCountry =
        calculator.calculate(
            germany,
            france,
            openCountry,
            infantry.createTemp(12, germany),
            infantry.createTemp(12, france),
            List.of(),
            TerritoryEffectHelper.getEffects(openCountry),
            false,
            200);
    log.info(
        "GW1936 round limit: Paris {} rounds on average, {} {} rounds",
        inParis.getAverageBattleRoundsFought(),
        openCountry.getName(),
        inOpenCountry.getAverageBattleRoundsFought());
    assertThat(inParis.getAverageBattleRoundsFought()).isLessThanOrEqualTo(3.0);
    assertThat(inOpenCountry.getAverageBattleRoundsFought()).isGreaterThan(3.0);
    calculator.setGameData(null);
  }

  /**
   * Rule 10.2 Target Selection: Tigers (8[3]) choose vehicles on a 1-3, so a defending army of
   * infantry and heavy armor loses more of its armor than when the defender chooses every casualty.
   */
  @Test
  void targetSelectionKillsTheChosenUnits() throws Exception {
    final double withTargetSelection = defenderValueLeftAfterTigerAttack(true);
    final double withoutTargetSelection = defenderValueLeftAfterTigerAttack(false);
    log.info(
        "GW1936 Target Selection: defender value left {} with it, {} without",
        withTargetSelection,
        withoutTargetSelection);
    assertThat(withTargetSelection).isLessThan(withoutTargetSelection - 1.0);
  }

  private static double defenderValueLeftAfterTigerAttack(final boolean targetSelection)
      throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory site = data.getMap().getTerritoryOrNull("Alsace-Lorraine");
    Assumptions.assumeTrue(site != null, "the full map only");
    final UnitType tiger = data.getUnitTypeList().getUnitTypeOrThrow("tiger");
    if (!targetSelection) {
      tiger.getUnitAttachment().setTargetSelection(0, java.util.Set.of());
    }
    final UnitType heavyArmor = data.getUnitTypeList().getUnitTypeOrThrow("heavy_armor");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final List<Unit> defenders = new ArrayList<>(infantry.createTemp(8, france));
    defenders.addAll(heavyArmor.createTemp(3, france));

    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    calculator.setGameData(data).get();
    calculator.setRetreatAfterRound(1);
    final AggregateResults results =
        calculator.calculate(
            germany,
            france,
            site,
            tiger.createTemp(6, germany),
            defenders,
            List.of(),
            TerritoryEffectHelper.getEffects(site),
            false,
            400);
    calculator.setGameData(null);
    // the defender's value left: heavy armor 7, infantry 3 (their costs)
    final org.triplea.java.collections.IntegerMap<UnitType> costs =
        new org.triplea.java.collections.IntegerMap<>(
            java.util.Map.of(heavyArmor, 7, infantry, 3, tiger, 7));
    return results.getAverageTuvOfUnitsLeftOver(costs, costs).getSecond();
  }

  /**
   * Rule 1.7.7: infantry defending a city choose vehicles on a 1, so an attack on Paris with
   * infantry and heavy armor loses more of its armor than when the attacker chooses every casualty.
   */
  @Test
  void cityInfantryChooseVehicles() throws Exception {
    final double withTargetSelection = attackerValueLeftAfterParisAttack(true);
    final double withoutTargetSelection = attackerValueLeftAfterParisAttack(false);
    log.info(
        "GW1936 city Target Selection: attacker value left {} with it, {} without",
        withTargetSelection,
        withoutTargetSelection);
    assertThat(withTargetSelection).isLessThan(withoutTargetSelection - 1.0);
  }

  private static double attackerValueLeftAfterParisAttack(final boolean targetSelection)
      throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory paris = data.getMap().getTerritoryOrNull("Paris");
    Assumptions.assumeTrue(paris != null, "the full map only");
    if (!targetSelection) {
      for (final TerritoryEffect effect : TerritoryEffectHelper.getEffects(paris)) {
        games.strategy.triplea.attachments.TerritoryEffectAttachment.get(effect)
            .setDefenseTargetSelection(0, java.util.Set.of(), java.util.Set.of());
      }
    }
    final UnitType heavyArmor = data.getUnitTypeList().getUnitTypeOrThrow("heavy_armor");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final List<Unit> attackers = new ArrayList<>(infantry.createTemp(6, germany));
    attackers.addAll(heavyArmor.createTemp(4, germany));

    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    calculator.setGameData(data).get();
    calculator.setRetreatAfterRound(1);
    final AggregateResults results =
        calculator.calculate(
            germany,
            france,
            paris,
            attackers,
            infantry.createTemp(10, france),
            List.of(),
            TerritoryEffectHelper.getEffects(paris),
            false,
            400);
    calculator.setGameData(null);
    final org.triplea.java.collections.IntegerMap<UnitType> costs =
        new org.triplea.java.collections.IntegerMap<>(java.util.Map.of(heavyArmor, 7, infantry, 3));
    return results.getAverageTuvOfUnitsLeftOver(costs, costs).getFirst();
  }

  /**
   * Capital Ships (13.1.6): each hit changes the ship into its damaged type (-2 attack and defense,
   * -1 movement per hit for battleships), keeping its hits, and repairs change it back.
   */
  @Test
  void capitalShipsChangeAsTheyTakeHits() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final UnitTypeList types = data.getUnitTypeList();
    Assumptions.assumeTrue(
        types.getUnitType("heavy_battleship_damaged2").isPresent(), "maps with Capital Ships");
    final UnitType heavy = types.getUnitTypeOrThrow("heavy_battleship");
    final UnitType damaged1 = types.getUnitTypeOrThrow("heavy_battleship_damaged");
    final UnitType damaged2 = types.getUnitTypeOrThrow("heavy_battleship_damaged2");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");

    assertThat(heavy.getUnitAttachment().getWhenHitPointsDamagedChangesInto())
        .containsOnlyKeys(1, 2);
    assertThat(heavy.getUnitAttachment().getWhenHitPointsDamagedChangesInto().get(1).getSecond())
        .isEqualTo(damaged1);
    assertThat(damaged1.getUnitAttachment().getWhenHitPointsDamagedChangesInto().get(2).getSecond())
        .isEqualTo(damaged2);
    assertThat(
            damaged2.getUnitAttachment().getWhenHitPointsRepairedChangesInto().get(0).getSecond())
        .isEqualTo(heavy);
    assertThat(
            List.of(
                damaged1.getUnitAttachment().getAttack(germany),
                damaged1.getUnitAttachment().getMovement(germany),
                damaged2.getUnitAttachment().getDefense(germany),
                damaged2.getUnitAttachment().getMovement(germany)))
        .as("heavy battleship 10/10, movement 3: -2/-2/-1 per hit")
        .containsExactly(8, 2, 6, 1);
    assertThat(damaged2.getUnitAttachment().getHitPoints()).isEqualTo(3);
    assertThat(damaged2.getUnitAttachment().getTuv()).isEqualTo(21);
    assertThat(
            germany.getProductionFrontier().getRules().stream()
                .map(rule -> rule.getAnyResultKey().getName()))
        .noneMatch(name -> name.contains("_damaged"));
  }

  /**
   * Rule 1.7 border terrain, on the full map: the Ardennes lie on the Belgian side of the
   * Picardy-Belgium border, and the way from Eastern to Western Ukraine crosses a river. Crossing
   * mountains ends a move; in combat, border terrain counts in the first round only, for the units
   * that crossed it (and the defenders).
   */
  @Test
  void borderTerrainFollowsTheBoard() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory picardy = data.getMap().getTerritoryOrNull("Picardy");
    final Territory belgium = data.getMap().getTerritoryOrNull("Belgium");
    final Territory easternUkraine = data.getMap().getTerritoryOrNull("Eastern Ukraine");
    final Territory westernUkraine = data.getMap().getTerritoryOrNull("Western Ukraine");
    Assumptions.assumeTrue(picardy != null && belgium != null, "the full map only");
    assertThat(names(TerritoryEffectHelper.getBorderEffects(picardy, belgium)))
        .containsExactly("mountain");
    assertThat(TerritoryEffectHelper.getBorderEffects(belgium, picardy)).isEmpty();
    assertThat(names(TerritoryEffectHelper.getBorderEffects(easternUkraine, westernUkraine)))
        .containsExactly("river");

    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final Unit armor =
        data.getUnitTypeList().getUnitTypeOrThrow("light_armor").createTemp(1, germany).get(0);
    final Unit cavalry =
        data.getUnitTypeList().getUnitTypeOrThrow("cavalry").createTemp(1, germany).get(0);
    assertThat(new Route(picardy, belgium).getMovementCost(armor))
        .as("crossing the mountains ends the move")
        .isGreaterThan(new BigDecimal(2));
    assertThat(new Route(picardy, belgium).getMovementCost(cavalry))
        .as("cavalry ignore mountain movement rules")
        .isEqualByComparingTo(BigDecimal.ONE);
    assertThat(new Route(belgium, picardy).getMovementCost(armor))
        .isEqualByComparingTo(BigDecimal.ONE);

    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final List<Unit> fromPicardy = infantry.createTemp(1, germany);
    final List<Unit> fromElsewhere = infantry.createTemp(1, germany);
    final List<Unit> attackers = new ArrayList<>(fromPicardy);
    attackers.addAll(fromElsewhere);
    final Map<Unit, List<TerritoryEffect>> border =
        Map.of(fromPicardy.get(0), TerritoryEffectHelper.getBorderEffects(picardy, belgium));
    final PowerStrengthAndRolls round1 = strengths(data, attackers, belgium, true, border);
    assertThat(round1.getStrength(fromPicardy.get(0))).as("infantry 2, -1 mountains").isEqualTo(1);
    assertThat(round1.getStrength(fromElsewhere.get(0))).isEqualTo(2);

    // a river: -1 for infantry, nothing for artillery
    final Unit artillery =
        data.getUnitTypeList().getUnitTypeOrThrow("artillery").createTemp(1, germany).get(0);
    final List<TerritoryEffect> river =
        TerritoryEffectHelper.getBorderEffects(easternUkraine, westernUkraine);
    final List<Unit> pair = List.of(fromElsewhere.get(0), artillery);
    final PowerStrengthAndRolls acrossRiver =
        strengths(
            data,
            pair,
            westernUkraine,
            true,
            Map.of(fromElsewhere.get(0), river, artillery, river));
    assertThat(acrossRiver.getStrength(fromElsewhere.get(0)))
        .as("infantry 2, +1 paired with artillery, -1 river")
        .isEqualTo(2);
    assertThat(acrossRiver.getStrength(artillery)).as("artillery 3, no river penalty").isEqualTo(3);
  }

  /**
   * The battle calculator records no attack origins, so its battles take each attacker's origin
   * from the neighbouring territory holding it: that is how the AI sees border terrain.
   */
  @Test
  void headlessBattlesFindBorderTerrainFromWhereUnitsStand() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory picardy = data.getMap().getTerritoryOrNull("Picardy");
    final Territory belgium = data.getMap().getTerritoryOrNull("Belgium");
    Assumptions.assumeTrue(picardy != null && belgium != null, "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final List<Unit> inPicardy = infantry.create(2, germany);
    final List<Unit> offMap = infantry.createTemp(2, germany);
    data.performChange(ChangeFactory.addUnits(picardy, inPicardy));
    final List<Unit> attackers = new ArrayList<>(inPicardy);
    attackers.addAll(offMap);

    final MustFightBattle battle = new MustFightBattle(belgium, germany, data, new BattleTracker());
    battle.setHeadless(true);
    battle.setUnits(
        belgium.getUnits(),
        attackers,
        List.of(),
        belgium.getOwner(),
        TerritoryEffectHelper.getEffects(belgium));
    assertThat(battle.getAttackerBorderEffects()).containsOnlyKeys(inPicardy);
    assertThat(names(battle.getAttackerBorderEffects().get(inPicardy.get(0))))
        .containsExactly("mountain");
  }

  private static List<String> names(final List<TerritoryEffect> effects) {
    return effects.stream().map(TerritoryEffect::getName).toList();
  }

  private static PowerStrengthAndRolls strengths(
      final GameData data, final List<Unit> units, final Territory site, final boolean attacking) {
    return strengths(data, units, site, attacking, Map.of());
  }

  private static PowerStrengthAndRolls strengths(
      final GameData data,
      final List<Unit> units,
      final Territory site,
      final boolean attacking,
      final Map<Unit, List<TerritoryEffect>> borderEffects) {
    return PowerStrengthAndRolls.build(
        units,
        CombatValueBuilder.mainCombatValue()
            .enemyUnits(List.of())
            .friendlyUnits(units)
            .side(attacking ? BattleState.Side.OFFENSE : BattleState.Side.DEFENSE)
            .gameSequence(data.getSequence())
            .supportAttachments(data.getUnitTypeList().getSupportRules())
            .lhtrHeavyBombers(false)
            .gameDiceSides(data.getDiceSides())
            .territoryEffects(TerritoryEffectHelper.getEffects(site))
            .attackerBorderEffects(borderEffects)
            .build());
  }
}
