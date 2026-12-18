package games.strategy.engine.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.data.gameparser.GameParser;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.framework.LocalPlayers;
import games.strategy.engine.framework.ServerGame;
import games.strategy.engine.framework.startup.ui.PlayerTypes;
import games.strategy.engine.history.Event;
import games.strategy.engine.history.IDelegateHistoryWriter;
import games.strategy.engine.history.Step;
import games.strategy.engine.message.RemoteActionCode;
import games.strategy.engine.player.Player;
import games.strategy.triplea.Constants;
import games.strategy.triplea.ResourceLoader;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.ai.AiRandom;
import games.strategy.triplea.ai.BorderFacingChoice;
import games.strategy.triplea.ai.pro.ProAi;
import games.strategy.triplea.ai.pro.ProData;
import games.strategy.triplea.ai.pro.data.ProOtherMoveOptions;
import games.strategy.triplea.ai.pro.data.ProPurchaseOptionMap;
import games.strategy.triplea.ai.pro.data.ProTerritory;
import games.strategy.triplea.ai.pro.util.ProAbilities;
import games.strategy.triplea.ai.pro.util.ProAirPatrol;
import games.strategy.triplea.ai.pro.util.ProBattleUtils;
import games.strategy.triplea.ai.pro.util.ProCivilWar;
import games.strategy.triplea.ai.pro.util.ProConvoyRaids;
import games.strategy.triplea.ai.pro.util.ProDak;
import games.strategy.triplea.ai.pro.util.ProDeclarations;
import games.strategy.triplea.ai.pro.util.ProDiplomacy;
import games.strategy.triplea.ai.pro.util.ProEscorts;
import games.strategy.triplea.ai.pro.util.ProFacilityRepairUtils;
import games.strategy.triplea.ai.pro.util.ProFactoryMoves;
import games.strategy.triplea.ai.pro.util.ProFall;
import games.strategy.triplea.ai.pro.util.ProInfluence;
import games.strategy.triplea.ai.pro.util.ProLendLease;
import games.strategy.triplea.ai.pro.util.ProMatches;
import games.strategy.triplea.ai.pro.util.ProMoveUtils;
import games.strategy.triplea.ai.pro.util.ProNarrowCrossing;
import games.strategy.triplea.ai.pro.util.ProObjectivePlacement;
import games.strategy.triplea.ai.pro.util.ProOddsCalculator;
import games.strategy.triplea.ai.pro.util.ProPortAttacks;
import games.strategy.triplea.ai.pro.util.ProPorts;
import games.strategy.triplea.ai.pro.util.ProPurchaseProfile;
import games.strategy.triplea.ai.pro.util.ProRecruitment;
import games.strategy.triplea.ai.pro.util.ProRedAid;
import games.strategy.triplea.ai.pro.util.ProScreening;
import games.strategy.triplea.ai.pro.util.ProStagedTechUtils;
import games.strategy.triplea.ai.pro.util.ProStrategicNaval;
import games.strategy.triplea.ai.pro.util.ProStrategicRail;
import games.strategy.triplea.ai.pro.util.ProTreaties;
import games.strategy.triplea.ai.pro.util.ProUpgradeUtils;
import games.strategy.triplea.ai.pro.util.ProUtils;
import games.strategy.triplea.ai.pro.util.ProWarAims;
import games.strategy.triplea.ai.pro.util.ProWarByMove;
import games.strategy.triplea.ai.pro.util.ProWarPlans;
import games.strategy.triplea.attachments.CanalAttachment;
import games.strategy.triplea.attachments.ICondition;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.TerritoryEffectAttachment;
import games.strategy.triplea.attachments.TriggerAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.Abilities;
import games.strategy.triplea.delegate.AbstractEndTurnDelegate;
import games.strategy.triplea.delegate.AbstractMoveDelegate;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.Alignment;
import games.strategy.triplea.delegate.Barbarossa;
import games.strategy.triplea.delegate.Blitzkrieg;
import games.strategy.triplea.delegate.BorderDefenses;
import games.strategy.triplea.delegate.BuildStages;
import games.strategy.triplea.delegate.Campaign;
import games.strategy.triplea.delegate.CapitalShipIncome;
import games.strategy.triplea.delegate.Capitals;
import games.strategy.triplea.delegate.ChineseConquests;
import games.strategy.triplea.delegate.ChineseWarlords;
import games.strategy.triplea.delegate.CityBombing;
import games.strategy.triplea.delegate.CivilWar;
import games.strategy.triplea.delegate.Control;
import games.strategy.triplea.delegate.ConvoyLines;
import games.strategy.triplea.delegate.ConvoyRaids;
import games.strategy.triplea.delegate.Dak;
import games.strategy.triplea.delegate.Declarations;
import games.strategy.triplea.delegate.DestroyerTransports;
import games.strategy.triplea.delegate.Diplomacy;
import games.strategy.triplea.delegate.DiplomacyDelegate;
import games.strategy.triplea.delegate.Eliminations;
import games.strategy.triplea.delegate.EndTurnDelegate;
import games.strategy.triplea.delegate.EscortsAndRaiders;
import games.strategy.triplea.delegate.EscortsAndRaiders.Role;
import games.strategy.triplea.delegate.Evolution;
import games.strategy.triplea.delegate.FactoryMoves;
import games.strategy.triplea.delegate.HomeCountryAlso;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Inefficiency;
import games.strategy.triplea.delegate.Influence;
import games.strategy.triplea.delegate.Interdiction;
import games.strategy.triplea.delegate.Kamikaze;
import games.strategy.triplea.delegate.LendLease;
import games.strategy.triplea.delegate.LowMorale;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.MinorAlignments;
import games.strategy.triplea.delegate.MonroeDoctrine;
import games.strategy.triplea.delegate.MoveDelegate;
import games.strategy.triplea.delegate.NarrowCrossings;
import games.strategy.triplea.delegate.NationFall;
import games.strategy.triplea.delegate.ObjectiveBonuses;
import games.strategy.triplea.delegate.ObjectivePlacements;
import games.strategy.triplea.delegate.Objectives;
import games.strategy.triplea.delegate.OriginalOwnerTracker;
import games.strategy.triplea.delegate.PairedAttacks;
import games.strategy.triplea.delegate.Passages;
import games.strategy.triplea.delegate.PlaceDelegate;
import games.strategy.triplea.delegate.PlacementLimits;
import games.strategy.triplea.delegate.PoliticsDelegate;
import games.strategy.triplea.delegate.PortAttacks;
import games.strategy.triplea.delegate.PurchaseDelegate;
import games.strategy.triplea.delegate.Recruitment;
import games.strategy.triplea.delegate.ScorchedEarth;
import games.strategy.triplea.delegate.Screening;
import games.strategy.triplea.delegate.ShipCrews;
import games.strategy.triplea.delegate.ShipLimits;
import games.strategy.triplea.delegate.ShipRepairs;
import games.strategy.triplea.delegate.SlowMobilization;
import games.strategy.triplea.delegate.SpecialProduction;
import games.strategy.triplea.delegate.SphereOfInfluence;
import games.strategy.triplea.delegate.StagedTechnology;
import games.strategy.triplea.delegate.StrategicNaval;
import games.strategy.triplea.delegate.StrategicRail;
import games.strategy.triplea.delegate.SupplyPaths;
import games.strategy.triplea.delegate.SurpriseAttack;
import games.strategy.triplea.delegate.Surrender;
import games.strategy.triplea.delegate.TechAdvance;
import games.strategy.triplea.delegate.TechTracker;
import games.strategy.triplea.delegate.TerritoryEffectHelper;
import games.strategy.triplea.delegate.Treaties;
import games.strategy.triplea.delegate.UndoableMove;
import games.strategy.triplea.delegate.UndoablePlacement;
import games.strategy.triplea.delegate.VictoryPoints;
import games.strategy.triplea.delegate.WarByMove;
import games.strategy.triplea.delegate.WarDiscount;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.battle.IBattle;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import games.strategy.triplea.delegate.battle.MustFightBattle;
import games.strategy.triplea.delegate.battle.PeaceAttacks;
import games.strategy.triplea.delegate.battle.ScrambleLogic;
import games.strategy.triplea.delegate.battle.StrategicBombingRaidBattle;
import games.strategy.triplea.delegate.battle.UnitBattleComparator;
import games.strategy.triplea.delegate.battle.steps.fire.CoastalArtilleryFire;
import games.strategy.triplea.delegate.battle.steps.fire.FiringGroup;
import games.strategy.triplea.delegate.battle.steps.fire.aa.FiringGroupSplitterAa;
import games.strategy.triplea.delegate.battle.steps.fire.general.FiringGroupSplitterGeneral;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import games.strategy.triplea.delegate.data.CasualtyList;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import games.strategy.triplea.delegate.data.DakChoice;
import games.strategy.triplea.delegate.data.FactoryMoveOption;
import games.strategy.triplea.delegate.data.InfluenceOption;
import games.strategy.triplea.delegate.data.RecruitmentOption;
import games.strategy.triplea.delegate.move.validation.AirMovementValidator;
import games.strategy.triplea.delegate.move.validation.MoveValidator;
import games.strategy.triplea.delegate.power.calculator.CombatValue;
import games.strategy.triplea.delegate.power.calculator.CombatValueBuilder;
import games.strategy.triplea.delegate.power.calculator.PowerStrengthAndRolls;
import games.strategy.triplea.delegate.remote.IAbstractPlaceDelegate;
import games.strategy.triplea.odds.calculator.AggregateResults;
import games.strategy.triplea.odds.calculator.ConcurrentBattleCalculator;
import games.strategy.triplea.odds.calculator.adapter.GameDataBattleAdapter;
import games.strategy.triplea.odds.calculator.context.model.BattleOptions;
import games.strategy.triplea.odds.calculator.context.model.BattleScenario;
import games.strategy.triplea.odds.calculator.context.model.Force;
import games.strategy.triplea.settings.ClientSetting;
import games.strategy.triplea.ui.mapdata.MapData;
import games.strategy.triplea.util.TuvCostsCalculator;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.tree.DefaultMutableTreeNode;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.Mockito;
import org.sonatype.goodies.prefs.memory.MemoryPreferences;
import org.triplea.java.collections.IntegerMap;
import org.triplea.util.Tuple;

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
 * <p>Optional {@code GW1936_ROUNDS} sets how many all-AI rounds to play (default 3; the game may
 * end sooner by the game end roll); {@code GW1936_AI=beta} plays them with the Hard Beta AI; {@code
 * GW1936_REPORT} names a file for the playtest report ({@link Gw1936Playtest}).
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

  private static PlayerTypes.Type hardBeta() {
    return new PlayerTypes.Type("Hard Beta (AI)") {
      @Override
      public Player newPlayerWithName(final String name) {
        return new ProAi(name, getLabel(), true);
      }
    };
  }

  @Test
  void allAiGameRunsWithoutErrors() {
    playAllAiGame(xml, rounds, System.getenv("GW1936_REPORT"));
  }

  /**
   * Plays an all-AI game of {@code xml} for {@code rounds} rounds, or until the game end roll ends
   * it, logs the summary and writes the playtest report to {@code report} (if not blank). Used by
   * {@link #allAiGameRunsWithoutErrors} and the milestone 8 playtests ({@link Gw1936Playtests}).
   */
  static void playAllAiGame(final Path xml, final int rounds, final String report) {
    playAllAiGame(xml, rounds, report, Set.of());
  }

  /**
   * As {@link #playAllAiGame(Path, int, String)}, with the {@code passive} seats left to a passive
   * person.
   */
  static void playAllAiGame(
      final Path xml, final int rounds, final String report, final Set<String> passive) {
    final PlayerTypes.Type ai =
        "beta".equals(System.getenv("GW1936_AI")) ? hardBeta() : PlayerTypes.PRO_AI;
    final ServerGame game =
        GameTestUtils.setUpGameWithAis(
            xml,
            passive.isEmpty()
                ? ai
                : new PlayerTypes.Type(ai.getLabel()) {
                  @Override
                  public Player newPlayerWithName(final String name) {
                    return passive.contains(name)
                        ? new Gw1936PassivePlayer(name)
                        : ai.newPlayerWithName(name);
                  }
                });
    game.setStopGameOnDelegateExecutionStop(true);
    // the game end roll ends the game through signalGameOver, which reads the client settings
    ClientSetting.setPreferences(new MemoryPreferences());
    final GameData data = game.getData();
    final Gw1936Playtest playtest = new Gw1936Playtest(data);
    try {
      while (!game.isGameOver()
          && !data.getEndRoundDelegate().isGameOver()
          && data.getSequence().getRound() <= rounds) {
        final GameStep step = data.getSequence().getStep();
        final int round = data.getSequence().getRound();
        final long started = System.nanoTime();
        game.runNextStep();
        playtest.step(step, System.nanoTime() - started, round);
      }
      final boolean over = game.isGameOver() || data.getEndRoundDelegate().isGameOver();
      log.info(
          "GW1936 all-AI game reached round {} (game over: {})",
          data.getSequence().getRound(),
          over);
      logSummary(data);
      playtest.write(
          report,
          over,
          (passive.isEmpty()
                  ? ""
                  : "Seats left to a passive person: " + String.join(", ", passive) + ". ")
              + (over ? "The game ended by the game end roll. " : "")
              + "Victory points: "
              + VictoryPoints.byAlliance(data)
              + ".");
      if (!over) {
        assertThat(data.getSequence().getRound()).isGreaterThan(rounds);
      }
      assertThat(stagePayments(game.getData()))
          .as("the AIs pay for their starting build queues")
          .isPositive();
      checkDeclarations(game.getData());
    } finally {
      // Resets ProAI's static battle calculator so later tests see the right GameData.
      game.stopGame();
    }
  }

  /**
   * Every recorded declaration of war is a war, and a nation that a Major Power declared war on is
   * at Full Production at once (rule 5.1).
   */
  private static void checkDeclarations(final GameData data) {
    final List<String> majors =
        List.of("Germany", "Italy", "Japan", "USSR", "Great_Britain", "France", "USA");
    for (final GamePlayer player : data.getPlayerList().getPlayers()) {
      final Set<GamePlayer> aligned = data.getRelationshipTracker().getAllies(player, false);
      if (!aligned.isEmpty()) {
        log.info("GW1936 summary: {} is Aligned with {}", player.getName(), aligned);
      }
      for (final GamePlayer target : PlayerAttachment.getDeclaredWarOn(player)) {
        log.info("GW1936 summary: {} declared war on {}", player.getName(), target.getName());
        assertThat(data.getRelationshipTracker().isAtWar(player, target)).isTrue();
        if (majors.contains(player.getName()) && majors.contains(target.getName())) {
          assertThat(PlayerAttachment.getIncomeShortfall(target))
              .as("%s declared war on %s", player.getName(), target.getName())
              .isZero();
        }
      }
      Control.controller(data, player)
          .ifPresent(
              c -> log.info("GW1936 summary: {} Controls {}", c.getName(), player.getName()));
      if (!PlayerAttachment.getAnnexedZones(player).isEmpty()) {
        log.info(
            "GW1936 summary: {} Annexed {}",
            player.getName(),
            PlayerAttachment.getAnnexedZones(player));
      }
    }
    // rules 6.1 to 6.4: treaties signed, declined, ended and traded under
    Collections.list(((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
        .stream()
        .map(Object::toString)
        .filter(
            s ->
                s.contains(" sign the ")
                    || s.contains(" declines to sign the ")
                    || s.contains(" ends the ")
                    || s.endsWith(": trade"))
        .forEach(s -> log.info("GW1936 summary: treaty: {}", s));
    // rule 4.5: what the controlled nations did in their own steps
    final Set<String> controlledSteps = new HashSet<>();
    for (final GameStep s : data.getSequence()) {
      if (s.getProperties().getProperty(GameStep.PropertyKeys.CONTROLLED_BY) != null) {
        controlledSteps.add(s.getName());
      }
    }
    final long events =
        Collections.list(
                ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
            .stream()
            .filter(n -> n instanceof Step s && controlledSteps.contains(s.getStepName()))
            .mapToLong(n -> ((DefaultMutableTreeNode) n).getChildCount())
            .sum();
    log.info("GW1936 summary: {} events in controlled nations' steps", events);
    // rule 3.3: the strategic objectives each nation holds, keeps or has lost
    for (final GamePlayer player : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = PlayerAttachment.get(player);
      if (pa == null || Objectives.of(player).isEmpty()) {
        continue;
      }
      log.info(
          "GW1936 summary: {} strategic objectives met {}, kept {}, lost {}, placed once {} ({}"
              + " points)",
          player.getName(),
          pa.getObjectivesMet(),
          pa.getObjectivesKept(),
          pa.getObjectivesLost(),
          pa.getObjectivesPlaced(),
          Objectives.points(player));
    }
    log.info(
        "GW1936 summary: {} strategic objective placements",
        events(data, " from its strategic objective "));
    log.info(
        "GW1936 summary: {} cheaper Capital Ship swaps, {} back to full price, {} technology"
            + " stages and {} units at another nation's factory from strategic objectives",
        events(data, " builds for less per stage by its strategic objective "),
        events(data, " builds at full price again: "),
        events(data, " up one stage from its strategic objective "),
        events(data, ", at a factory of "));
    log.info(
        "GW1936 summary: special abilities: {} Operation Barbarossa, {} attack limits, {} For the"
            + " Motherland discounts, {} Slow Mobilization ended, {} kamikaze attacks; records {}",
        events(data, " uses Operation Barbarossa: "),
        events(data, "-possessed land zone this Player Turn ("),
        events(data, " uses For the Motherland: "),
        events(data, " has been at war for one Player Turn: "),
        events(data, " Kamikaze attack in "),
        data.getPlayerList().getPlayers().stream()
            .map(PlayerAttachment::get)
            .filter(pa -> pa != null && !pa.getAbilitiesUsed().isEmpty())
            .map(pa -> pa.getAbilitiesUsed().toString())
            .toList());
    log.info(
        "GW1936 summary: surprise attacks: {}",
        Collections.list(
                ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
            .stream()
            .map(Object::toString)
            .filter(s -> s.contains("Surprise Attack"))
            .toList());
    final List<String> lines =
        Collections.list(
                ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
            .stream()
            .map(Object::toString)
            .toList();
    log.info(
        "GW1936 summary: city bombing: {} raids on cities, {} on other facilities; {}; {}",
        lines.stream().filter(s -> s.matches("Bombing raid in .* damage to unit: city.*")).count(),
        lines.stream()
            .filter(
                s ->
                    s.startsWith("Bombing raid in ")
                        && s.contains(" damage to unit: ")
                        && !s.matches(".* damage to unit: city.*"))
            .count(),
        lines.stream().filter(s -> s.contains(" IPP of its value to strategic bombing")).toList(),
        lines.stream().filter(s -> s.contains(" destroys the city of ")).toList());
    // milestone 7 step 10c: the Deutsches Afrika Korps (history lines) and the DAK units at the end
    log.info(
        "GW1936 summary: step 10c: {}; DAK units at the end: {}",
        lines.stream()
            .filter(s -> s.contains("Afrika Korps") || s.contains("by interdiction"))
            .toList(),
        data.getMap().getTerritories().stream()
            .flatMap(
                t ->
                    t.getUnits().stream()
                        .filter(Dak::isDak)
                        .map(u -> u.getType().getName() + " in " + t.getName()))
            .toList());
    // milestone 7 step 10b: the USSR's Factory Movement and Scorched Earth (history lines), and
    // where its factories stand at the end
    log.info(
        "GW1936 summary: step 10b: {}; Soviet factories at the end: {}",
        lines.stream()
            .filter(s -> s.contains("(Factory Movement") || s.contains("(Scorched Earth)"))
            .toList(),
        data.getMap().getTerritories().stream()
            .flatMap(
                t ->
                    t.getUnitCollection().stream()
                        .filter(
                            u ->
                                u.getOwner().getName().equals("USSR")
                                    && u.getType().getName().startsWith("factory_"))
                        .map(u -> u.getType().getName() + " in " + t.getName()))
            .toList());
    // milestone 7 step 10a: I Want You, Call to Arms, Inefficiency (history lines), and the
    // income the USSR's gains do not add yet; the British Home Country facilities in Canada
    log.info(
        "GW1936 summary: step 10a: {}; USSR gains not counted at the end: {} IPP; British"
            + " factories, dockyards and shipyards in Canada: {}",
        lines.stream()
            .filter(
                s ->
                    s.contains("I Want You")
                        || s.contains("Call to Arms")
                        || s.contains("at Full Production: from now on"))
            .toList(),
        Inefficiency.uncounted(data, data.getPlayerList().getPlayerId("USSR")),
        Abilities.of(data.getPlayerList().getPlayerId("Great_Britain"), "buildAlso").stream()
            .flatMap(a -> a.list("zones").stream())
            .map(n -> data.getMap().getTerritoryOrNull(n))
            .filter(Objects::nonNull)
            .flatMap(
                t ->
                    t.getUnitCollection().stream()
                        .filter(
                            u ->
                                List.of(
                                        "factory_medium",
                                        "factory_major",
                                        "dockyard_major",
                                        "shipyard_major")
                                    .contains(u.getType().getName()))
                        .map(u -> u.getType().getName() + " in " + t.getName()))
            .toList());
    // rule 15.1: the history nodes of Blitzkrieg (its use, the second sequence's steps), with the
    // number of entries under each
    log.info(
        "GW1936 summary: blitzkrieg: {}",
        Collections.list(
                ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
            .stream()
            .map(DefaultMutableTreeNode.class::cast)
            .filter(n -> n.toString().contains("Blitzkrieg"))
            .map(
                n ->
                    n
                        + " ("
                        + n.getLeafCount()
                        + ", "
                        + n.getPath()[Math.min(1, n.getLevel())]
                        + ")")
            .toList());
  }

  /** Stage payments made (rule 8.3): the purchase step's "... becomes ..." lines. */
  private static long stagePayments(final GameData data) {
    final long paid =
        Collections.list(
                ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
            .stream()
            .filter(n -> n.toString().contains("_queue") && n.toString().contains(" becomes "))
            .count();
    log.info("GW1936 summary: {} stage payments", paid);
    return paid;
  }

  /** Logs who is at war with whom, and territories and units per player. */
  private static long events(final GameData data, final String text) {
    return Collections.list(
            ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
        .stream()
        .filter(n -> n instanceof Event e && e.getDescription().contains(text))
        .count();
  }

  /** What convoy raids took, e.g. "Great_Britain loses 3 PUs from the Atlantic Line". */
  private static Map<String, Integer> convoyLosses(final GameData data) {
    final Map<String, Integer> losses = new java.util.TreeMap<>();
    final java.util.regex.Pattern loss =
        java.util.regex.Pattern.compile("(\\w+) loses (\\d+) PUs from the .*");
    Collections.list(((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
        .forEach(
            n -> {
              final java.util.regex.Matcher m = loss.matcher(n.toString());
              if (m.matches()) {
                losses.merge(m.group(1), Integer.parseInt(m.group(2)), Integer::sum);
              } else if (n.toString().startsWith("Sunk: ")) {
                losses.merge("submarines sunk (times)", 1, Integer::sum);
              } else if (n.toString().startsWith("Shot down: ")) {
                losses.merge("aircraft shot down (times)", 1, Integer::sum);
              }
            });
    return losses;
  }

  /**
   * The placements {@code player} made, by their events "... placed in ..." under its steps (KMT
   * and CCP have no factory: rules 12.2 and 15.2).
   */
  private static Map<String, Integer> placements(final GameData data, final String player) {
    final Map<String, Integer> out = new java.util.TreeMap<>();
    Collections.list(((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
        .stream()
        .filter(Event.class::isInstance)
        .filter(
            n ->
                n.getParent() instanceof Step s
                    && s.getPlayerId().map(p -> p.getName().equals(player)).orElse(false))
        .map(n -> ((Event) n).getDescription())
        .filter(d -> d.contains(" placed in "))
        .forEach(
            d -> {
              for (final String part : d.substring(0, d.indexOf(" placed in ")).split(", | and ")) {
                final String[] s = part.trim().split(" ", 2);
                if (s.length == 2 && s[0].matches("\\d+")) {
                  out.merge(s[1], Integer.parseInt(s[0]), Integer::sum);
                }
              }
            });
    return out;
  }

  /** Engagements of units on the move, e.g. "1 submarine owned by ... engages ...". */
  private static long engagements(final GameData data, final boolean bySubmarines) {
    return Collections.list(
            ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
        .stream()
        .filter(Event.class::isInstance)
        .map(n -> ((Event) n).getDescription())
        .filter(d -> d.contains(" engage") && d.contains(" moving into "))
        .filter(d -> d.substring(0, d.indexOf(" engage")).contains("submarine") == bySubmarines)
        .count();
  }

  private static void logSummary(final GameData data) {
    // upgrades used (rule 8.4): the place step's "... used in <territory>" events
    log.info("GW1936 summary: {} upgrade placements", events(data, " used in "));
    log.info(
        "GW1936 summary: {} Low Morale lines, {} International Red Aid deliveries, {} Chinese"
            + " factions ceased",
        Collections.list(
                ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
            .stream()
            .filter(n -> n.toString().contains("Low Morale"))
            .count(),
        events(data, "International Red Aid"),
        events(data, "no units left and ceases"));
    for (final String china : List.of("KMT", "CCP")) {
      log.info("GW1936 summary: {} placed {}", china, placements(data, china));
    }
    // rule 14.3.1: "... it evolves to a Major Power", with the round it happened in
    Collections.list(((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
        .stream()
        .filter(Event.class::isInstance)
        .filter(
            n ->
                ((Event) n).getDescription().contains("evolves to a Major Power")
                    || ((Event) n).getDescription().contains(" influence roll on ")
                    || ((Event) n).getDescription().contains("Aligns with Dadao"))
        .forEach(
            n ->
                log.info(
                    "GW1936 summary: {} ({}, {})",
                    ((Event) n).getDescription(),
                    n.getParent().getParent(),
                    n.getParent()));
    log.info(
        "GW1936 summary: {} moves into port, {} out of port, {} captures of ships in port",
        events(data, " went in port from "),
        events(data, " left port from "),
        events(data, " rolls for the captured ships in port "));
    log.info(
        "GW1936 summary: {} port attacks, {} scrambles, {} times out of a damaged port, {} events"
            + " of crews ready, {} of skeleton crews",
        events(data, " attacks the ships in port in "),
        events(data, " to defend against the attack in "),
        events(data, " out of the damaged port to "),
        events(data, "Crews of ships in port are ready"),
        events(data, "left with skeleton crews"));
    log.info(
        "GW1936 summary: {} times escorts designated, {} raiders, {} taken off, {} meetings with"
            + " them in combat",
        events(data, " designated as escorts"),
        events(data, " designated as raiders"),
        events(data, " taken off escort or raider designation"),
        events(data, " meets escorts or raiders in "));
    log.info(
        "GW1936 summary: {} convoy raids declared, {} made: {}",
        events(data, " will raid convoys in "),
        events(data, " raids convoys in "),
        convoyLosses(data));
    log.info(
        "GW1936 summary: {} Maritime Air Patrols started, {} lost without a landing spot, {} times"
            + " combat declined",
        events(data, " on Maritime Air Patrol in ") - events(data, " had no landing spot "),
        events(data, " had no landing spot "),
        events(data, " declines combat") + events(data, " decline combat"));
    log.info(
        "GW1936 summary: {} times movers engaged by submarines, {} by others",
        engagements(data, true),
        engagements(data, false));
    log.info(
        "GW1936 summary: {} screening battles won, {} lost",
        events(data, " won the screening battle in "),
        events(data, " lost the screening battle in "));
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
          "GW1936 summary: {} owns {} land zones and {} units, {} PUs, {} purchase options, "
              + "{} below Full Production",
          player.getName(),
          territories,
          units,
          player.getResources().getQuantity("PUs"),
          purchasable,
          PlayerAttachment.getIncomeShortfall(player));
      if (StagedTechnology.inUse(data) && !TechAdvance.getPlayerTechCategories(player).isEmpty()) {
        log.info(
            "GW1936 summary: {} technology: {}",
            player.getName(),
            StagedTechnology.options(data, player).stream()
                .filter(o -> o.stage() > 0)
                .map(o -> o.getName() + " " + o.stage() + "/" + o.stages())
                .toList());
      }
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
    final IntegerMap<UnitType> costs =
        new IntegerMap<>(java.util.Map.of(heavyArmor, 7, infantry, 3, tiger, 7));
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
    final IntegerMap<UnitType> costs =
        new IntegerMap<>(java.util.Map.of(heavyArmor, 7, infantry, 3));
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

    // the order of losses: units of one type are no longer all equal, and the order must still be
    // consistent (sorting fails otherwise)
    final List<Unit> army = new ArrayList<>();
    final Map<Unit, List<TerritoryEffect>> crossed = new HashMap<>();
    for (final String type :
        List.of("militia", "infantry", "artillery", "light_armor", "medium_armor", "fighter")) {
      final List<Unit> two = data.getUnitTypeList().getUnitTypeOrThrow(type).createTemp(2, germany);
      army.addAll(two);
      crossed.put(two.get(0), river);
    }
    final Comparator<Unit> losses =
        new UnitBattleComparator(
            new TuvCostsCalculator().getCostsForTuv(germany),
            data,
            combatValue(data, army, westernUkraine, true, crossed).buildWithNoUnitSupports(),
            true,
            false);
    assertThat(losses.compare(army.get(8), army.get(9)))
        .as("armor across the river is lost first")
        .isNegative();
    for (final Unit a : army) {
      for (final Unit b : army) {
        for (final Unit c : army) {
          if (losses.compare(a, b) <= 0 && losses.compare(b, c) <= 0) {
            assertThat(losses.compare(a, c)).as(a + ", " + b + ", " + c).isNotPositive();
          }
        }
      }
    }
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

  /**
   * Rule 13.2.6: Viipuri Province's fortification guards its border towards Leningrad. Attackers
   * from Leningrad meet the "fortified" border effect and the fortification's first-strike shots;
   * attackers from Karelia meet neither.
   */
  @Test
  void fortificationGuardsOnlyItsBorder() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory viipuri = data.getMap().getTerritoryOrNull("Viipuri Province");
    Assumptions.assumeTrue(viipuri != null, "the full map only");
    final Territory leningrad = data.getMap().getTerritoryOrNull("Leningrad");
    final Territory karelia = data.getMap().getTerritoryOrNull("Karelia");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final List<Unit> fromLeningrad = infantry.create(2, ussr);
    final List<Unit> fromKarelia = infantry.create(2, ussr);
    data.performChange(ChangeFactory.addUnits(leningrad, fromLeningrad));
    data.performChange(ChangeFactory.addUnits(karelia, fromKarelia));
    final List<Unit> attackers = new ArrayList<>(fromLeningrad);
    attackers.addAll(fromKarelia);
    assertThat(BorderDefenses.crossesEnemyFortification(leningrad, viipuri, ussr))
        .as("at peace with Finland: not an enemy fortification")
        .isFalse();
    declareWar(data, ussr, data.getPlayerList().getPlayerId("Finland"));
    assertThat(BorderDefenses.crossesEnemyFortification(leningrad, viipuri, ussr)).isTrue();
    assertThat(BorderDefenses.crossesEnemyFortification(karelia, viipuri, ussr)).isFalse();

    final MustFightBattle battle = headlessBattle(data, viipuri, ussr, attackers, List.of());
    assertThat(names(battle.getAttackerBorderEffects().get(fromLeningrad.get(0))))
        .contains("fortified");
    assertThat(names(battle.getAttackerBorderEffects().getOrDefault(fromKarelia.get(0), List.of())))
        .doesNotContain("fortified");
    final List<FiringGroup> fortFire =
        FiringGroupSplitterAa.of(BattleState.Side.DEFENSE).apply(battle).stream()
            .filter(g -> g.getFiringUnits().stream().anyMatch(u -> isType(u, "fortification")))
            .toList();
    assertThat(fortFire).hasSize(1);
    assertThat(fortFire.get(0).getTargetUnits()).containsExactlyInAnyOrderElementsOf(fromLeningrad);
  }

  /**
   * Rule 13.2.6: land units attacking Alsace-Lorraine across the Maginot Line (from Bavaria) take
   * double casualties, so they lose far more than when the Maginot Line is not there.
   */
  @Test
  void maginotLineDoublesAttackerCasualties() throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory alsace = data.getMap().getTerritoryOrNull("Alsace-Lorraine");
    Assumptions.assumeTrue(alsace != null, "the full map only");
    final Territory bavaria = data.getMap().getTerritoryOrNull("Bavaria");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final List<Unit> fromBavaria = infantry.create(12, germany);
    data.performChange(ChangeFactory.addUnits(bavaria, fromBavaria));
    final List<Unit> withMaginot = new ArrayList<>(alsace.getUnits());
    final List<Unit> withoutMaginot =
        withMaginot.stream().filter(u -> !isType(u, "maginot_line")).toList();
    assertThat(withoutMaginot).hasSize(withMaginot.size() - 1);

    declareWar(data, germany, france);
    final MustFightBattle battle = headlessBattle(data, alsace, germany, fromBavaria, List.of());
    assertThat(battle.getDoubleCasualtyUnits()).containsExactlyInAnyOrderElementsOf(fromBavaria);
    assertThat(names(battle.getAttackerBorderEffects().get(fromBavaria.get(0))))
        .contains("maginot");

    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    calculator.setGameData(data).get();
    calculator.setRetreatAfterRound(2);
    final double[] attackersLeft = new double[2];
    for (int i = 0; i < 2; i++) {
      attackersLeft[i] =
          calculator
              .calculate(
                  germany,
                  france,
                  alsace,
                  fromBavaria,
                  i == 0 ? withMaginot : withoutMaginot,
                  List.of(),
                  TerritoryEffectHelper.getEffects(alsace),
                  false,
                  500)
              .getAverageAttackingUnitsLeft();
    }
    calculator.setGameData(null);
    log.info(
        "GW1936 Maginot Line: {} attackers left with it, {} without",
        attackersLeft[0],
        attackersLeft[1]);
    assertThat(attackersLeft[0]).isLessThan(attackersLeft[1] - 1.5);
  }

  /**
   * Rule 13.2.7: Primorsky Krai's coastal artillery guards its border with sea zone P7. It fires at
   * ships bombarding from P7 (sinking some before they fire), not at ships bombarding from P2.
   */
  @Test
  void coastalArtilleryFiresAtShipsAcrossItsBorder() throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory primorsky = data.getMap().getTerritoryOrNull("Primorsky Krai");
    Assumptions.assumeTrue(primorsky != null, "the full map only");
    final Territory p7 = data.getMap().getTerritoryOrNull("P7");
    final Territory p2 = data.getMap().getTerritoryOrNull("P2");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final UnitType battlecruiser = data.getUnitTypeList().getUnitTypeOrThrow("battlecruiser");
    final List<Unit> inP7 = battlecruiser.create(3, japan);
    final List<Unit> inP2 = battlecruiser.create(3, japan);
    data.performChange(ChangeFactory.addUnits(p7, inP7));
    data.performChange(ChangeFactory.addUnits(p2, inP2));
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final List<Unit> landing = infantry.createTemp(1, japan);
    declareWar(data, japan, ussr);

    final MustFightBattle fromP7 = headlessBattle(data, primorsky, japan, landing, inP7);
    assertThat(new CoastalArtilleryFire(fromP7, fromP7).getAllStepDetails()).hasSize(1);
    final MustFightBattle fromP2 = headlessBattle(data, primorsky, japan, landing, inP2);
    assertThat(new CoastalArtilleryFire(fromP2, fromP2).getAllStepDetails()).isEmpty();

    // more infantry, to see what the bombardment kills
    final List<Unit> defenders = new ArrayList<>(primorsky.getUnits());
    defenders.addAll(infantry.createTemp(4, ussr));
    final List<Unit> withoutArtillery =
        defenders.stream().filter(u -> !isType(u, "coastal_artillery")).toList();
    assertThat(withoutArtillery).hasSize(defenders.size() - 1);
    final IntegerMap<UnitType> infantryOnly = new IntegerMap<>(java.util.Map.of(infantry, 1));
    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    calculator.setGameData(data).get();
    calculator.setRetreatAfterRound(1);
    final double[] defendersLeft = new double[2];
    for (int i = 0; i < 2; i++) {
      final AggregateResults results =
          calculator.calculate(
              japan,
              ussr,
              primorsky,
              landing,
              i == 0 ? defenders : withoutArtillery,
              inP7,
              TerritoryEffectHelper.getEffects(primorsky),
              false,
              2000);
      defendersLeft[i] =
          results.getAverageTuvOfUnitsLeftOver(infantryOnly, infantryOnly).getSecond();
    }
    calculator.setGameData(null);
    log.info(
        "GW1936 coastal artillery: {} defending infantry left with it, {} without",
        defendersLeft[0],
        defendersLeft[1]);
    // three shots at 3 sink 0.75 of the three battlecruisers on average, and each bombards at 3:
    // about 0.19 fewer infantry lost
    assertThat(defendersLeft[0]).isGreaterThan(defendersLeft[1] + 0.08);
  }

  /**
   * A fortification built later faces a border its owner picks, one per border: in Viipuri Province
   * the Leningrad border already has one, so a new one may face any other border, and the AI faces
   * the enemy. Cities and Special Fortification Areas take one per zone, and coastal artillery
   * needs the sea.
   */
  @Test
  void newBorderDefensesFaceAFreeBorder() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory viipuri = data.getMap().getTerritoryOrNull("Viipuri Province");
    Assumptions.assumeTrue(viipuri != null, "the full map only");
    final Territory leningrad = data.getMap().getTerritoryOrNull("Leningrad");
    final Territory karelia = data.getMap().getTerritoryOrNull("Karelia");
    final GamePlayer finland = data.getPlayerList().getPlayerId("Finland");
    final UnitType fortification = data.getUnitTypeList().getUnitTypeOrThrow("fortification");
    final UnitType coastalArtillery =
        data.getUnitTypeList().getUnitTypeOrThrow("coastal_artillery");

    final List<Territory> free =
        BorderDefenses.freeBorders(fortification, viipuri, viipuri.getUnits(), Map.of());
    assertThat(free).doesNotContain(leningrad).contains(karelia);
    assertThat(BorderDefenses.capacity(fortification, viipuri, viipuri.getUnits()))
        .isEqualTo(free.size());
    declareWar(data, finland, data.getPlayerList().getPlayerId("USSR"));
    assertThat(BorderFacingChoice.choose(fortification.create(finland), viipuri, free))
        .as("the AI faces the Soviet border")
        .isEqualTo(karelia);

    assertThat(BorderDefenses.isWholeZone(leningrad)).isTrue();
    assertThat(BorderDefenses.capacity(fortification, leningrad, leningrad.getUnits()))
        .as("Leningrad already has its one fortification")
        .isZero();
    assertThat(BorderDefenses.capacity(coastalArtillery, viipuri, viipuri.getUnits()))
        .as("any number of coastal artillery")
        .isEqualTo(-1);
    final Territory inland =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && !BorderDefenses.isWholeZone(t))
            .filter(t -> data.getMap().getNeighbors(t).stream().noneMatch(Territory::isWater))
            .findFirst()
            .orElseThrow();
    assertThat(BorderDefenses.capacity(coastalArtillery, inland, inland.getUnits())).isZero();
  }

  /**
   * Rule 10.8.3 on Picardy, attacked by sea from A23 and overland: the land units from the sea are
   * amphibious; armor sits out the first round (except when landed from an Attack Naval Transport);
   * amphibious land units other than marines take double casualties in round 1.
   */
  @Test
  void amphibiousAssaultsSortTheAttackers() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory picardy = data.getMap().getTerritoryOrNull("Picardy");
    Assumptions.assumeTrue(picardy != null, "the full map only");
    final Territory a23 = data.getMap().getTerritoryOrNull("A23");
    final Territory belgium = data.getMap().getTerritoryOrNull("Belgium");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, data.getPlayerList().getPlayerId("France"));
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final UnitType armor = data.getUnitTypeList().getUnitTypeOrThrow("medium_armor");
    final List<Unit> seaInfantry = infantry.create(2, germany);
    final List<Unit> marines =
        data.getUnitTypeList().getUnitTypeOrThrow("marines").create(1, germany);
    final List<Unit> seaArmor = armor.create(2, germany);
    final List<Unit> attackTransportArmor = armor.create(1, germany);
    final Unit attackTransport =
        data.getUnitTypeList()
            .getUnitTypeOrThrow("attack_naval_transport")
            .create(1, germany)
            .get(0);
    attackTransportArmor.get(0).setTransportedBy(attackTransport);
    final List<Unit> fromSea = new ArrayList<>(seaInfantry);
    fromSea.addAll(marines);
    fromSea.addAll(seaArmor);
    fromSea.addAll(attackTransportArmor);
    final List<Unit> inA23 = new ArrayList<>(fromSea);
    inA23.add(attackTransport);
    data.performChange(ChangeFactory.addUnits(a23, inA23));
    final List<Unit> fromBelgium = infantry.create(2, germany);
    data.performChange(ChangeFactory.addUnits(belgium, fromBelgium));
    final List<Unit> attackers = new ArrayList<>(fromSea);
    attackers.addAll(fromBelgium);

    final MustFightBattle battle = headlessBattle(data, picardy, germany, attackers, List.of());
    assertThat(battle.getAmphibiousAttackers()).containsExactlyInAnyOrderElementsOf(fromSea);
    assertThat(battle.getUnitsSittingOutRound()).containsExactlyInAnyOrderElementsOf(seaArmor);
    final List<Unit> doubled = new ArrayList<>(seaInfantry);
    doubled.addAll(seaArmor);
    doubled.addAll(attackTransportArmor);
    assertThat(battle.getDoubleCasualtyUnits()).containsExactlyInAnyOrderElementsOf(doubled);
    for (final BattleState.Side side : BattleState.Side.values()) {
      final List<Unit> inFire =
          FiringGroupSplitterGeneral.of(side, FiringGroupSplitterGeneral.Type.NORMAL, "fire")
              .apply(battle)
              .stream()
              .flatMap(
                  g ->
                      side == BattleState.Side.OFFENSE
                          ? g.getFiringUnits().stream()
                          : g.getTargetUnits().stream())
              .toList();
      assertThat(inFire).as(side + " fire").doesNotContainAnyElementsOf(seaArmor);
      assertThat(inFire).as(side + " fire").containsAll(seaInfantry);
    }
  }

  /**
   * Rule 10.8.3 in the battle calculator: the same force does far worse landing from the sea (armor
   * waits a round, double casualties in round 1) than attacking overland; and with only one
   * infantry landing first, the armor is lost whenever the infantry falls in round 1.
   */
  @Test
  void amphibiousAssaultsCostTheAttacker() throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory picardy = data.getMap().getTerritoryOrNull("Picardy");
    Assumptions.assumeTrue(picardy != null, "the full map only");
    final Territory a23 = data.getMap().getTerritoryOrNull("A23");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    declareWar(data, germany, france);
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final UnitType armor = data.getUnitTypeList().getUnitTypeOrThrow("medium_armor");
    final List<Unit> defenders = infantry.createTemp(5, france);
    // [force][0 = overland (off the map, so no border), 1 = by sea (in A23)]
    final int[][] mixes = {{6, 3}, {1, 4}};
    final List<List<List<Unit>>> forces = new ArrayList<>();
    for (final int[] mix : mixes) {
      final List<List<Unit>> ways = new ArrayList<>();
      for (int sea = 0; sea < 2; sea++) {
        final List<Unit> units = new ArrayList<>(infantry.create(mix[0], germany));
        units.addAll(armor.create(mix[1], germany));
        if (sea == 1) {
          data.performChange(ChangeFactory.addUnits(a23, units));
        }
        ways.add(units);
      }
      forces.add(ways);
    }
    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    calculator.setGameData(data).get();
    final double[][] wins = new double[2][2];
    for (int force = 0; force < 2; force++) {
      for (int sea = 0; sea < 2; sea++) {
        wins[force][sea] =
            calculator
                .calculate(
                    germany,
                    france,
                    picardy,
                    forces.get(force).get(sea),
                    defenders,
                    List.of(),
                    TerritoryEffectHelper.getEffects(picardy),
                    false,
                    1000)
                .getAttackerWinPercent();
      }
    }
    calculator.setGameData(null);
    log.info(
        "GW1936 amphibious: 6 infantry and 3 armor win {} by sea, {} overland; "
            + "1 infantry and 4 armor win {} by sea, {} overland",
        wins[0][1],
        wins[0][0],
        wins[1][1],
        wins[1][0]);
    assertThat(wins[0][1]).isLessThan(wins[0][0] - 0.1);
    assertThat(wins[1][1]).isLessThan(wins[1][0] - 0.3);
  }

  /**
   * Rule 10.8.3: with land units attacking overland as well, the amphibiously assaulting ones are
   * the first casualties, even though they cost more (mountain infantry from the sea, infantry
   * overland).
   */
  @Test
  void amphibiousUnitsAreTheFirstCasualties() throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory picardy = data.getMap().getTerritoryOrNull("Picardy");
    Assumptions.assumeTrue(picardy != null, "the full map only");
    final Territory a23 = data.getMap().getTerritoryOrNull("A23");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    declareWar(data, germany, france);
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final List<Unit> fromSea =
        data.getUnitTypeList().getUnitTypeOrThrow("mountain_infantry").create(4, germany);
    data.performChange(ChangeFactory.addUnits(a23, fromSea));
    final List<Unit> attackers = new ArrayList<>(fromSea);
    attackers.addAll(infantry.createTemp(4, germany));
    final List<Unit> defenders = infantry.createTemp(4, france);
    final IntegerMap<UnitType> infantryOnly = new IntegerMap<>(Map.of(infantry, 1));
    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    final double[] overlandLeft = new double[2];
    for (int i = 0; i < 2; i++) {
      data.getProperties().set("Amphibious Assaulting Units Are Casualties First", i == 0);
      calculator.setGameData(data).get();
      calculator.setRetreatAfterRound(1);
      overlandLeft[i] =
          calculator
              .calculate(
                  germany,
                  france,
                  picardy,
                  attackers,
                  defenders,
                  List.of(),
                  TerritoryEffectHelper.getEffects(picardy),
                  false,
                  1000)
              .getAverageTuvOfUnitsLeftOver(infantryOnly, infantryOnly)
              .getFirst();
    }
    calculator.setGameData(null);
    log.info(
        "GW1936 amphibious casualties first: {} overland infantry left with the rule, {} without",
        overlandLeft[0],
        overlandLeft[1]);
    assertThat(overlandLeft[0]).isGreaterThan(overlandLeft[1] + 0.5);
  }

  /**
   * Rule 1.7.7 on Helsinki, whose one land neighbour is Southern Finland: Helsinki is surrounded
   * once a Finnish enemy holds Southern Finland, unless an undamaged port stands in it. Surrounded,
   * it gives -1 defense to all defenders (aircraft too) and no vehicle penalty. (Its starting Minor
   * Shipyard would keep it from being surrounded, so the test removes it first.)
   */
  @Test
  void citiesAreSurroundedByEnemyNeighbours() throws Exception {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory helsinki = data.getMap().getTerritoryOrNull("Helsinki");
    Assumptions.assumeTrue(helsinki != null, "the full map only");
    final List<Unit> shipyards =
        helsinki.getMatches(u -> u.getType().getName().equals("shipyard_minor"));
    assertThat(shipyards).hasSize(1);
    helsinki.getUnitCollection().removeAll(shipyards);
    final Territory southernFinland = data.getMap().getTerritoryOrNull("Southern Finland");
    final GamePlayer finland = data.getPlayerList().getPlayerId("Finland");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    assertThat(names(List.copyOf(TerritoryEffectHelper.getEffects(helsinki))))
        .containsExactly("city");

    data.performChange(ChangeFactory.changeOwner(southernFinland, ussr));
    assertThat(TerritoryEffectHelper.isSurrounded(helsinki))
        .as("a Soviet neighbour at peace does not surround it")
        .isFalse();
    declareWar(data, ussr, finland);
    assertThat(TerritoryEffectHelper.isSurrounded(helsinki)).isTrue();
    assertThat(names(List.copyOf(TerritoryEffectHelper.getEffects(helsinki))))
        .containsExactly("city_surrounded");

    final Unit port = data.getUnitTypeList().getUnitTypeOrThrow("port_minor").create(finland);
    data.performChange(ChangeFactory.addUnits(helsinki, List.of(port)));
    assertThat(TerritoryEffectHelper.isSurrounded(helsinki)).as("an undamaged port").isFalse();
    port.setUnitDamage(1);
    assertThat(TerritoryEffectHelper.isSurrounded(helsinki)).as("a damaged port").isTrue();

    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final UnitType armor = data.getUnitTypeList().getUnitTypeOrThrow("medium_armor");
    final UnitType fighter = data.getUnitTypeList().getUnitTypeOrThrow("fighter");
    final List<Unit> defenders = new ArrayList<>(infantry.createTemp(1, finland));
    defenders.addAll(fighter.createTemp(1, finland));
    final List<Unit> attackers = armor.createTemp(1, ussr);
    final Collection<TerritoryEffect> surrounded = TerritoryEffectHelper.getEffects(helsinki);
    final Collection<TerritoryEffect> open = TerritoryEffectHelper.getUnsurroundedEffects(helsinki);
    for (final Unit defender : defenders) {
      final int base = defender.getUnitAttachment().getDefense(finland);
      assertThat(defenseValue(data, defender, defenders, surrounded))
          .as(defender.getType().getName() + " defending a surrounded city")
          .isEqualTo(base - 1);
    }
    data.performChange(
        ChangeFactory.unitPropertyChange(defenders.get(1), true, Unit.PropertyName.WAS_SCRAMBLED));
    assertThat(defenseValue(data, defenders.get(1), defenders, surrounded))
        .as("a fighter scrambled to a surrounded city")
        .isEqualTo(defenders.get(1).getUnitAttachment().getDefense(finland));
    assertThat(defenseValue(data, defenders.get(0), defenders, open))
        .isEqualTo(defenders.get(0).getUnitAttachment().getDefense(finland) + 1);
    final int armorAttack = attackers.get(0).getUnitAttachment().getAttack(ussr);
    assertThat(attackValue(data, attackers, surrounded)).isEqualTo(armorAttack);
    assertThat(attackValue(data, attackers, open)).isEqualTo(armorAttack - 2);

    final List<Unit> force = new ArrayList<>(infantry.createTemp(4, ussr));
    force.addAll(armor.createTemp(3, ussr));
    final List<Unit> garrison = new ArrayList<>(helsinki.getUnits());
    garrison.remove(port);
    garrison.addAll(infantry.createTemp(3, finland));
    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    calculator.setGameData(data).get();
    final double[] wins = new double[2];
    for (int i = 0; i < 2; i++) {
      wins[i] =
          calculator
              .calculate(
                  ussr,
                  finland,
                  helsinki,
                  force,
                  garrison,
                  List.of(),
                  i == 0 ? surrounded : open,
                  false,
                  1000)
              .getAttackerWinPercent();
    }
    calculator.setGameData(null);
    log.info("GW1936 surrounded city: attacker wins {} surrounded, {} not", wins[0], wins[1]);
    assertThat(wins[0]).isGreaterThan(wins[1] + 0.1);
  }

  private static int defenseValue(
      final GameData data,
      final Unit unit,
      final List<Unit> friends,
      final Collection<TerritoryEffect> effects) {
    return CombatValueBuilder.mainCombatValue()
        .enemyUnits(List.of())
        .friendlyUnits(friends)
        .side(BattleState.Side.DEFENSE)
        .gameSequence(data.getSequence())
        .supportAttachments(data.getUnitTypeList().getSupportRules())
        .lhtrHeavyBombers(false)
        .gameDiceSides(data.getDiceSides())
        .territoryEffects(effects)
        .build()
        .getPower()
        .getValue(unit);
  }

  private static int attackValue(
      final GameData data, final List<Unit> units, final Collection<TerritoryEffect> effects) {
    return CombatValueBuilder.mainCombatValue()
        .enemyUnits(List.of())
        .friendlyUnits(units)
        .side(BattleState.Side.OFFENSE)
        .gameSequence(data.getSequence())
        .supportAttachments(data.getUnitTypeList().getSupportRules())
        .lhtrHeavyBombers(false)
        .gameDiceSides(data.getDiceSides())
        .territoryEffects(effects)
        .build()
        .getPower()
        .getValue(units.get(0));
  }

  /**
   * Rules 5.1 and 5.2: nations start at their starting income, below Full Production. The USSR's
   * rearmament roll in January 1937 raises it; Germany declaring war on the USSR (through its
   * politics step) moves the USSR to Full Production and gives Great Britain and France the
   * increases their sheets list; declaring war on Poland gives both +2D12.
   */
  /**
   * Rule 12.1 on the full map: militia, colonial infantry, Foreign Legion and Gurkhas are placed
   * without a factory, within their limits; some units only inside or outside Home Country.
   */
  @Test
  void unitsArePlacedWithoutAFactory() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && !germany.getPlayerAttachment().getHomeCountry().isEmpty(),
        "the full map only");
    final UnitType militia = data.getUnitTypeList().getUnitTypeOrThrow("militia");
    final UnitType colonial = data.getUnitTypeList().getUnitTypeOrThrow("colonial_infantry");
    final UnitType legion = data.getUnitTypeList().getUnitTypeOrThrow("foreign_legion");
    final UnitType gurkhas = data.getUnitTypeList().getUnitTypeOrThrow("gurkhas");
    final UnitType tiger = data.getUnitTypeList().getUnitTypeOrThrow("tiger");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer fec = data.getPlayerList().getPlayerId("FEC");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");

    assertThat(germany.getPlayerAttachment().getHomeCountry())
        .extracting(Territory::getName)
        .containsExactlyInAnyOrder("Berlin", "Western Germany", "Eastern Germany", "Bavaria");
    final Territory berlin = territory(data, "Berlin");
    final Territory benares = territory(data, "Benares");
    final Territory calcutta = territory(data, "Calcutta");

    // militia: up to the zone's IPP (at least 1) per turn; no limit on the total in Home Country
    final Territory sovietZone =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(ussr))
            .filter(t -> TerritoryAttachment.getProduction(t) >= 2)
            .findFirst()
            .orElseThrow();
    assertThat(PlacementLimits.factorylessCapacity(militia, sovietZone, ussr, List.of(), true))
        .isEqualTo(TerritoryAttachment.getProduction(sovietZone));
    assertThat(PlacementLimits.factorylessCapacity(militia, sovietZone, ussr, List.of(), false))
        .as("not in a zone conquered this turn")
        .isZero();
    assertThat(PlacementLimits.factorylessCapacity(militia, berlin, ussr, List.of(), true))
        .as("not in another nation's zone")
        .isZero();
    // outside Home Country a Major Power holds at most IPP (at least 1) militia in a zone
    final Territory outside =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(germany))
            .filter(t -> !PlayerAttachment.isHomeCountry(germany, t))
            .findFirst()
            .orElseThrow();
    final int most = Math.max(1, TerritoryAttachment.getProduction(outside));
    outside.getUnitCollection().addAll(militia.create(most, germany));
    assertThat(PlacementLimits.factorylessCapacity(militia, outside, germany, List.of(), true))
        .as("%s is full", outside.getName())
        .isZero();
    assertThat(PlacementLimits.factorylessCapacity(militia, berlin, germany, List.of(), true))
        .isEqualTo(Math.max(1, TerritoryAttachment.getProduction(berlin)));

    // colonial infantry: outside Home Country, in Originally possessed zones with an IPP value
    assertThat(
            PlacementLimits.factorylessCapacity(
                colonial, territory(data, "London"), britain, List.of(), true))
        .isZero();
    final Territory colony =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(britain))
            .filter(t -> !PlayerAttachment.isHomeCountry(britain, t))
            .filter(t -> TerritoryAttachment.getProduction(t) > 0)
            .findFirst()
            .orElseThrow();
    assertThat(PlacementLimits.factorylessCapacity(colonial, colony, britain, List.of(), true))
        .isEqualTo(TerritoryAttachment.getProduction(colony));
    assertThat(colonial.getUnitAttachment().getMaxBuiltPerTurn()).isEqualTo(2);

    // Foreign Legion: zones with an IPP value
    data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && t.isOwnedBy(france))
        .forEach(
            t ->
                assertThat(PlacementLimits.factorylessCapacity(legion, t, france, List.of(), true))
                    .as("Foreign Legion in %s", t.getName())
                    .isEqualTo(TerritoryAttachment.getProduction(t) > 0 ? Integer.MAX_VALUE : 0));

    // Gurkhas: zones bordering the Himalayas
    assertThat(PlacementLimits.factorylessCapacity(gurkhas, benares, fec, List.of(), true))
        .isPositive();
    assertThat(PlacementLimits.factorylessCapacity(gurkhas, calcutta, fec, List.of(), true))
        .isZero();

    // Home-Country-only units built at factories
    assertThat(PlacementLimits.homeCountryAllows(tiger, berlin, germany)).isTrue();
    assertThat(PlacementLimits.homeCountryAllows(tiger, outside, germany)).isFalse();
    assertThat(PlacementLimits.unitIsPlacedWithoutFactory().test(tiger.create(germany))).isFalse();
  }

  /**
   * Rules 8.4 and 12.3 on the full map: upgrades are bought by the nations that may build what they
   * make, at most 2 a turn for militia and infantry, and turn a unit or facility into another where
   * it stands; an upgraded factory produces no more this turn; one that cannot be used stays held.
   */
  @Test
  void upgradesTurnUnitsWhereTheyStand() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && data.getUnitTypeList().getUnitType("upgrade_militia").isPresent(),
        "the full map only");
    final UnitType militia = data.getUnitTypeList().getUnitTypeOrThrow("militia");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final UnitType upgradeMilitia = data.getUnitTypeList().getUnitTypeOrThrow("upgrade_militia");
    final UnitType upgradeMotorized =
        data.getUnitTypeList().getUnitTypeOrThrow("upgrade_motorized");
    final UnitType upgradeMedium =
        data.getUnitTypeList().getUnitTypeOrThrow("upgrade_factory_medium");
    final UnitType upgradeMajor =
        data.getUnitTypeList().getUnitTypeOrThrow("upgrade_factory_major");
    assertThat(data.getProperties().get(Constants.UNPLACED_UNITS_LIVE, false)).isTrue();

    // bought at the rules' prices, by the nations that may build what they make
    final Resource pus = data.getResourceList().getResourceOrThrow("PUs");
    final Map<String, Integer> prices = new HashMap<>();
    germany
        .getProductionFrontier()
        .getRules()
        .forEach(r -> prices.put(r.getAnyResultKey().getName(), r.getCosts().getInt(pus)));
    assertThat(prices)
        .containsEntry("upgrade_militia", 2)
        .containsEntry("upgrade_motorized", 1)
        .containsEntry("upgrade_factory_medium", 7)
        .containsEntry("upgrade_factory_major", 6)
        .containsEntry("upgrade_port", 4)
        .containsEntry("upgrade_dockyard", 5)
        .containsEntry("upgrade_shipyard", 5);
    assertThat(upgradeMilitia.getUnitAttachment().getMaxBuiltPerTurn()).isEqualTo(2);
    assertThat(upgradeMotorized.getUnitAttachment().getMaxBuiltPerTurn()).isEqualTo(2);
    assertThat(
            data.getPlayerList().getPlayerId("KMT").getProductionFrontier().getRules().stream()
                .map(r -> r.getAnyResultKey().getName())
                .filter(n -> n.startsWith("upgrade_")))
        .as("KMT builds infantry but no motorized infantry")
        .containsExactly("upgrade_militia");

    // militia in Berlin: two of three upgraded this turn
    final Territory berlin = territory(data, "Berlin");
    berlin.getUnitCollection().addAll(militia.create(3, germany));
    final int militiaBefore = berlin.getUnitCollection().getUnitCount(militia, germany);
    final int infantryBefore = berlin.getUnitCollection().getUnitCount(infantry, germany);
    final ProPurchaseOptionMap options = new ProPurchaseOptionMap(germany, data);
    assertThat(ProUpgradeUtils.unitUpgrades(options.getUpgradeOptions(), germany))
        .extracting(o -> o.getUnitType().getName())
        .as("militia to infantry adds the most defence per IPP")
        .startsWith("upgrade_militia");
    assertThat(ProUpgradeUtils.wanted(data, germany, upgradeMilitia, t -> true)).isEqualTo(2);

    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    place.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    place.start();
    final List<Unit> tokens = upgradeMilitia.create(3, germany);
    germany.getUnitCollection().addAll(tokens);
    assertThat(ProUpgradeUtils.wanted(data, germany, upgradeMilitia, t -> true))
        .as("those held count")
        .isZero();
    assertThat(place.getPlaceableUnits(tokens, berlin).getUnits()).hasSize(2);
    assertThat(place.placeUnits(tokens.subList(0, 2), berlin)).isEmpty();
    assertThat(berlin.getUnitCollection().getUnitCount(militia, germany))
        .isEqualTo(militiaBefore - 2);
    assertThat(berlin.getUnitCollection().getUnitCount(infantry, germany))
        .isEqualTo(infantryBefore + 2);
    assertThat(place.getPlaceableUnits(tokens.subList(2, 3), berlin).getUnits())
        .as("at most 2 a turn")
        .isEmpty();

    // the Medium Factory in Eastern Germany becomes a Major one, producing 3 this turn
    final Territory easternGermany = territory(data, "Eastern Germany");
    final List<Unit> major = upgradeMajor.create(1, germany);
    germany.getUnitCollection().addAll(major);
    assertThat(place.placeUnits(major, easternGermany)).isEmpty();
    final Unit upgraded = easternGermany.getMatches(Matches.unitCanProduceUnits()).get(0);
    assertThat(upgraded.getType().getName()).isEqualTo("factory_major");
    assertThat(production(easternGermany, germany)).as("this turn").isEqualTo(3);
    data.performChange(
        ChangeFactory.unitPropertyChange(upgraded, -1, Unit.PropertyName.PRODUCTION_LIMIT));
    assertThat(production(easternGermany, germany)).as("next turn").isEqualTo(5);

    // a Medium Factory is Home Country only, so a Minor Factory outside it is not upgraded
    final Territory outside =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(germany))
            .filter(t -> !PlayerAttachment.isHomeCountry(germany, t))
            .findFirst()
            .orElseThrow();
    final UnitType minor = data.getUnitTypeList().getUnitTypeOrThrow("factory_minor");
    outside.getUnitCollection().addAll(minor.create(1, germany));
    assertThat(
            PlacementLimits.upgradeSources(
                upgradeMedium, outside, germany, outside.getUnits(), true))
        .isEmpty();

    // FEC's and ANZAC's units pass to Great Britain, so their upgrades reach British units
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer fec = data.getPlayerList().getPlayerId("FEC");
    final Territory calcutta = territory(data, "Calcutta");
    final List<Unit> british = infantry.create(1, britain);
    assertThat(PlacementLimits.upgradeSources(upgradeMotorized, calcutta, fec, british, true))
        .hasSize(1);
  }

  /**
   * Rules 8.6 and 12.2 on the full map: a dockyard repairs the Capital Ships beside it that stayed
   * there all turn, two hits a ship at most, within its repair slots. (The board's starting naval
   * facilities are not in the data yet, so the test builds one.)
   */
  @Test
  void dockyardsRepairCapitalShips() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && data.getUnitTypeList().getUnitType("dockyard_minor").isPresent(),
        "the full map only");
    final UnitType minor = data.getUnitTypeList().getUnitTypeOrThrow("dockyard_minor");
    final UnitType major = data.getUnitTypeList().getUnitTypeOrThrow("dockyard_major");
    final UnitType battleship = data.getUnitTypeList().getUnitTypeOrThrow("battleship");
    final UnitType damaged = data.getUnitTypeList().getUnitTypeOrThrow("battleship_damaged");
    final UnitType heavy = data.getUnitTypeList().getUnitTypeOrThrow("heavy_battleship");
    final UnitType heavyDamaged2 =
        data.getUnitTypeList().getUnitTypeOrThrow("heavy_battleship_damaged2");
    assertThat(minor.getUnitAttachment().getRepairSlots()).isEqualTo(1);
    assertThat(major.getUnitAttachment().getRepairSlots()).isEqualTo(5);
    assertThat(major.getUnitAttachment().getRepairsUnits().getInt(heavyDamaged2)).isEqualTo(2);

    // no starting yards; a sea zone beside Western Germany, emptied, and a Minor Dockyard there
    for (final Territory t : data.getMap().getTerritories()) {
      t.getUnitCollection()
          .removeAll(t.getMatches(u -> u.getUnitAttachment().getRepairSlots() > 0));
    }
    final Territory westernGermany = territory(data, "Western Germany");
    final Territory sea =
        data.getMap().getNeighbors(westernGermany, Matches.territoryIsWater()).iterator().next();
    sea.getUnitCollection().removeAll(sea.getUnits());
    westernGermany.getUnitCollection().addAll(minor.create(1, germany));
    final List<Unit> ships = damaged.create(2, germany);
    sea.getUnitCollection().addAll(ships);
    data.performChange(
        ChangeFactory.unitsHit(IntegerMap.of(Map.of(ships.get(0), 1, ships.get(1), 1)), List.of()));
    // where the AI sends a damaged ship: beside a yard with a slot not planned for another ship
    sea.getUnitCollection().removeAll(ships);
    assertThat(ShipRepairs.repairZones(data, germany, ships.get(0))).contains(sea);
    sea.getUnitCollection().addAll(ships);
    assertThat(ShipRepairs.repairZones(data, germany, ships.get(0)))
        .as("its one slot is planned")
        .isEmpty();

    ShipRepairs.repair(bridge(data, germany, 0), germany);
    assertThat(sea.getUnitCollection().getUnitCount(battleship)).as("one slot").isEqualTo(1);
    assertThat(sea.getUnitCollection().getUnitCount(damaged)).isEqualTo(1);
    final Unit repaired = sea.getMatches(Matches.unitIsOfType(battleship)).get(0);
    assertThat(repaired.getHits()).isZero();
    assertThat(repaired.getOwner()).isEqualTo(germany);

    // a Major Dockyard repairs both hits of a Heavy Battleship in one turn
    westernGermany.getUnitCollection().addAll(major.create(1, germany));
    final Unit wreck = heavyDamaged2.create(germany);
    sea.getUnitCollection().add(wreck);
    data.performChange(ChangeFactory.unitsHit(IntegerMap.of(Map.of(wreck, 2)), List.of()));
    ShipRepairs.repair(bridge(data, germany, 0), germany);
    assertThat(sea.getUnitCollection().getUnitCount(heavy)).isEqualTo(1);
    assertThat(sea.getUnitCollection().getUnitCount(damaged)).as("the minor's slot").isZero();
  }

  /**
   * The starting naval facilities (naval_facilities.toml) on the full map: each serves the sea
   * zones it is drawn on. Normandy's Major Shipyard is on A21, not A22, so a French battleship in
   * A22 waits for repairs.
   */
  @Test
  void startingNavalFacilitiesServeTheirSeaZones() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    Assumptions.assumeTrue(
        france != null && data.getUnitTypeList().getUnitType("shipyard_major").isPresent(),
        "the full map only");
    final Territory scotland = territory(data, "Scotland");
    final Function<String, List<String>> facings =
        type ->
            scotland.getUnits().stream()
                .filter(u -> u.getType().getName().equals(type))
                .map(
                    u ->
                        String.join(
                            ":", u.getSeaFacing().stream().map(Territory::getName).toList()))
                .sorted()
                .toList();
    assertThat(facings.apply("shipyard_major")).containsExactly("A17", "A4", "A6");
    assertThat(facings.apply("port_major")).containsExactly("A4:A6");
    final Unit gibraltar =
        territory(data, "Gibraltar").getUnits().stream()
            .filter(u -> u.getType().getName().equals("dockyard_major"))
            .findFirst()
            .orElseThrow();
    assertThat(BorderDefenses.describe(gibraltar, null)).contains("on sea zones A44 and M2");

    final UnitType battleship = data.getUnitTypeList().getUnitTypeOrThrow("battleship");
    final UnitType damaged = data.getUnitTypeList().getUnitTypeOrThrow("battleship_damaged");
    final Territory a21 = territory(data, "A21");
    final Territory a22 = territory(data, "A22");
    final List<Unit> ships = new ArrayList<>();
    for (final Territory sea : List.of(a21, a22)) {
      sea.getUnitCollection().removeAll(sea.getUnits());
      final Unit ship = damaged.create(france);
      sea.getUnitCollection().add(ship);
      ships.add(ship);
    }
    data.performChange(
        ChangeFactory.unitsHit(IntegerMap.of(Map.of(ships.get(0), 1, ships.get(1), 1)), List.of()));
    ShipRepairs.repair(bridge(data, france, 0), france);
    assertThat(a21.getUnitCollection().getUnitCount(battleship)).as("Normandy's shipyard").isOne();
    assertThat(a22.getUnitCollection().getUnitCount(damaged)).as("no French yard on A22").isOne();
  }

  /**
   * Rule 8.3 on the full map: the starting build queues, a battleship paid one stage a turn and
   * placed once finished, and a Major Factory built on the map, pushed back by bombing.
   */
  @Test
  void buildQueuesFollowTheSetupCharts() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && data.getUnitTypeList().getUnitType("battleship_queue3").isPresent(),
        "the full map only");
    final UnitType battleship = data.getUnitTypeList().getUnitTypeOrThrow("battleship");
    final UnitType battleship3 = data.getUnitTypeList().getUnitTypeOrThrow("battleship_queue3");
    final UnitType battleship2 = data.getUnitTypeList().getUnitTypeOrThrow("battleship_queue2");
    final UnitType submarine = data.getUnitTypeList().getUnitTypeOrThrow("submarine");
    final UnitType factory3 = data.getUnitTypeList().getUnitTypeOrThrow("factory_major_queue3");
    final UnitType factory2 = data.getUnitTypeList().getUnitTypeOrThrow("factory_major_queue2");

    // Germany's chart: a submarine at #1 (placed this turn) and a battleship at #3
    assertThat(germany.getUnitCollection().getUnitCount(submarine)).isEqualTo(1);
    assertThat(germany.getUnitCollection().getUnitCount(battleship3)).isEqualTo(1);
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    assertThat(japan.getUnitCollection().getUnits())
        .extracting(u -> u.getType().getName())
        .containsExactlyInAnyOrder("heavy_cruiser_queue2", "fleet_carrier_queue3");

    // a battleship costs 6 a stage: bought at #3, then two payments
    final Resource pus = data.getResourceList().getResourceOrThrow("PUs");
    final Map<String, ProductionRule> rules = new HashMap<>();
    germany
        .getProductionFrontier()
        .getRules()
        .forEach(r -> rules.put(r.getAnyResultKey().getName(), r));
    assertThat(rules.get("battleship_queue3").getCosts().getInt(pus)).isEqualTo(6);
    assertThat(rules.get("advance_battleship_queue3").getCosts().getInt(pus)).isEqualTo(6);
    assertThat(rules).doesNotContainKey("battleship");
    germany.getResources().addResource(pus, 100);

    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    purchase.start();
    final int before = germany.getResources().getQuantity(pus);
    assertThat(purchase.purchase(IntegerMap.of(Map.of(rules.get("advance_battleship_queue3"), 1))))
        .isNull();
    assertThat(germany.getResources().getQuantity(pus)).isEqualTo(before - 6);
    assertThat(germany.getUnitCollection().getUnitCount(battleship2)).isEqualTo(1);

    // held at #2 it cannot be placed; the submarine can
    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    place.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    place.start();
    final Territory sea =
        data.getMap().getTerritories().stream()
            .filter(
                t ->
                    t.isWater()
                        && !place
                            .getPlaceableUnits(
                                germany.getMatches(Matches.unitIsOfType(submarine)), t)
                            .getUnits()
                            .isEmpty())
            .findFirst()
            .orElseThrow();
    assertThat(
            place
                .getPlaceableUnits(germany.getMatches(Matches.unitIsOfType(battleship2)), sea)
                .getUnits())
        .isEmpty();
    place.end();
    purchase.end();

    // next turn the last payment finishes it, to be placed
    purchase.start();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(rules.get("advance_battleship_queue2"), 1))))
        .isNull();
    assertThat(germany.getUnitCollection().getUnitCount(battleship2)).isZero();
    final List<Unit> finished = germany.getMatches(Matches.unitIsOfType(battleship));
    assertThat(finished).hasSize(1);
    place.start();
    assertThat(place.getPlaceableUnits(finished, sea).getUnits()).hasSize(1);
    purchase.end();

    // a Major Factory under construction stands on the map (rule 13.2.1: "A zone can contain more
    // than one factory"), and is paid where it stands
    final Territory berlin = territory(data, "Berlin");
    purchase.start();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(rules.get("factory_major_queue3"), 1))))
        .isNull();
    final List<Unit> started = germany.getMatches(Matches.unitIsOfType(factory3));
    assertThat(place.placeUnits(started, berlin)).isEmpty();
    assertThat(berlin.getUnitCollection().getUnitCount(factory3)).isEqualTo(1);
    purchase.end();
    purchase.start();
    assertThat(
            purchase.purchase(IntegerMap.of(Map.of(rules.get("advance_factory_major_queue3"), 1))))
        .isNull();
    final Unit building = berlin.getMatches(Matches.unitIsOfType(factory2)).get(0);
    assertThat(building.getType().getUnitAttachment().getDamagePerBuildStage()).isEqualTo(3);
    assertThat(building.getType().getUnitAttachment().isAaForBombingThisUnitOnly()).isFalse();

    // rule 8.3.2's example: 5 damage at stage 2 puts it back at stage 3 with 2 damage
    damage(data, building, berlin, 5);
    BuildStages.pushBack(bridge(data, germany, 0), List.of(building), berlin);
    assertThat(berlin.getUnitCollection().getUnitCount(factory2)).isZero();
    final Unit back = berlin.getMatches(Matches.unitIsOfType(factory3)).get(0);
    assertThat(back.getUnitDamage()).isEqualTo(2);
  }

  /**
   * The national sheets' income increases for Capital Ships: each one Japan starts gives the USA
   * +1, each one Germany completes and places gives Great Britain +1 (rule 5.2: at once, up to Full
   * Production); other ships give nothing.
   */
  @Test
  void capitalShipsRaiseIncome() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && data.getUnitTypeList().getUnitType("battleship_queue3").isPresent(),
        "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    final UnitType battleship = data.getUnitTypeList().getUnitTypeOrThrow("battleship");
    final UnitType submarine = data.getUnitTypeList().getUnitTypeOrThrow("submarine");
    assertThat(CapitalShipIncome.isCapitalShip(battleship)).isTrue();
    assertThat(
            CapitalShipIncome.isCapitalShip(
                data.getUnitTypeList().getUnitTypeOrThrow("battleship_queue3")))
        .isTrue();
    assertThat(CapitalShipIncome.isCapitalShip(submarine)).isFalse();
    assertThat(PlayerAttachment.get(germany).getCapitalShipIncome())
        .containsExactly("complete:Great_Britain:1");
    assertThat(PlayerAttachment.get(japan).getCapitalShipIncome())
        .containsExactlyInAnyOrder("start:USA:1", "complete:FEC:1", "complete:USA:1");
    final int usaBefore = PlayerAttachment.getIncomeShortfall(usa);
    final int britainBefore = PlayerAttachment.getIncomeShortfall(britain);
    Assumptions.assumeTrue(usaBefore > 1 && britainBefore > 0, "below Full Production");
    final Resource pus = data.getResourceList().getResourceOrThrow("PUs");

    // Japan starts a battleship and a submarine: the USA +1
    final Map<String, ProductionRule> japanRules = new HashMap<>();
    japan
        .getProductionFrontier()
        .getRules()
        .forEach(r -> japanRules.put(r.getAnyResultKey().getName(), r));
    japan.getResources().addResource(pus, 100);
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(bridge(data, japan, 0));
    purchase.start();
    assertThat(
            purchase.purchase(
                IntegerMap.of(
                    Map.of(
                        japanRules.get("battleship_queue3"), 1,
                        japanRules.get("submarine"), 1))))
        .isNull();
    assertThat(PlayerAttachment.getIncomeShortfall(usa)).isEqualTo(usaBefore - 1);
    purchase.end();

    // Germany pays the last two stages of its battleship: nothing until it is placed
    final Map<String, ProductionRule> rules = new HashMap<>();
    germany
        .getProductionFrontier()
        .getRules()
        .forEach(r -> rules.put(r.getAnyResultKey().getName(), r));
    germany.getResources().addResource(pus, 100);
    purchase.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    purchase.start();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(rules.get("advance_battleship_queue3"), 1))))
        .isNull();
    purchase.end();
    purchase.start();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(rules.get("advance_battleship_queue2"), 1))))
        .isNull();
    purchase.end();
    assertThat(PlayerAttachment.getIncomeShortfall(britain)).isEqualTo(britainBefore);
    final List<Unit> finished = germany.getMatches(Matches.unitIsOfType(battleship));
    assertThat(finished).hasSize(1);

    // placed on the map: Great Britain +1
    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    place.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    place.start();
    final Territory sea =
        data.getMap().getTerritories().stream()
            .filter(t -> t.isWater() && !place.getPlaceableUnits(finished, t).getUnits().isEmpty())
            .findFirst()
            .orElseThrow();
    assertThat(place.placeUnits(finished, sea)).isEmpty();
    place.end();
    assertThat(PlayerAttachment.getIncomeShortfall(britain)).isEqualTo(britainBefore - 1);
    assertThat(PlayerAttachment.getIncomeShortfall(usa)).isEqualTo(usaBefore - 1);
  }

  /**
   * Rules 8.6 and 13.2.1 on the full map: damaged factories produce less or nothing, every facility
   * is repaired at 1 IPP per damage point, a repair raises production from the next turn, and
   * captured Major Factories work as Minor ones until their original owner takes them back.
   */
  @Test
  void factoriesAreDamagedRepairedAndCaptured() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && germany.getRepairFrontier() != null, "the full map only");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final Territory berlin = territory(data, "Berlin");
    final Territory easternGermany = territory(data, "Eastern Germany");
    final Unit major = berlin.getMatches(Matches.unitCanProduceUnits()).get(0);
    final Unit medium = easternGermany.getMatches(Matches.unitCanProduceUnits()).get(0);
    assertThat(major.getType().getName()).isEqualTo("factory_major");
    assertThat(medium.getType().getName()).isEqualTo("factory_medium");

    // a Major Factory produces 1 less per damage point; a Medium one is useless once damaged
    assertThat(production(berlin, germany)).isEqualTo(5);
    assertThat(production(easternGermany, germany)).isEqualTo(3);
    damage(data, major, berlin, 3);
    damage(data, medium, easternGermany, 1);
    assertThat(production(berlin, germany)).isEqualTo(2);
    assertThat(production(easternGermany, germany)).isZero();

    // every facility that can be damaged has a repair rule: 1 IPP per damage point
    final Map<UnitType, RepairRule> repairs = new HashMap<>();
    germany
        .getRepairFrontier()
        .getRules()
        .forEach(r -> repairs.put((UnitType) r.getAnyResultKey(), r));
    final List<UnitType> damageable =
        data.getUnitTypeList().stream().filter(t -> t.getUnitAttachment().canBeDamaged()).toList();
    assertThat(damageable)
        .extracting(UnitType::getName)
        .contains("factory_major_captured", "airbase", "port_minor", "shipyard_major");
    assertThat(repairs.keySet()).containsExactlyInAnyOrderElementsOf(damageable);
    final Resource pus = data.getResourceList().getResourceOrThrow("PUs");
    repairs.values().forEach(r -> assertThat(r.getCosts().getInt(pus)).isEqualTo(1));
    assertThat(data.getUnitTypeList().getUnitTypeOrThrow("port_minor").getUnitAttachment())
        .extracting(UnitAttachment::getMaxDamage, UnitAttachment::getMaxOperationalDamage)
        .containsExactly(1, 0);

    // a repair costs 1 IPP per point and counts from the next turn
    final IDelegateBridge bridge = bridge(data, germany, 0);
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(bridge);
    purchase.start();
    final int before = germany.getResources().getQuantity(pus);
    assertThat(
            purchase.purchaseRepair(
                Map.of(
                    major,
                    IntegerMap.of(Map.of(repairs.get(major.getType()), 3)),
                    medium,
                    IntegerMap.of(Map.of(repairs.get(medium.getType()), 1)))))
        .isNull();
    assertThat(germany.getResources().getQuantity(pus)).isEqualTo(before - 4);
    assertThat(production(berlin, germany)).as("this turn").isEqualTo(2);
    assertThat(production(easternGermany, germany)).as("this turn").isZero();
    purchase.end();
    purchase.start();
    assertThat(production(berlin, germany)).as("next turn").isEqualTo(5);
    assertThat(production(easternGermany, germany)).as("next turn").isEqualTo(3);

    // France captures Berlin: the Major Factory becomes a Minor one in its state of damage
    declareWar(data, germany, france);
    // the game's initialisation step records who owned each facility at the start
    data.performChange(OriginalOwnerTracker.addOriginalOwnerChange(major, germany));
    damage(data, major, berlin, 4);
    BattleTracker.captureOrDestroyUnits(berlin, france, france, bridge(data, france, 0), null);
    final Unit captured = berlin.getMatches(Matches.unitCanProduceUnits()).get(0);
    assertThat(captured.getType().getName()).isEqualTo("factory_major_captured");
    assertThat(captured.getOwner()).isEqualTo(france);
    assertThat(captured.getUnitDamage()).isEqualTo(4);
    assertThat(captured.getType().getUnitAttachment().getMaxDamage()).isEqualTo(20);
    assertThat(production(berlin, france)).as("a damaged Minor Factory").isZero();
    damage(data, captured, berlin, 0);
    assertThat(production(berlin, france)).isEqualTo(1);
    // Germany takes it back: a Major Factory again
    damage(data, captured, berlin, 4);
    BattleTracker.captureOrDestroyUnits(berlin, germany, germany, bridge, null);
    final Unit retaken = berlin.getMatches(Matches.unitCanProduceUnits()).get(0);
    assertThat(retaken.getType().getName()).isEqualTo("factory_major");
    assertThat(retaken.getOwner()).isEqualTo(germany);
    assertThat(production(berlin, germany)).isEqualTo(1);

    // the AI repairs factories once bombing leaves it short of production: its three Major
    // Factories at 5 damage produce nothing, so with 16 IPP (it could buy 8 militia) and at most
    // half on repairs it repairs one of them in full, which gives back 5
    final List<Unit> majors = new ArrayList<>();
    for (final Territory t :
        List.of(berlin, territory(data, "Western Germany"), territory(data, "Bavaria"))) {
      final Unit factory = t.getMatches(Matches.unitCanProduceUnits()).get(0);
      majors.add(factory);
      damage(data, factory, t, 5);
    }
    assertThat(germany.getResources().getQuantity(pus)).isEqualTo(16);
    final List<ProFacilityRepairUtils.Repair> plan = ProFacilityRepairUtils.plan(data, germany, 16);
    assertThat(plan).hasSize(1);
    assertThat(majors).contains(plan.get(0).unit());
    assertThat(plan.get(0).points()).isEqualTo(5);
  }

  private static int production(final Territory t, final GamePlayer player) {
    return UnitUtils.getProductionPotentialOfTerritory(t.getUnits(), t, player, true, true);
  }

  private static void damage(
      final GameData data, final Unit unit, final Territory t, final int damage) {
    data.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(unit, damage)), List.of(t)));
  }

  /**
   * Rule 1.11's example: Great Britain traces a Supply Path to Cape Town from its Major Shipyard in
   * Southern England on A21, three sea zones to the Major Dockyard in Gibraltar on A44, four to the
   * Minor Port in St. Helena on A53, and one more to Cape Town. Only those facilities are kept.
   */
  @Test
  void supplyPathsFollowTheRulebookExample() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(SupplyPaths.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Territory a21 = territory(data, "A21");
    final Territory gibraltar = territory(data, "Gibraltar");
    final Territory capeTown = territory(data, "Cape Town");
    for (final Territory t : data.getMap().getTerritories()) {
      t.getUnitCollection()
          .removeAll(
              t.getMatches(
                  u ->
                      u.getUnitAttachment().getSupplyRange() > 0
                          && !(t.getName().equals("Southern England")
                              && u.getSeaFacing().equals(List.of(a21)))
                          && !t.equals(gibraltar)
                          && !t.equals(capeTown)));
    }
    // the example's Minor Port in St. Helena (not among the board's starting facilities)
    final Territory stHelena = territory(data, "Saint Helena");
    final Unit port = data.getUnitTypeList().getUnitTypeOrThrow("port_minor").create(britain);
    stHelena.getUnitCollection().add(port);
    data.performChange(
        ChangeFactory.unitPropertyChange(
            port, List.of(territory(data, "A53")), Unit.PropertyName.SEA_FACING));

    SupplyPaths.Supply supply = SupplyPaths.of(data, britain);
    assertThat(supply.land()).contains(capeTown, gibraltar, stHelena);
    assertThat(supply.sea().stream().map(Territory::getName))
        .contains("A21", "A28", "A35", "A44", "A46", "A48", "A51", "A53", "A54");

    stHelena.getUnitCollection().remove(port);
    assertThat(SupplyPaths.of(data, britain).land())
        .as("Gibraltar's range ends at A53")
        .doesNotContain(capeTown);
    stHelena.getUnitCollection().add(port);

    // three German surface warships at war with Britain blockade A53 and the port on it
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory a53 = territory(data, "A53");
    a53.getUnitCollection()
        .addAll(data.getUnitTypeList().getUnitTypeOrThrow("destroyer").create(3, germany));
    supply = SupplyPaths.of(data, britain);
    assertThat(supply.blockaded()).contains(a53);
    assertThat(supply.land()).doesNotContain(capeTown, stHelena);
    a53.getUnitCollection().removeAll(a53.getMatches(u -> u.getOwner().equals(germany)));
    assertThat(SupplyPaths.of(data, britain).land()).contains(capeTown);

    data.getBattleDelegate().getBattleTracker().addToConquered(gibraltar);
    assertThat(SupplyPaths.of(data, britain).land())
        .as("Gibraltar taken this turn")
        .doesNotContain(gibraltar, capeTown);
  }

  /** Rule 1.11 by land, and through the Kiel canal as a river (rule 1.8), for Germany. */
  @Test
  void germanSupplyPathsByRailAndThroughTheKielCanal() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(SupplyPaths.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final SupplyPaths.Supply supply = SupplyPaths.of(data, germany);
    assertThat(supply.land().stream().map(Territory::getName))
        .contains("Berlin", "Western Germany", "Eastern Germany", "Königsberg", "Bavaria")
        .doesNotContain("Austria", "Netherlands", "West Poland");
    assertThat(supply.sea().stream().map(Territory::getName)).contains("A11", "A12");
    // railroads and rivers survive a copy of the game (saved games, the battle calculator)
    final GameData copy =
        games.strategy.engine.framework.GameDataUtils.cloneGameData(
                data, games.strategy.engine.framework.GameDataManager.Options.forSaveGame())
            .orElseThrow();
    assertThat(SupplyPaths.of(copy, copy.getPlayerList().getPlayerId("Germany")).land().size())
        .isEqualTo(supply.land().size());

    // only Eastern Germany's shipyard on A12, with a range of 1: A11 lies through the canal
    final Territory a11 = territory(data, "A11");
    final Territory easternGermany = territory(data, "Eastern Germany");
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.equals(easternGermany)) {
        t.getUnitCollection()
            .removeAll(t.getMatches(u -> u.getUnitAttachment().getSupplyRange() > 0));
      }
    }
    data.getUnitTypeList()
        .getUnitTypeOrThrow("shipyard_major")
        .getUnitAttachment()
        .setSupplyRange(1);
    assertThat(SupplyPaths.of(data, germany).sea()).contains(a11);
    data.getBattleDelegate().getBattleTracker().addToConquered(territory(data, "Western Germany"));
    assertThat(SupplyPaths.of(data, germany).sea())
        .as("the canal's zone taken this turn")
        .doesNotContain(a11);
  }

  /**
   * Rules 12.1, 12.3 and 13.2 on the full map: naval units are placed at shipyards, one a slot left
   * after repairs, Capital Ships only at a Major Shipyard; a factory places no ships; and outside
   * the Home Country, factories, shipyards and upgrades work only in a Supply Path.
   */
  @Test
  void navalUnitsArePlacedAtShipyardsInSupply() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(
        games.strategy.triplea.delegate.ShipyardProduction.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final UnitType destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    final UnitType battleship = data.getUnitTypeList().getUnitTypeOrThrow("battleship");
    final UnitType shipyardMinor = data.getUnitTypeList().getUnitTypeOrThrow("shipyard_minor");
    final UnitType factoryMinor = data.getUnitTypeList().getUnitTypeOrThrow("factory_minor");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final UnitType militia = data.getUnitTypeList().getUnitTypeOrThrow("militia");
    final UnitType upgradeMilitia = data.getUnitTypeList().getUnitTypeOrThrow("upgrade_militia");
    assertThat(battleship.getUnitAttachment().isCapitalShip()).isTrue();
    assertThat(destroyer.getUnitAttachment().isCapitalShip()).isFalse();
    final Territory westernGermany = territory(data, "Western Germany");
    final Territory easternGermany = territory(data, "Eastern Germany");
    final Territory konigsberg = territory(data, "Königsberg");
    final Territory a11 = territory(data, "A11");
    final Territory a12 = territory(data, "A12");

    // Western Germany: a Minor Shipyard on A11 for its Major one. Eastern Germany: its Medium
    // Factory and no shipyard. Königsberg, outside the Home Country: a Minor Factory, militia, and
    // no naval facility, so no Supply Path reaches it
    for (final Territory t : data.getMap().getTerritories()) {
      t.getUnitCollection()
          .removeAll(
              t.getMatches(
                  u ->
                      u.getUnitAttachment().getSupplyRange() > 0
                          || u.getUnitAttachment().isShipyard()));
    }
    final Unit yard = shipyardMinor.create(germany);
    westernGermany.getUnitCollection().add(yard);
    data.performChange(
        ChangeFactory.unitPropertyChange(yard, List.of(a11), Unit.PropertyName.SEA_FACING));
    konigsberg.getUnitCollection().addAll(factoryMinor.create(1, germany));
    konigsberg.getUnitCollection().addAll(militia.create(1, germany));
    easternGermany.getUnitCollection().addAll(militia.create(1, germany));
    assertThat(PlayerAttachment.isHomeCountry(germany, konigsberg)).isFalse();
    assertThat(SupplyPaths.of(data, germany).land()).doesNotContain(konigsberg);

    // the AI's purchases follow: one naval unit at Western Germany's shipyard, none at Eastern
    // Germany's factory, nothing at Königsberg
    final ProData proData = new ProData();
    proData.initializeSimulation(null, data, germany);
    final Map<Territory, games.strategy.triplea.ai.pro.data.ProPurchaseTerritory> ai =
        games.strategy.triplea.ai.pro.util.ProPurchaseUtils.findPurchaseTerritories(
            proData, germany);
    assertThat(ai.get(westernGermany).getRemainingUnitProduction(a11)).isEqualTo(1);
    assertThat(ai.get(westernGermany).getRemainingUnitProduction()).isPositive();
    assertThat(ai.get(easternGermany).getCanPlaceTerritories())
        .extracting(games.strategy.triplea.ai.pro.data.ProPlaceTerritory::getTerritory)
        .doesNotContain(a12);
    assertThat(ai.get(konigsberg).getRemainingUnitProduction()).isZero();
    assertThat(ProUpgradeUtils.wanted(data, germany, upgradeMilitia, konigsberg::equals))
        .as("no upgrades out of supply")
        .isZero();
    assertThat(ProUpgradeUtils.wanted(data, germany, upgradeMilitia, easternGermany::equals))
        .as("its two militia")
        .isEqualTo(2);

    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    place.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    place.start();
    final List<Unit> destroyers = destroyer.create(2, germany);
    final List<Unit> battleships = battleship.create(1, germany);
    final List<Unit> soldiers = infantry.create(1, germany);
    final List<Unit> tokens = upgradeMilitia.create(1, germany);
    for (final List<Unit> held : List.of(destroyers, battleships, soldiers, tokens)) {
      germany.getUnitCollection().addAll(held);
    }

    assertThat(place.getPlaceableUnits(destroyers, a11).getMaxUnits())
        .as("a Minor Shipyard's one slot")
        .isEqualTo(1);
    assertThat(place.getPlaceableUnits(battleships, a11).getErrorMessage())
        .isEqualTo("Capital Ships are placed at a Major Shipyard");
    assertThat(place.getPlaceableUnits(destroyers, a12).isError())
        .as("Eastern Germany's factory places no ships")
        .isTrue();

    // a slot used for a repair is not there for production
    data.performChange(
        ChangeFactory.unitPropertyChange(yard, 1, Unit.PropertyName.REPAIR_SLOTS_USED));
    assertThat(place.getPlaceableUnits(destroyers, a11).isError()).isTrue();
    data.performChange(
        ChangeFactory.unitPropertyChange(yard, 0, Unit.PropertyName.REPAIR_SLOTS_USED));
    assertThat(place.placeUnits(destroyers.subList(0, 1), a11)).isEmpty();
    assertThat(a11.getUnitCollection().containsAll(destroyers.subList(0, 1))).isTrue();
    assertThat(place.getPlaceableUnits(destroyers.subList(1, 2), a11).getMaxUnits())
        .as("the slot used")
        .isZero();
    assertThat(place.placeUnits(destroyers.subList(1, 2), a11)).isPresent();

    // out of supply outside the Home Country: no units placed, no upgrades
    assertThat(place.getPlaceableUnits(soldiers, konigsberg).getErrorMessage())
        .contains("not in a Supply Path");
    assertThat(place.getPlaceableUnits(tokens, konigsberg).getUnits()).isEmpty();
    assertThat(place.getPlaceableUnits(soldiers, easternGermany).getUnits())
        .as("in the Home Country")
        .hasSize(1);
    assertThat(place.getPlaceableUnits(tokens, easternGermany).getUnits()).hasSize(1);

    // a Major Shipyard places Capital Ships
    final Unit major = data.getUnitTypeList().getUnitTypeOrThrow("shipyard_major").create(germany);
    easternGermany.getUnitCollection().add(major);
    data.performChange(
        ChangeFactory.unitPropertyChange(major, List.of(a12), Unit.PropertyName.SEA_FACING));
    final PlaceDelegate next = new PlaceDelegate();
    next.initialize("place", "place");
    next.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    next.start();
    assertThat(next.getPlaceableUnits(battleships, a12).getMaxUnits()).isEqualTo(1);
    assertThat(next.placeUnits(battleships, a12)).isEmpty();
    assertThat(a12.getUnitCollection().containsAll(battleships)).isTrue();
  }

  /**
   * Rules 11.4 and 13.2 on the full map: facilities give +1 movement through a Supply Path, not
   * cumulative; a Major Power's surface ships out of Naval Supply have -1.
   */
  @Test
  void facilityBonusesAndNavalSupplyMovement() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(
        games.strategy.triplea.delegate.FacilityMovement.inUse(data)
            && games.strategy.triplea.Properties.getUnitsMayGiveBonusMovement(data.getProperties()),
        "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    assertThat(games.strategy.triplea.delegate.FacilityMovement.hasNavalSupplyPenalty(germany))
        .isTrue();
    assertThat(
            games.strategy.triplea.delegate.FacilityMovement.hasNavalSupplyPenalty(
                data.getPlayerList().getPlayerId("Mongolia")))
        .as("a Minor Power")
        .isFalse();
    final UnitType destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    final UnitType submarine = data.getUnitTypeList().getUnitTypeOrThrow("submarine");
    final UnitType fighter = data.getUnitTypeList().getUnitTypeOrThrow("fighter");
    final UnitType seaplane = data.getUnitTypeList().getUnitTypeOrThrow("seaplane");
    final UnitType airbase = data.getUnitTypeList().getUnitTypeOrThrow("airbase");
    final Territory berlin = territory(data, "Berlin");
    final Territory a11 = territory(data, "A11");
    final SupplyPaths.Supply supply = SupplyPaths.of(data, germany);
    final Territory farSea =
        data.getMap().getTerritories().stream()
            .filter(t -> t.isWater() && !supply.sea().contains(t) && !t.anyUnitsMatch(u -> true))
            .findFirst()
            .orElseThrow();

    // A11: Western Germany's Major Shipyard and Submarine Base; Berlin: an Airbase; far away, a
    // destroyer out of Naval Supply
    final Unit shipInA11 = destroyer.create(germany);
    final Unit subInA11 = submarine.create(germany);
    a11.getUnitCollection().addAll(List.of(shipInA11, subInA11));
    final Unit plane = fighter.create(germany);
    final Unit floatplane = seaplane.create(germany);
    berlin.getUnitCollection().addAll(List.of(plane, floatplane, airbase.create(germany)));
    final Unit adrift = destroyer.create(germany);
    farSea.getUnitCollection().add(adrift);

    final Function<Unit, Integer> bonus =
        u -> {
          data.performChange(
              games.strategy.triplea.delegate.FacilityMovement.giveBonusMovement(
                  data, germany, true, data.getMap().getTerritories()));
          return u.getBonusMovement();
        };
    assertThat(bonus.apply(shipInA11)).as("a Major Shipyard").isEqualTo(1);
    assertThat(bonus.apply(subInA11)).as("a Submarine Base").isEqualTo(1);
    assertThat(bonus.apply(plane)).as("an Airbase").isEqualTo(1);
    assertThat(bonus.apply(floatplane)).as("no Seaplane Base in Berlin").isZero();
    assertThat(bonus.apply(adrift)).as("out of Naval Supply").isEqualTo(-1);
    assertThat(adrift.getMovementLeft()).isEqualByComparingTo(BigDecimal.valueOf(2));
    assertThat(
            games.strategy.triplea.delegate.FacilityMovement.expectedMovement(
                data, adrift, farSea, supply))
        .as("the AI's estimate")
        .isEqualTo(2);

    // the Airbase out of supply: Berlin taken this turn
    data.getBattleDelegate().getBattleTracker().addToConquered(berlin);
    assertThat(bonus.apply(plane)).isZero();
    // a disabled Shipyard: its Submarine Base still serves A11's submarines
    final Territory westernGermany = territory(data, "Western Germany");
    for (final Unit yard : westernGermany.getMatches(u -> u.getUnitAttachment().isShipyard())) {
      damage(data, yard, westernGermany, 1);
    }
    assertThat(bonus.apply(shipInA11)).isZero();
    assertThat(bonus.apply(subInA11)).isEqualTo(1);
  }

  /**
   * Rules 11.2 and 11.2.1 on the full map: in non-combat movement, units that have not moved go any
   * distance by rail through zones held since the start of the turn, within each region's capacity
   * (Europe 4, the Soviet Union 2), a unit crossing regions using capacity in both; not across a
   * change of gauge without Improved Logistics, which adds 1 to every capacity.
   */
  @Test
  void strategicRailMovesWithinEachRegionsCapacity() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(StrategicRail.inUse(data), "the full map only");
    assertThat(StrategicRail.capacities(data))
        .containsEntry("Europe", 4)
        .containsEntry("Soviet Union", 2)
        .containsEntry("Asia", 1)
        .hasSize(7);
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final Territory bavaria = territory(data, "Bavaria");
    final Territory berlin = territory(data, "Berlin");
    final Territory easternGermany = territory(data, "Eastern Germany");
    final List<Unit> troops = infantry.create(8, germany);
    bavaria.getUnitCollection().addAll(troops);
    final Function<List<Unit>, java.util.Optional<String>> toEasternGermany =
        units ->
            moves.performMove(
                new MoveDescription(units, new Route(bavaria, berlin, easternGermany)));

    // one step is an ordinary move; two by rail, using all the units' movement
    assertThat(
            moves.performMove(
                new MoveDescription(troops.subList(0, 1), new Route(bavaria, berlin))))
        .isEmpty();
    assertThat(moves.getMovesMade().get(0).isStrategicRail()).isFalse();
    assertThat(toEasternGermany.apply(troops.subList(1, 4))).isEmpty();
    assertThat(moves.getMovesMade().get(1).isStrategicRail()).isTrue();
    assertThat(troops.get(1).getMovementLeft()).isNotPositive();
    assertThat(easternGermany.getUnits()).contains(troops.get(1));
    assertThat(StrategicRail.left(data, germany, moves.getMovesMade())).containsEntry("Europe", 1);
    assertThat(toEasternGermany.apply(troops.subList(4, 6))).as("Europe's capacity").isPresent();
    assertThat(toEasternGermany.apply(troops.subList(4, 5))).isEmpty();
    assertThat(toEasternGermany.apply(troops.subList(5, 6))).as("Europe's capacity").isPresent();
    assertThat(
            moves.performMove(
                new MoveDescription(
                    troops.subList(1, 2), new Route(easternGermany, berlin, bavaria))))
        .as("a unit that has moved")
        .isPresent();

    // through West Poland, held since the start of the turn, to Königsberg; not if taken this turn
    final GameData fresh = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germans = fresh.getPlayerList().getPlayerId("Germany");
    fresh.getSequence().setRoundAndStep(1, "Non Combat Move", germans);
    final MoveDelegate delegate = (MoveDelegate) fresh.getMoveDelegate();
    delegate.setDelegateBridgeAndPlayer(bridge(fresh, germans, 0));
    for (final String name : List.of("West Poland", "Latvia", "Estonia", "Leningrad")) {
      final Territory t = territory(fresh, name);
      fresh.performChange(ChangeFactory.changeOwner(t, germans));
      t.getUnitCollection().removeAll(t.getUnits());
    }
    final List<Unit> army = infantry.create(8, germans);
    territory(fresh, "Eastern Germany").getUnitCollection().addAll(army);
    final Route toKonigsberg =
        new Route(
            territory(fresh, "Eastern Germany"),
            territory(fresh, "West Poland"),
            territory(fresh, "Königsberg"));
    fresh.getBattleDelegate().getBattleTracker().addToConquered(territory(fresh, "West Poland"));
    assertThat(delegate.performMove(new MoveDescription(army.subList(0, 1), toKonigsberg)))
        .as("West Poland taken this turn")
        .isPresent();
    fresh.getBattleDelegate().getBattleTracker().clear();
    assertThat(delegate.performMove(new MoveDescription(army.subList(0, 1), toKonigsberg)))
        .isEmpty();

    // Latvia to Leningrad: a change of gauge, and from Europe into the Soviet Union
    final List<Unit> baltic = infantry.create(4, germans);
    final Territory latvia = territory(fresh, "Latvia");
    latvia.getUnitCollection().addAll(baltic);
    final Route toLeningrad =
        new Route(latvia, territory(fresh, "Estonia"), territory(fresh, "Leningrad"));
    assertThat(delegate.performMove(new MoveDescription(baltic.subList(0, 1), toLeningrad)))
        .as("a change of gauge")
        .isPresent();
    final TechAdvance logistics =
        TechAdvance.getTechAdvances(fresh.getTechnologyFrontier()).stream()
            .filter(a -> a.getName().equals("Improved Logistics"))
            .findFirst()
            .orElseThrow();
    TechTracker.addAdvance(germans, bridge(fresh, germans, 0), logistics);
    assertThat(StrategicRail.capacity(fresh, germans, "Soviet Union")).isEqualTo(3);
    assertThat(delegate.performMove(new MoveDescription(baltic.subList(0, 3), toLeningrad)))
        .isEmpty();
    assertThat(StrategicRail.left(fresh, germans, delegate.getMovesMade()))
        .as("Europe 5 less 1 and 3; the Soviet Union 3 less 3")
        .containsEntry("Europe", 1)
        .containsEntry("Soviet Union", 0);
    assertThat(delegate.performMove(new MoveDescription(baltic.subList(3, 4), toLeningrad)))
        .isPresent();
  }

  /**
   * The AI's Strategic Rail Movement: at war with Japan, the USSR rails idle units from behind the
   * front to its zones facing Japan's army in Manchuria, within the Soviet Union's capacity of 2.
   */
  @Test
  void aiMovesRearUnitsByRailToTheFront() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(StrategicRail.inUse(data), "the full map only");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    declareWar(data, ussr, japan);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", ussr);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, ussr, 0));
    territory(data, "Northern Manchuria")
        .getUnitCollection()
        .addAll(data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(10, japan));

    assertThat(ProStrategicRail.move(data, ussr, moves)).isTrue();
    final List<UndoableMove> rail =
        moves.getMovesMade().stream().filter(UndoableMove::isStrategicRail).toList();
    assertThat(rail.stream().mapToInt(m -> m.getUnits().size()).sum()).isEqualTo(2);
    for (final UndoableMove move : rail) {
      assertThat(
              data.getMap().getNeighbors(move.getEnd()).stream()
                  .anyMatch(t -> t.isOwnedBy(japan) && !t.isWater()))
          .as("%s faces Japan", move.getEnd())
          .isTrue();
      assertThat(
              data.getMap().getDistance(move.getStart(), move.getEnd(), Matches.territoryIsLand()))
          .isGreaterThanOrEqualTo(2);
    }
  }

  /**
   * Rule 11.4.2 and its example: a British naval transport leaves Gibraltar's sea zone (A44) with
   * an infantry, takes on another at Sierra Leone (A48) and goes on through A51 to A53, four sea
   * zones in all; it may unload at Saint Helena's port (added: the board has none) but not in
   * Southwest Africa, which has no Naval Facility.
   */
  @Test
  void strategicNavalMovementFollowsTheRulesExample() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(StrategicNaval.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    assertThat(StrategicNaval.capacity(data, britain)).isEqualTo(3);
    assertThat(StrategicNaval.capacity(data, data.getPlayerList().getPlayerId("USA"))).isEqualTo(4);
    assertThat(StrategicNaval.capacity(data, data.getPlayerList().getPlayerId("FEC")))
        .as("shared with Great Britain, which moves the Commonwealth's units")
        .isZero();
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, britain, 0));
    final UnitType transportType = data.getUnitTypeList().getUnitTypeOrThrow("naval_transport");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final Territory gibraltar = territory(data, "Gibraltar");
    final Territory sierraLeone = territory(data, "Sierra Leone");
    final Territory saintHelena = territory(data, "Saint Helena");
    final Territory a44 = territory(data, "A44");
    final Territory a48 = territory(data, "A48");
    final Territory a53 = territory(data, "A53");
    saintHelena
        .getUnitCollection()
        .addAll(data.getUnitTypeList().getUnitTypeOrThrow("port_minor").create(1, britain));
    final Unit transport = transportType.create(britain);
    a44.getUnitCollection().add(transport);
    final Unit first = infantry.create(britain);
    final Unit second = infantry.create(britain);
    gibraltar.getUnitCollection().add(first);
    sierraLeone.getUnitCollection().add(second);

    assertThat(
            moves.performMove(
                new MoveDescription(
                    List.of(first), new Route(gibraltar, a44), Map.of(first, transport))))
        .isEmpty();
    // to Sierra Leone: within the transport's own movement, an ordinary move
    assertThat(
            moves.performMove(
                new MoveDescription(
                    List.of(transport, first), new Route(a44, territory(data, "A46"), a48))))
        .isEmpty();
    assertThat(moves.getMovesMade().get(1).isStrategicNaval()).isFalse();
    assertThat(
            moves.performMove(
                new MoveDescription(
                    List.of(second), new Route(sierraLeone, a48), Map.of(second, transport))))
        .isEmpty();
    // on through A51 to A53: beyond its movement, by Strategic Naval Movement
    assertThat(
            moves.performMove(
                new MoveDescription(
                    List.of(transport, first, second),
                    new Route(a48, territory(data, "A51"), a53))))
        .isEmpty();
    assertThat(moves.getMovesMade().get(3).isStrategicNaval()).isTrue();
    assertThat(a53.getUnits()).contains(transport, first, second);
    assertThat(StrategicNaval.left(data, britain, moves.getMovesMade()))
        .as("the transport and its two infantry")
        .isZero();
    assertThat(
            moves.performMove(
                new MoveDescription(
                    List.of(first), new Route(a53, territory(data, "Southwest Africa")))))
        .as("no Naval Facility in Southwest Africa")
        .isPresent();
    assertThat(
            moves.performMove(
                new MoveDescription(List.of(first, second), new Route(a53, saintHelena))))
        .isEmpty();
    assertThat(saintHelena.getUnits()).contains(first, second);
  }

  /**
   * Rule 11.4.2's limits: the start beside a major Naval Facility, transports that have not moved,
   * the four sea zones, enemy warships on the way, the capacity, and Improved Logistics' +2
   * capacity and +1 range.
   */
  @Test
  void strategicNavalMovementLimits() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(StrategicNaval.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, britain, 0));
    final UnitType transportType = data.getUnitTypeList().getUnitTypeOrThrow("naval_transport");
    final Territory a44 = territory(data, "A44");
    final Territory a46 = territory(data, "A46");
    final Territory a48 = territory(data, "A48");
    final Territory a50 = territory(data, "A50");
    final Territory a51 = territory(data, "A51");
    final Territory a53 = territory(data, "A53");
    territory(data, "Saint Helena")
        .getUnitCollection()
        .addAll(data.getUnitTypeList().getUnitTypeOrThrow("port_minor").create(1, britain));
    final List<Unit> transports = transportType.create(6, britain);
    a44.getUnitCollection().addAll(transports.subList(0, 5));
    a46.getUnitCollection().add(transports.get(5));
    final Route toSaintHelena = new Route(a44, a46, a48, a51, a53);

    assertThat(
            moves.performMove(
                new MoveDescription(List.of(transports.get(5)), new Route(a46, a48, a51, a53))))
        .as("A46 has no major Naval Facility")
        .isPresent();
    data.performChange(
        ChangeFactory.unitPropertyChange(
            transports.get(0), BigDecimal.ONE, Unit.PropertyName.ALREADY_MOVED));
    assertThat(moves.performMove(new MoveDescription(List.of(transports.get(0)), toSaintHelena)))
        .as("a transport that has moved")
        .isPresent();
    assertThat(
            moves.performMove(
                new MoveDescription(
                    List.of(transports.get(1)), new Route(a44, a46, a48, a51, a53, a50))))
        .as("five sea zones, and A50 has no facility")
        .isPresent();

    // enemy warships in A51 and A50 close both ways to A53
    declareWar(data, britain, germany);
    final UnitType destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    final Unit inA51 = destroyer.create(germany);
    final Unit inA50 = destroyer.create(germany);
    a51.getUnitCollection().add(inA51);
    a50.getUnitCollection().add(inA50);
    assertThat(moves.performMove(new MoveDescription(List.of(transports.get(1)), toSaintHelena)))
        .as("enemy warships in A50 and A51")
        .isPresent();
    a50.getUnitCollection().remove(inA50);
    assertThat(moves.performMove(new MoveDescription(List.of(transports.get(1)), toSaintHelena)))
        .as("round A51 by A50")
        .isEmpty();
    assertThat(moves.getMovesMade().get(0).getRoute().getAllTerritories()).contains(a50);
    a51.getUnitCollection().remove(inA51);

    // capacity 3: two more transports, not three
    assertThat(moves.performMove(new MoveDescription(transports.subList(2, 4), toSaintHelena)))
        .isEmpty();
    assertThat(moves.performMove(new MoveDescription(List.of(transports.get(4)), toSaintHelena)))
        .as("the capacity of 3 is used")
        .isPresent();
    final TechAdvance logistics =
        TechAdvance.getTechAdvances(data.getTechnologyFrontier()).stream()
            .filter(a -> a.getName().equals("Improved Logistics"))
            .findFirst()
            .orElseThrow();
    TechTracker.addAdvance(britain, bridge(data, britain, 0), logistics);
    assertThat(StrategicNaval.capacity(data, britain)).isEqualTo(5);
    assertThat(StrategicNaval.range(data, britain)).isEqualTo(5);
    assertThat(moves.performMove(new MoveDescription(List.of(transports.get(4)), toSaintHelena)))
        .isEmpty();
  }

  /**
   * The AI's Strategic Naval Movement: at war with Italy, Great Britain ships idle infantry from
   * Kuwait's Major Port (sea zone I6), far behind the front, to Tanganyika, which faces Italy's
   * army in Italian Somaliland, and unloads them there.
   */
  @Test
  void aiShipsRearUnitsByStrategicNavalMovement() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(StrategicNaval.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    declareWar(data, britain, italy);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, britain, 0));
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    territory(data, "Italian Somaliland").getUnitCollection().addAll(infantry.create(10, italy));
    final Territory kuwait = territory(data, "Kuwait");
    final Territory tanganyika = territory(data, "Tanganyika");
    final List<Unit> troops = infantry.create(3, britain);
    kuwait.getUnitCollection().addAll(troops);
    final Unit transport =
        data.getUnitTypeList().getUnitTypeOrThrow("naval_transport").create(britain);
    territory(data, "I6").getUnitCollection().add(transport);

    assertThat(ProStrategicNaval.move(data, britain, moves)).isTrue();
    final List<UndoableMove> naval =
        moves.getMovesMade().stream().filter(UndoableMove::isStrategicNaval).toList();
    assertThat(naval).hasSize(1);
    assertThat(naval.get(0).getUnits()).contains(transport).hasSize(3);
    assertThat(tanganyika.getUnits().stream().filter(troops::contains).count())
        .as("two infantry landed in Tanganyika")
        .isEqualTo(2);
    assertThat(StrategicNaval.left(data, britain, moves.getMovesMade())).isZero();
  }

  /**
   * Rule 1.9 in non-combat movement: infantry-class units cross the North Channel (Northern Ireland
   * - Scotland, capacity 2) as if the land zones were adjacent, as their whole move; armor may not;
   * enemy surface warships or submarines in A17 close it; the capacity counts the turn's crossings,
   * and undoing one gives its places back.
   */
  @Test
  void infantryCrossNarrowCrossings() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(NarrowCrossings.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, britain, 0));
    final Territory ireland = territory(data, "Northern Ireland");
    final Territory scotland = territory(data, "Scotland");
    final Territory a17 = territory(data, "A17");
    final List<Unit> infantry =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(3, britain);
    final Unit armor = data.getUnitTypeList().getUnitTypeOrThrow("medium_armor").create(britain);
    ireland.getUnitCollection().addAll(infantry);
    ireland.getUnitCollection().add(armor);
    final Route across = new Route(ireland, a17, scotland);

    assertThat(moves.performMove(new MoveDescription(List.of(armor), across)))
        .as("armor is not infantry-class")
        .isPresent();
    declareWar(data, britain, germany);
    final Unit destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer").create(germany);
    a17.getUnitCollection().add(destroyer);
    assertThat(moves.performMove(new MoveDescription(infantry.subList(0, 2), across)))
        .as("an enemy destroyer in A17")
        .hasValueSatisfying(e -> assertThat(e).contains("close"));
    a17.getUnitCollection().remove(destroyer);
    final Unit submarine = data.getUnitTypeList().getUnitTypeOrThrow("submarine").create(germany);
    a17.getUnitCollection().add(submarine);
    assertThat(moves.performMove(new MoveDescription(infantry.subList(0, 2), across)))
        .as("an enemy submarine in A17, not submerged")
        .isPresent();
    a17.getUnitCollection().remove(submarine);

    assertThat(moves.performMove(new MoveDescription(infantry.subList(0, 2), across))).isEmpty();
    final UndoableMove crossed = moves.getMovesMade().get(0);
    assertThat(crossed.getNarrowCrossing()).isEqualTo("Northern Ireland|Scotland");
    assertThat(crossed.getRoute().getAllTerritories()).containsExactly(ireland, scotland);
    assertThat(scotland.getUnits()).contains(infantry.get(0), infantry.get(1));
    assertThat(infantry.get(0).hasMovementLeft()).as("the crossing is the whole move").isFalse();
    assertThat(moves.performMove(new MoveDescription(List.of(infantry.get(2)), across)))
        .as("the capacity of 2 is used")
        .hasValueSatisfying(e -> assertThat(e).contains("No more units"));
    assertThat(moves.undoMove(0)).isNull();
    assertThat(ireland.getUnits()).contains(infantry.get(0), infantry.get(1));
    assertThat(moves.performMove(new MoveDescription(List.of(infantry.get(2)), across)))
        .as("undone: its places are free again")
        .isEmpty();
    data.performChange(
        ChangeFactory.unitPropertyChange(
            infantry.get(0), BigDecimal.ONE, Unit.PropertyName.ALREADY_MOVED));
    assertThat(moves.performMove(new MoveDescription(List.of(infantry.get(0)), across)))
        .as("a unit that has moved")
        .isPresent();
  }

  /**
   * Rule 1.9 in combat movement: at war with the USSR, Japanese Marines (not infantry) attack
   * Kamchatka from the Kurile Islands (capacity 1) in an amphibious assault, unless coastal
   * artillery stands in Kamchatka; the crossing counts against the rest of the Player Turn.
   */
  @Test
  void marinesAttackAcrossNarrowCrossings() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(NarrowCrossings.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    declareWar(data, japan, ussr);
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, japan, 0));
    final Territory kuriles = territory(data, "Kurile Islands");
    final Territory kamchatka = territory(data, "Kamchatka");
    final List<Unit> marines =
        data.getUnitTypeList().getUnitTypeOrThrow("marines").create(2, japan);
    final Unit infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(japan);
    kuriles.getUnitCollection().addAll(marines);
    kuriles.getUnitCollection().add(infantry);
    kamchatka
        .getUnitCollection()
        .add(data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(ussr));
    final Route across = new Route(kuriles, kamchatka);

    assertThat(moves.performMove(new MoveDescription(List.of(infantry), across)))
        .as("only Marines attack across")
        .isPresent();
    final Unit artillery =
        data.getUnitTypeList().getUnitTypeOrThrow("coastal_artillery").create(ussr);
    kamchatka.getUnitCollection().add(artillery);
    assertThat(moves.performMove(new MoveDescription(marines.subList(0, 1), across)))
        .hasValueSatisfying(e -> assertThat(e).contains("Coastal artillery"));
    kamchatka.getUnitCollection().remove(artillery);
    assertThat(moves.performMove(new MoveDescription(marines, across)))
        .as("capacity 1")
        .isPresent();
    assertThat(moves.performMove(new MoveDescription(marines.subList(0, 1), across))).isEmpty();
    assertThat(kamchatka.getUnits()).contains(marines.get(0));
    assertThat(marines.get(0).getWasAmphibious()).as("an amphibious assault").isTrue();
    assertThat(data.getBattleDelegate().getBattleTracker().hasPendingNonBombingBattle(kamchatka))
        .isTrue();

    moves.end();
    final NarrowCrossings.Crossing crossing =
        NarrowCrossings.between(kuriles, kamchatka).orElseThrow();
    assertThat(moves.getNarrowCrossingsUsed()).containsEntry(crossing.key(), 1);
    assertThat(NarrowCrossings.left(data, crossing.reversed(), List.of()))
        .as("used for the rest of the Player Turn, both ways")
        .isZero();
  }

  /**
   * Rule 13.2.7's example: German coastal artillery in Picardy fires at British ships passing the
   * Dover line (A22 to A23), one shot at 3 each, at most three a Player Turn.
   */
  @Test
  void coastalArtilleryAtNarrowCrossingsFiresAtPassingShips() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(NarrowCrossings.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, britain, germany);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, britain, 0)); // every shot hits
    final Territory a22 = territory(data, "A22");
    final Territory a23 = territory(data, "A23");
    territory(data, "Picardy")
        .getUnitCollection()
        .add(data.getUnitTypeList().getUnitTypeOrThrow("coastal_artillery").create(germany));
    final List<Unit> destroyers =
        data.getUnitTypeList().getUnitTypeOrThrow("destroyer").create(4, britain);
    a22.getUnitCollection().addAll(destroyers);

    assertThat(moves.performMove(new MoveDescription(destroyers, new Route(a22, a23)))).isEmpty();
    assertThat(a23.getUnits().stream().filter(destroyers::contains).count())
        .as("three shots, three sunk")
        .isEqualTo(1);
    assertThat(moves.getMovesMade().get(0).getCanUndo()).isFalse();
    final Unit survivor =
        a23.getUnits().stream().filter(destroyers::contains).findFirst().orElseThrow();
    final Unit another = data.getUnitTypeList().getUnitTypeOrThrow("destroyer").create(britain);
    a22.getUnitCollection().add(another);
    assertThat(moves.performMove(new MoveDescription(List.of(another), new Route(a22, a23))))
        .isEmpty();
    assertThat(a23.getUnits()).as("no shots left this turn").contains(survivor, another);
  }

  /**
   * Rule 12.5's example: a German submarine on Great Britain's Supply Path to Cape Town's Minor
   * Factory (the path of rule 1.11's example, by Gibraltar and St. Helena) eliminates a unit placed
   * there for each hit; with Advanced Submarines it hits on 6. Placements reached by land alone are
   * never interdicted.
   */
  @Test
  void interdictionEliminatesUnitsPlacedBySea() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Interdiction.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final Territory a21 = territory(data, "A21");
    final Territory gibraltar = territory(data, "Gibraltar");
    final Territory capeTown = territory(data, "Cape Town");
    for (final Territory t : data.getMap().getTerritories()) {
      t.getUnitCollection()
          .removeAll(
              t.getMatches(
                  u ->
                      u.getUnitAttachment().getSupplyRange() > 0
                          && !(t.getName().equals("Southern England")
                              && u.getSeaFacing().equals(List.of(a21)))
                          && !t.equals(gibraltar)
                          && !t.equals(capeTown)));
    }
    final Unit port = data.getUnitTypeList().getUnitTypeOrThrow("port_minor").create(britain);
    territory(data, "Saint Helena").getUnitCollection().add(port);
    data.performChange(
        ChangeFactory.unitPropertyChange(
            port, List.of(territory(data, "A53")), Unit.PropertyName.SEA_FACING));
    declareWar(data, britain, germany);
    final Unit submarine = data.getUnitTypeList().getUnitTypeOrThrow("submarine").create(germany);
    territory(data, "A54").getUnitCollection().add(submarine);

    assertThat(Interdiction.along(data, britain, territory(data, "London")))
        .as("by land from the Home Country")
        .hasValue(List.of());
    assertThat(Interdiction.along(data, britain, capeTown).orElseThrow())
        .extracting(Interdiction.Interdictor::unit, Interdiction.Interdictor::hitOn)
        .containsExactly(org.assertj.core.groups.Tuple.tuple(submarine, 3));
    final TechAdvance advanced =
        TechAdvance.getTechAdvances(data.getTechnologyFrontier()).stream()
            .filter(a -> a.getName().equals("Advanced Submarines"))
            .findFirst()
            .orElseThrow();
    TechTracker.addAdvance(germany, bridge(data, germany, 0), advanced);
    assertThat(Interdiction.along(data, britain, capeTown).orElseThrow())
        .extracting(Interdiction.Interdictor::hitOn)
        .containsExactly(6);

    final List<Unit> placed =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(2, britain);
    capeTown.getUnitCollection().addAll(placed);
    final UndoablePlacement placement =
        new UndoablePlacement(new CompositeChange(), capeTown, capeTown, placed);
    Interdiction.interdictPlacements(bridge(data, britain, 11), britain, List.of(placement));
    assertThat(capeTown.getUnits()).as("a miss").containsAll(placed);
    final IDelegateBridge oneHit = bridge(data, britain, 0);
    Interdiction.interdictPlacements(oneHit, britain, List.of(placement));
    assertThat(capeTown.getUnits().stream().filter(placed::contains).count())
        .as("one hit, one unit")
        .isEqualTo(1);
    // the owner is asked which to lose, with arguments that can go to a remote player
    verify(oneHit.getRemotePlayer(britain))
        .selectUnitsQuery(
            eq(capeTown),
            org.mockito.ArgumentMatchers.argThat(java.io.Serializable.class::isInstance),
            anyString());

    // a raider interdicts too; each escort rolls against the submarine, and not against the raider
    final Territory a54 = territory(data, "A54");
    final Unit raider = create(data, a54, germany, "battlecruiser", 1).get(0);
    data.performChange(ChangeFactory.unitPropertyChange(raider, 2, Unit.PropertyName.RAIDER));
    for (final Unit escort : create(data, a54, britain, "destroyer", 2)) {
      data.performChange(ChangeFactory.unitPropertyChange(escort, true, Unit.PropertyName.ESCORT));
    }
    assertThat(Interdiction.along(data, britain, capeTown).orElseThrow())
        .extracting(Interdiction.Interdictor::unit, Interdiction.Interdictor::hitOn)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple(submarine, 6),
            org.assertj.core.groups.Tuple.tuple(raider, 7));
    final Unit seaplane = onPatrol(data, a54, germany, "seaplane", 1).get(0);
    assertThat(Interdiction.along(data, britain, capeTown).orElseThrow())
        .extracting(Interdiction.Interdictor::unit, Interdiction.Interdictor::hitOn)
        .contains(org.assertj.core.groups.Tuple.tuple(seaplane, 3));
    data.performChange(ChangeFactory.removeUnits(a54, List.of(seaplane)));
    Interdiction.interdictPlacements(bridge(data, britain, 11), britain, List.of(placement));
    assertThat(a54.getUnits()).contains(submarine, raider);
    Interdiction.interdictPlacements(bridge(data, britain, 0), britain, List.of(placement));
    assertThat(a54.getUnits()).contains(raider).doesNotContain(submarine);
  }

  /**
   * The AI and narrow crossings: at war with the USSR, Japan's Marines in the Kurile Islands take
   * an empty Kamchatka across the strait; then it sends an infantry from Hokkaido across to South
   * Sakhalin, which faces Soviet troops in North Sakhalin (capacity 1, Hokkaido keeps one).
   */
  @Test
  void aiUsesNarrowCrossings() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(NarrowCrossings.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    declareWar(data, japan, ussr);
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final Territory southSakhalin = territory(data, "South Sakhalin");
    territory(data, "North Sakhalin").getUnitCollection().addAll(infantry.create(5, ussr));
    territory(data, "Hokkaido").getUnitCollection().addAll(infantry.create(3, japan));
    final Territory kamchatka = territory(data, "Kamchatka");
    kamchatka.getUnitCollection().removeAll(List.copyOf(kamchatka.getUnits()));
    final List<Unit> marines =
        data.getUnitTypeList().getUnitTypeOrThrow("marines").create(2, japan);
    territory(data, "Kurile Islands").getUnitCollection().addAll(marines);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();

    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    moves.setDelegateBridgeAndPlayer(bridge(data, japan, 0));
    assertThat(ProNarrowCrossing.attack(null, null, data, japan, moves)).isTrue();
    assertThat(kamchatka.getUnits().stream().filter(marines::contains).count()).isEqualTo(1);
    moves.end();

    data.getSequence().setRoundAndStep(1, "Non Combat Move", japan);
    final long before = southSakhalin.getUnits().stream().filter(Matches.unitIsLand()).count();
    assertThat(ProNarrowCrossing.move(data, japan, moves)).isTrue();
    assertThat(southSakhalin.getUnits().stream().filter(Matches.unitIsLand()).count())
        .isEqualTo(before + 1);
  }

  /**
   * Rules 8.7 and 12.4, the senders' table: who may declare Lend-lease to whom. Germany may help
   * the Spanish Nationalists but not Abyssinia (at war with Italy, of its alliance); France may
   * help Abyssinia. Britain never sends to the FEC, the USSR never to an Allied nation, the USA
   * only from 15 IPP income, Free France never. One Allied sender a Calendar Turn for both Spanish
   * factions; one Lend-lease to a recipient a turn; none to a nation that attempted to interdict
   * the sender's alliance.
   */
  @Test
  void lendLeaseFollowsTheSendersTable() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(LendLease.inUse(data), "the full map only");
    final Function<String, GamePlayer> player = n -> data.getPlayerList().getPlayerId(n);
    final GamePlayer germany = player.apply("Germany");
    final GamePlayer britain = player.apply("Great_Britain");
    final GamePlayer france = player.apply("France");
    final GamePlayer nationalists = player.apply("Spanish_Nationalists");
    final GamePlayer republicans = player.apply("Spanish_Republicans");
    final GamePlayer abyssinia = player.apply("Abyssinia");

    assertThat(LendLease.refusal(data, germany, nationalists)).isEmpty();
    assertThat(LendLease.refusal(data, germany, abyssinia))
        .hasValueSatisfying(s -> assertThat(s).contains("at war with Italy"));
    assertThat(LendLease.refusal(data, france, abyssinia)).isEmpty();
    assertThat(LendLease.refusal(data, britain, player.apply("FEC"))).isPresent();
    assertThat(LendLease.refusal(data, player.apply("USSR"), britain)).isPresent();
    assertThat(LendLease.refusal(data, player.apply("USA"), nationalists))
        .hasValueSatisfying(s -> assertThat(s).contains("15 IPP"));
    assertThat(LendLease.refusal(data, player.apply("Free_France"), abyssinia)).isPresent();
    assertThat(LendLease.refusal(data, germany, player.apply("Italy")))
        .as("Italy is at war only with Abyssinia, not a Major Power")
        .isPresent();
    assertThat(LendLease.choices(data, germany, nationalists))
        .extracting(LendLease.Choice::text)
        .contains("Buy infantry", "Buy upgrade_militia")
        .doesNotContain("Buy elite_airborne_infantry");

    final LendLease.Choice infantry =
        LendLease.choices(data, britain, republicans).stream()
            .filter(c -> c.text().equals("Buy infantry"))
            .findFirst()
            .orElseThrow();
    assertThat(LendLease.declare(bridge(data, britain, 0), britain, List.of(infantry.order())))
        .isEmpty();
    assertThat(LendLease.refusal(data, britain, republicans))
        .hasValueSatisfying(s -> assertThat(s).contains("a turn"));
    assertThat(LendLease.refusal(data, france, republicans))
        .hasValueSatisfying(s -> assertThat(s).contains("one sender of the alliance"));
    assertThat(LendLease.refusal(data, france, nationalists))
        .as("the group holds both Spanish factions")
        .hasValueSatisfying(s -> assertThat(s).contains("one sender of the alliance"));

    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(abyssinia), List.of(britain), "lendLeaseInterdictionAttempts"));
    assertThat(LendLease.refusal(data, france, abyssinia))
        .hasValueSatisfying(s -> assertThat(s).contains("attempted to interdict"));
  }

  /**
   * Rule 8.7: Germany buys an infantry for the Spanish Nationalists. It waits in Germany's units,
   * not placeable, until the end of Germany's place step, then arrives in the Nationalists' Home
   * Country. A second one meets Republican submarines on every sea: the Republicans, at peace with
   * Germany but in a civil war with the Nationalists, elect to interdict and sink it; their attempt
   * is recorded, and Germany, at Full Production, gets no income increase.
   */
  @Test
  void lendLeaseIsDeliveredOrInterdicted() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(LendLease.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer nationalists = data.getPlayerList().getPlayerId("Spanish_Nationalists");
    final GamePlayer republicans = data.getPlayerList().getPlayerId("Spanish_Republicans");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final Collection<Territory> home = PlayerAttachment.get(nationalists).getHomeCountry();
    final Function<GameData, Long> received =
        d ->
            home.stream()
                .mapToLong(t -> t.getUnitCollection().getUnitCount(infantry, nationalists))
                .sum();
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    final int ipp = germany.getResources().getQuantity(pus);

    assertThat(
            LendLease.declare(
                bridge(data, germany, 0),
                germany,
                List.of(LendLease.Order.buy(nationalists, infantry))))
        .isEmpty();
    assertThat(PlayerAttachment.get(germany).getLendLeaseToEnemiesOf())
        .as("recorded for rule 5.1")
        .containsExactly(data.getPlayerList().getPlayerId("Spanish_Republicans"));
    assertThat(germany.getResources().getQuantity(pus)).isLessThan(ipp);
    final Unit sent =
        germany.getUnitCollection().stream()
            .filter(u -> nationalists.equals(u.getLendLeaseTo()))
            .findFirst()
            .orElseThrow();
    assertThat(BuildStages.unitWaitsInBuildQueue().test(sent)).as("not placed by Germany").isTrue();
    assertThat(
            SupplyPaths.lendLeaseRoute(
                data,
                germany,
                nationalists,
                false,
                1,
                Interdiction.seaCost(data, germany, nationalists),
                Interdiction.stepCost(data, germany)))
        .as("Germany reaches Spain by sea")
        .isPresent();
    final long before = received.apply(data);
    LendLease.deliver(bridge(data, germany, 11), germany);
    assertThat(germany.getUnitCollection()).doesNotContain(sent);
    assertThat(received.apply(data)).isEqualTo(before + 1);
    assertThat(LendLease.pending(data, germany)).isEmpty();

    data.getSequence().setRoundAndStep(2, "Purchase", germany);
    assertThat(
            LendLease.declare(
                bridge(data, germany, 0),
                germany,
                List.of(LendLease.Order.buy(nationalists, infantry))))
        .isEmpty();
    final UnitType submarine = data.getUnitTypeList().getUnitTypeOrThrow("submarine");
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater()) {
        t.getUnitCollection().addAll(submarine.create(1, republicans));
      }
    }
    final IDelegateBridge bridge = bridge(data, germany, 0);
    when(bridge.getRemotePlayer(any()).acceptAction(any(), anyString(), anyBoolean()))
        .thenReturn(true);
    LendLease.deliver(bridge, germany);
    assertThat(received.apply(data)).as("sunk").isEqualTo(before + 1);
    assertThat(LendLease.pending(data, germany)).isEmpty();
    assertThat(PlayerAttachment.get(republicans).getLendLeaseInterdictionAttempts())
        .contains(germany);
    assertThat(PlayerAttachment.get(republicans).getLendLeaseInterdictions()).contains(germany);
    assertThat(PlayerAttachment.get(germany).getIncomeShortfall()).isZero();
  }

  /**
   * Rule 8.7: bases, upgrades and repairs. Germany sends an airbase it holds: it goes to the
   * Nationalists' units to place, placeable without a factory in their Home Country only. Germany
   * pays the full repair of the Nationalists' damaged shipyard; it is made at the start of their
   * next purchase step.
   */
  @Test
  void lendLeaseSendsBasesAndRepairs() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(LendLease.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer nationalists = data.getPlayerList().getPlayerId("Spanish_Nationalists");
    final Collection<Territory> home = PlayerAttachment.get(nationalists).getHomeCountry();
    final Unit airbase = data.getUnitTypeList().getUnitTypeOrThrow("airbase").create(germany);
    data.performChange(ChangeFactory.addUnits(germany, List.of(airbase)));
    assertThat(
            LendLease.declare(
                bridge(data, germany, 0),
                germany,
                List.of(LendLease.Order.held(nationalists, airbase))))
        .isEmpty();
    LendLease.deliver(bridge(data, germany, 11), germany);
    final List<Unit> base =
        nationalists.getUnitCollection().getMatches(u -> u.getType().equals(airbase.getType()));
    assertThat(base).hasSize(1);
    assertThat(base.get(0).isLendLeased()).isTrue();

    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    place.setDelegateBridgeAndPlayer(bridge(data, nationalists, 0));
    place.start();
    data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && t.isOwnedBy(nationalists) && !home.contains(t))
        .forEach(
            t ->
                assertThat(place.getPlaceableUnits(base, t).getUnits())
                    .as("outside the Home Country: " + t.getName())
                    .isEmpty());
    final Territory at =
        home.stream()
            .filter(t -> !place.getPlaceableUnits(base, t).getUnits().isEmpty())
            .findFirst()
            .orElseThrow();
    assertThat(place.placeUnits(base, at)).isEmpty();
    assertThat(at.getUnitCollection()).containsAll(base);

    data.getSequence().setRoundAndStep(2, "Purchase", germany);
    final Territory galicia = territory(data, "Galicia and León");
    final Unit shipyard =
        galicia.getUnitCollection().stream()
            .filter(u -> u.getType().getName().equals("shipyard_major"))
            .findFirst()
            .orElseThrow();
    damage(data, shipyard, galicia, 2);
    final LendLease.Choice repair =
        LendLease.choices(data, germany, nationalists).stream()
            .filter(c -> c.order().kind() == LendLease.Kind.REPAIR)
            .findFirst()
            .orElseThrow();
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    final int ipp = germany.getResources().getQuantity(pus);
    assertThat(LendLease.declare(bridge(data, germany, 0), germany, List.of(repair.order())))
        .isEmpty();
    assertThat(germany.getResources().getQuantity(pus)).isEqualTo(ipp - repair.cost());
    LendLease.deliver(bridge(data, germany, 11), germany);
    assertThat(shipyard.isLendLeaseRepairDelivered()).isTrue();
    assertThat(shipyard.getUnitDamage()).as("not before their turn").isEqualTo(2);
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(bridge(data, nationalists, 0));
    purchase.start();
    assertThat(shipyard.getUnitDamage()).isZero();
    assertThat(shipyard.getLendLeaseRepair()).isNull();
  }

  /**
   * Rule 12.5: an at-peace nation at Full Production may elect to interdict placements. Italy's
   * submarine off Saint Helena does, and sinks a British infantry for Cape Town; Britain gets a 1D6
   * income increase.
   */
  @Test
  void atPeaceNationsMayElectToInterdict() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Interdiction.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    final Territory a21 = territory(data, "A21");
    final Territory gibraltar = territory(data, "Gibraltar");
    final Territory capeTown = territory(data, "Cape Town");
    for (final Territory t : data.getMap().getTerritories()) {
      t.getUnitCollection()
          .removeAll(
              t.getMatches(
                  u ->
                      u.getUnitAttachment().getSupplyRange() > 0
                          && !(t.getName().equals("Southern England")
                              && u.getSeaFacing().equals(List.of(a21)))
                          && !t.equals(gibraltar)
                          && !t.equals(capeTown)));
    }
    final Unit port = data.getUnitTypeList().getUnitTypeOrThrow("port_minor").create(britain);
    territory(data, "Saint Helena").getUnitCollection().add(port);
    data.performChange(
        ChangeFactory.unitPropertyChange(
            port, List.of(territory(data, "A53")), Unit.PropertyName.SEA_FACING));
    territory(data, "A54")
        .getUnitCollection()
        .add(data.getUnitTypeList().getUnitTypeOrThrow("submarine").create(italy));
    data.performChange(
        ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(italy), 0, "incomeShortfall"));
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(britain), 5, "incomeShortfall"));
    assertThat(Interdiction.mayElect(data, italy, britain, britain)).isTrue();

    final List<Unit> placed =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(2, britain);
    capeTown.getUnitCollection().addAll(placed);
    final UndoablePlacement placement =
        new UndoablePlacement(new CompositeChange(), capeTown, capeTown, placed);
    Interdiction.interdictPlacements(bridge(data, britain, 0), britain, List.of(placement));
    assertThat(capeTown.getUnits()).as("Italy declines").containsAll(placed);
    final IDelegateBridge bridge = bridge(data, britain, 0);
    when(bridge.getRemotePlayer(any()).acceptAction(any(), anyString(), anyBoolean()))
        .thenReturn(true);
    Interdiction.interdictPlacements(bridge, britain, List.of(placement));
    assertThat(capeTown.getUnits().stream().filter(placed::contains).count()).isEqualTo(1);
    assertThat(PlayerAttachment.get(britain).getIncomeShortfall()).isEqualTo(4);
  }

  /**
   * The AI and Lend-lease: Germany sends the Spanish Nationalists, its allies at war, a cheap land
   * unit; the Nationalists place the airbase they received in their Home Country.
   */
  @Test
  void aiSendsAndPlacesLendLease() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(LendLease.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer nationalists = data.getPlayerList().getPlayerId("Spanish_Nationalists");
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    purchase.start();
    assertThat(ProLendLease.declare(purchase, data, germany)).isTrue();
    assertThat(germany.getUnitCollection().getMatches(u -> nationalists.equals(u.getLendLeaseTo())))
        .hasSize(1)
        .allMatch(Matches.unitIsLand());
    assertThat(
            germany
                .getUnitCollection()
                .getMatches(
                    u -> u.getLendLeaseTo() != null && !nationalists.equals(u.getLendLeaseTo())))
        .as("no other recipient at war in Germany's alliance or against its enemies")
        .isEmpty();

    final Unit airbase = data.getUnitTypeList().getUnitTypeOrThrow("airbase").create(nationalists);
    data.performChange(ChangeFactory.addUnits(nationalists, List.of(airbase)));
    data.performChange(
        ChangeFactory.unitPropertyChange(airbase, true, Unit.PropertyName.LEND_LEASED));
    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    place.setDelegateBridgeAndPlayer(bridge(data, nationalists, 0));
    place.start();
    ProLendLease.place(place, data, nationalists);
    assertThat(nationalists.getUnitCollection()).doesNotContain(airbase);
    assertThat(PlayerAttachment.get(nationalists).getHomeCountry())
        .anyMatch(t -> t.getUnitCollection().contains(airbase));
  }

  /**
   * Rule 8.8: Great Britain, once at war with Germany, rolls once for each undamaged Major Factory
   * (two), for neutral nations it has a Supply Path to, once a Calendar Turn each; a 2 or less
   * moves Ireland a stage up. Stage 1 opens Ireland to British Supply Paths, stage 2 gives +1 IPP a
   * turn. Relationships are limited to the Major Factories; a lost one forces a recall; war with
   * Ireland ends the relationship. The warlords are part of KMT, not neutral.
   */
  @Test
  void diplomacyRollsFollowRule88() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Diplomacy.inUse(data), "the full map only");
    final Function<String, GamePlayer> player = n -> data.getPlayerList().getPlayerId(n);
    final GamePlayer britain = player.apply("Great_Britain");
    final GamePlayer germany = player.apply("Germany");
    final GamePlayer ireland = player.apply("Ireland");
    final Territory irish = territory(data, "Ireland");
    final Function<List<GamePlayer>, Diplomacy.Orders> rollFor =
        targets -> new Diplomacy.Orders(List.of(), targets, null, null);

    assertThat(Diplomacy.mayRoll(data, britain)).as("not yet at war").isFalse();
    assertThat(Diplomacy.roll(bridge(data, britain, 0), britain, rollFor.apply(List.of(ireland))))
        .isPresent();
    declareWar(data, britain, germany);
    assertThat(Diplomacy.capacity(data, britain)).isEqualTo(2);
    assertThat(Diplomacy.rolls(data, britain)).isEqualTo(2);
    final List<GamePlayer> targets = Diplomacy.targets(data, britain);
    assertThat(targets)
        .contains(ireland)
        .doesNotContain(
            player.apply("Warlord_Tibet"), player.apply("France"), player.apply("KMT"), britain);
    assertThat(SupplyPaths.of(data, britain).land()).doesNotContain(irish);

    assertThat(Diplomacy.roll(bridge(data, britain, 11), britain, rollFor.apply(List.of(ireland))))
        .isEmpty();
    assertThat(Diplomacy.stage(data, britain, ireland)).as("a 12 misses").isZero();
    assertThat(Diplomacy.roll(bridge(data, britain, 0), britain, rollFor.apply(List.of(ireland))))
        .as("once a Calendar Turn")
        .isPresent();
    data.getSequence().setRoundAndStep(2, "Purchase", britain);
    assertThat(Diplomacy.roll(bridge(data, britain, 1), britain, rollFor.apply(List.of(ireland))))
        .isEmpty();
    assertThat(Diplomacy.stage(data, britain, ireland)).as("a 2 hits").isEqualTo(1);
    assertThat(SupplyPaths.of(data, britain).land()).as("stage 1: Supply Paths").contains(irish);
    assertThat(Diplomacy.income(data, britain)).isZero();
    final int income = income(data, "Great_Britain");
    data.getSequence().setRoundAndStep(3, "Purchase", britain);
    assertThat(Diplomacy.roll(bridge(data, britain, 0), britain, rollFor.apply(List.of(ireland))))
        .isEmpty();
    assertThat(Diplomacy.stage(data, britain, ireland)).isEqualTo(2);
    assertThat(Diplomacy.income(data, britain)).isEqualTo(1);
    assertThat(income(data, "Great_Britain")).as("stage 2: +1 IPP").isEqualTo(income + 1);
    data.getSequence().setRoundAndStep(4, "Purchase", britain);
    assertThat(Diplomacy.targets(data, britain)).as("the last stage").doesNotContain(ireland);

    final List<GamePlayer> others = Diplomacy.targets(data, britain).stream().limit(3).toList();
    Assumptions.assumeTrue(others.size() == 3);
    assertThat(Diplomacy.roll(bridge(data, britain, 11), britain, rollFor.apply(others)))
        .as("two rolls")
        .hasValueSatisfying(s -> assertThat(s).contains("2 diplomacy rolls"));
    assertThat(
            Diplomacy.roll(bridge(data, britain, 11), britain, rollFor.apply(others.subList(0, 2))))
        .as("Ireland and two more would be three relationships")
        .hasValueSatisfying(s -> assertThat(s).contains("may have 2"));
    assertThat(
            Diplomacy.roll(
                bridge(data, britain, 0),
                britain,
                new Diplomacy.Orders(List.of(), others.subList(0, 1), null, null)))
        .isEmpty();
    assertThat(Diplomacy.relationships(data, britain)).hasSize(2);

    final Unit factory =
        data.getMap().getTerritories().stream()
            .flatMap(t -> t.getUnits().stream())
            .filter(u -> u.isOwnedBy(britain) && u.getType().getName().equals("factory_major"))
            .findFirst()
            .orElseThrow();
    final Territory at =
        data.getMap().getTerritories().stream()
            .filter(t -> t.getUnitCollection().contains(factory))
            .findFirst()
            .orElseThrow();
    damage(data, factory, at, 1);
    assertThat(Diplomacy.rolls(data, britain)).as("damaged: no roll").isEqualTo(1);
    assertThat(Diplomacy.capacity(data, britain)).isEqualTo(2);
    data.performChange(ChangeFactory.changeOwner(List.of(factory), germany, at));
    assertThat(Diplomacy.mustRecall(data, britain)).isEqualTo(1);
    Diplomacy.enforce(bridge(data, britain, 0), britain);
    assertThat(Diplomacy.relationships(data, britain))
        .as("the least developed is recalled")
        .containsOnlyKeys(ireland);

    declareWar(data, britain, ireland);
    assertThat(Diplomacy.stage(data, britain, ireland)).isZero();
    assertThat(SupplyPaths.of(data, britain).land()).doesNotContain(irish);
    Diplomacy.enforce(bridge(data, britain, 0), britain);
    assertThat(PlayerAttachment.get(britain).getDiplomacy()).isEmpty();
  }

  /**
   * Rule 8.8's income at the end of the turn, and Improved Logistics' anti-diplomacy roll: Germany
   * drops Britain's relationship with Ireland to stage 0, once a turn.
   */
  @Test
  void diplomacyIncomeAndAntiDiplomacy() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Diplomacy.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ireland = data.getPlayerList().getPlayerId("Ireland");
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(britain), List.of("Ireland:2"), "diplomacy"));
    assertThat(Diplomacy.stage(data, britain, ireland)).isEqualTo(2);
    data.getSequence().setRoundAndStep(1, "Collect Income", britain);
    final IDelegateBridge bridge = bridge(data, britain, 0);
    final EndTurnDelegate endTurn = new EndTurnDelegate();
    endTurn.initialize("endTurn", "endTurn");
    endTurn.setDelegateBridgeAndPlayer(bridge);
    endTurn.start();
    Mockito.verify(bridge.getHistoryWriter())
        .startEvent(Mockito.argThat((String s) -> s.contains("collect 1 PU from diplomacy")));

    assertThat(Diplomacy.antiTargets(data, germany)).as("no Improved Logistics").isEmpty();
    final TechAdvance logistics =
        TechAdvance.getTechAdvances(data.getTechnologyFrontier()).stream()
            .filter(a -> a.getName().equals("Improved Logistics"))
            .findFirst()
            .orElseThrow();
    TechTracker.addAdvance(germany, bridge(data, germany, 0), logistics);
    assertThat(Diplomacy.antiTargets(data, germany))
        .containsExactly(new Diplomacy.AntiTarget(britain, ireland, 2));
    assertThat(
            Diplomacy.roll(
                bridge(data, germany, 0),
                germany,
                new Diplomacy.Orders(List.of(), List.of(), britain, ireland)))
        .as("as written: Germany needs no war and no Supply Path")
        .isEmpty();
    assertThat(Diplomacy.stage(data, britain, ireland)).isZero();
    assertThat(Diplomacy.antiTargets(data, germany)).as("once a turn").isEmpty();
  }

  /**
   * The AI's diplomacy: at war, Great Britain rolls its two dice for the two most productive
   * neutrals it can reach; with too many relationships it recalls the least developed.
   */
  @Test
  void aiMakesDiplomacyRolls() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Diplomacy.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    assertThat(ProDiplomacy.choose(data, britain).isEmpty()).as("at peace").isTrue();
    declareWar(data, britain, germany);
    final Diplomacy.Orders orders = ProDiplomacy.choose(data, britain);
    assertThat(orders.targets()).hasSize(2);
    assertThat(Diplomacy.targets(data, britain)).containsAll(orders.targets());
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(bridge(data, britain, 0));
    purchase.start();
    assertThat(ProDiplomacy.roll(purchase, data, britain)).isTrue();
    assertThat(Diplomacy.relationships(data, britain))
        .containsOnlyKeys(orders.targets())
        .allSatisfy((n, stage) -> assertThat(stage).isEqualTo(1));

    final GamePlayer first = orders.targets().get(0);
    final GamePlayer second = orders.targets().get(1);
    final GamePlayer third =
        Diplomacy.targets(data, britain).stream()
            .filter(n -> !orders.targets().contains(n))
            .findFirst()
            .orElseThrow();
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(britain),
            List.of(first.getName() + ":2", second.getName() + ":1", third.getName() + ":2"),
            "diplomacy"));
    assertThat(ProDiplomacy.choose(data, britain).recalls()).containsExactly(second);
  }

  /**
   * Rule 11.5 on the full map: the USA's ships start in port. They leave for the sea zone their
   * facility faces at no movement cost, and go in port again after non-combat movement, with their
   * cargo, to stay for the turn.
   */
  @Test
  void shipsGoInAndOutOfPort() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(InPort.inUse(data), "the full map only");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    setIncome(data, usa, 70); // above the peacetime limits on its ships
    final Map<String, Integer> start =
        Map.of(
            "New York", 4,
            "Washington D.C.", 7,
            "Texas", 3,
            "San Francisco", 2,
            "Hawaii", 6,
            "Luzon and the Visayas", 2);
    start.forEach(
        (zone, ships) ->
            assertThat(territory(data, zone).getMatches(InPort::isInPort))
                .as(zone)
                .hasSize(ships)
                .allMatch(u -> u.isOwnedBy(usa) && Matches.unitIsSea().test(u)));

    final Territory hawaii = territory(data, "Hawaii");
    final Territory p29 = territory(data, "P29");
    final Route out = new Route(hawaii, p29);
    final Route in = new Route(p29, hawaii);
    final Unit transport = hawaii.getMatches(Matches.unitIsSeaTransport()).get(0);
    final Unit infantry = hawaii.getMatches(u -> isType(u, "infantry")).get(0);
    final List<Unit> battleships = hawaii.getMatches(u -> isType(u, "battleship"));
    final Territory next =
        data.getMap().getNeighbors(p29, Matches.territoryIsWater()).iterator().next();
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();

    data.getSequence().setRoundAndStep(1, "Combat Move", usa);
    moves.setDelegateBridgeAndPlayer(bridge(data, usa, 0));
    assertThat(moves.performMove(new MoveDescription(battleships, new Route(hawaii, p29, next))))
        .hasValueSatisfying(e -> assertThat(e).contains("first, then on from there"));
    assertThat(moves.performMove(new MoveDescription(battleships, out))).isEmpty();
    final Unit battleship = battleships.get(0);
    assertThat(p29.getUnits()).containsAll(battleships);
    assertThat(InPort.isInPort(battleship)).isFalse();
    assertThat(battleship.getAlreadyMoved()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(moves.undoMove(0)).as("undone").isNull();
    assertThat(InPort.isInPort(battleship)).isTrue();
    assertThat(hawaii.getUnits()).contains(battleship);
    assertThat(moves.performMove(new MoveDescription(battleships, out))).isEmpty();
    assertThat(moves.performMove(new MoveDescription(battleships, in)))
        .hasValueSatisfying(e -> assertThat(e).contains("non-combat movement"));
    assertThat(moves.performMove(new MoveDescription(battleships, new Route(p29, next)))).isEmpty();
    moves.end();

    data.getSequence().setRoundAndStep(1, "Non Combat Move", usa);
    moves.setDelegateBridgeAndPlayer(bridge(data, usa, 0));
    assertThat(moves.performMove(new MoveDescription(List.of(transport), out))).isEmpty();
    assertThat(
            moves.performMove(
                new MoveDescription(List.of(infantry), out, Map.of(infantry, transport), Map.of())))
        .as("loading at sea")
        .isEmpty();
    assertThat(moves.performMove(new MoveDescription(List.of(transport), in)))
        .hasValueSatisfying(e -> assertThat(e).contains("cargo goes with them"));
    assertThat(
            moves.performMove(new MoveDescription(InPort.withCargo(List.of(transport), p29), in)))
        .isEmpty();
    assertThat(List.of(transport, infantry)).allMatch(InPort::isInPort);
    assertThat(infantry.getTransportedBy()).isEqualTo(transport);
    assertThat(hawaii.getUnits()).contains(transport, infantry);
    assertThat(
            moves.performMove(
                new MoveDescription(InPort.withCargo(List.of(transport), hawaii), out)))
        .hasValueSatisfying(e -> assertThat(e).contains("may not leave it again"));
    assertThat(moves.performMove(new MoveDescription(List.of(battleship), new Route(next, hawaii))))
        .as("Hawaii does not touch " + next.getName())
        .isPresent();
  }

  /**
   * Rule 11.5: an undamaged Major facility takes Surface Ships and a Submarine Base submarines, not
   * one that is blockaded (rule 9.4.6); carriers go in without aircraft.
   */
  @Test
  void shipsGoInPortsOfTheirKind() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(InPort.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Function<String, UnitType> type = n -> data.getUnitTypeList().getUnitTypeOrThrow(n);
    final Territory a11 = territory(data, "A11");
    final Territory a12 = territory(data, "A12");
    final Territory western = territory(data, "Western Germany");
    final Territory eastern = territory(data, "Eastern Germany");
    for (final Territory t : List.of(a11, a12)) {
      t.getUnitCollection().removeAll(List.copyOf(t.getUnits()));
    }
    final Unit submarine = type.apply("submarine").create(germany);
    final Unit destroyer = type.apply("destroyer").create(germany);
    final Unit carrier = type.apply("light_carrier").create(germany);
    final Unit fighter = type.apply("fighter").create(germany);
    a11.getUnitCollection().addAll(List.of(submarine, destroyer));
    a12.getUnitCollection().addAll(List.of(carrier, fighter));
    data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, germany, 0));

    assertThat(InPort.ports(data, germany, submarine, a11)).containsExactly(western);
    assertThat(InPort.ports(data, germany, submarine, a12)).as("no Submarine Base").isEmpty();
    assertThat(InPort.ports(data, germany, destroyer, a12)).contains(eastern, western);
    assertThat(InPort.facility(data, germany, submarine, a11, western).orElseThrow())
        .matches(f -> isType(f, "submarine_base"));
    assertThat(moves.performMove(new MoveDescription(List.of(carrier), new Route(a12, eastern))))
        .hasValueSatisfying(e -> assertThat(e).contains("without aircraft"));
    a12.getUnitCollection().remove(fighter);
    assertThat(moves.performMove(new MoveDescription(List.of(carrier), new Route(a12, eastern))))
        .isEmpty();

    final Unit yard = InPort.facility(data, germany, destroyer, a11, western).orElseThrow();
    damage(data, yard, western, 1);
    assertThat(moves.performMove(new MoveDescription(List.of(destroyer), new Route(a11, western))))
        .hasValueSatisfying(e -> assertThat(e).contains("No undamaged facility"));
    damage(data, yard, western, 0);
    declareWar(data, germany, britain);
    final List<Unit> blockade = type.apply("battleship").create(3, britain);
    a12.getUnitCollection().addAll(blockade);
    assertThat(InPort.ports(data, germany, type.apply("destroyer").create(germany), a12))
        .as("blockaded")
        .isEmpty();
    assertThat(InPort.ports(data, germany, destroyer, a11)).containsExactly(western);

    // ships shut in fight their way out in combat movement
    moves.end();
    final Route out = new Route(eastern, a12);
    data.getSequence().setRoundAndStep(2, "Non Combat Move", germany);
    moves.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    assertThat(moves.performMove(new MoveDescription(List.of(carrier), out))).isPresent();
    data.getSequence().setRoundAndStep(2, "Combat Move", germany);
    moves.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    assertThat(moves.performMove(new MoveDescription(List.of(carrier), out))).isEmpty();
    assertThat(data.getBattleDelegate().getBattleTracker().hasPendingNonBombingBattle(a12))
        .isTrue();
  }

  /**
   * Rules 10.8.3, 11.5 and 12.6: land units walk into Texas past the ships in port there. Only
   * ships used in the assault on the zone alone may go in port in it this turn. In the Place Units
   * Phase a D12 for each enemy ship in port: 1-9 scuttled, 10-12 captured.
   */
  @Test
  void shipsInPortAreCapturedOrScuttled() {
    for (final int die : List.of(8, 9)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(InPort.inUse(data), "the full map only");
      final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, usa);
      final Territory texas = territory(data, "Texas");
      final Territory mexico = territory(data, "Eastern Mexico");
      final Territory a36 = territory(data, "A36");
      final List<Unit> ships = texas.getMatches(InPort::isInPort);
      assertThat(ships).hasSize(3);
      assertThat(ships).allMatch(Matches.unitIsInfrastructure());
      final List<Unit> infantry =
          data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(1, germany);
      mexico.getUnitCollection().addAll(infantry);
      final List<Unit> destroyers =
          data.getUnitTypeList().getUnitTypeOrThrow("destroyer").create(3, germany);
      a36.getUnitCollection().addAll(destroyers);
      final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
      data.getSequence().setRoundAndStep(1, "Combat Move", germany);
      moves.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
      assertThat(moves.performMove(new MoveDescription(infantry, new Route(mexico, texas))))
          .isEmpty();
      assertThat(texas.getOwner()).as("no battle").isEqualTo(germany);
      assertThat(ships).allMatch(u -> u.isOwnedBy(usa));
      assertThat(texas.getMatches(u -> isType(u, "port_major")))
          .hasSize(1)
          .allMatch(u -> u.isOwnedBy(germany));

      data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
      moves.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
      data.performChange(InPort.shoreBombarded(destroyers.subList(1, 2), texas));
      data.performChange(InPort.shoreBombarded(destroyers.subList(2, 3), mexico));
      assertThat(InPort.ports(data, germany, destroyers.get(0), a36)).isEmpty();
      assertThat(InPort.ports(data, germany, destroyers.get(1), a36)).containsExactly(texas);
      assertThat(InPort.ports(data, germany, destroyers.get(2), a36)).isEmpty();

      final PlaceDelegate place = new PlaceDelegate();
      place.initialize("place", "place");
      data.getSequence().setRoundAndStep(1, "Place", germany);
      place.setDelegateBridgeAndPlayer(bridge(data, germany, die));
      place.start();
      place.end();
      if (die == 9) {
        assertThat(texas.getUnits()).containsAll(ships);
        assertThat(ships).allMatch(u -> u.isOwnedBy(germany) && InPort.isInPort(u));
      } else {
        assertThat(texas.getUnits()).doesNotContainAnyElementsOf(ships);
      }
    }
  }

  /**
   * Rules 8.6, 9.4.6, 12.1 and 12.4: ships in port are repaired at their shipyard; Major Shipyards
   * place ships in port, and only there when blockaded; a Lend-leased ship is delivered in port.
   */
  @Test
  void shipyardsWorkForShipsInPort() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(InPort.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Function<String, UnitType> type = n -> data.getUnitTypeList().getUnitTypeOrThrow(n);
    final Territory eastern = territory(data, "Eastern Germany");
    final Territory a12 = territory(data, "A12");
    final Unit yard = eastern.getMatches(u -> isType(u, "shipyard_major")).get(0);
    final Unit damaged = type.apply("battleship_damaged").create(germany);
    a12.getUnitCollection().removeAll(List.copyOf(a12.getUnits()));
    eastern.getUnitCollection().add(damaged);
    data.performChange(ChangeFactory.unitPropertyChange(damaged, yard, Unit.PropertyName.IN_PORT));
    data.performChange(ChangeFactory.unitsHit(IntegerMap.of(Map.of(damaged, 1)), List.of()));
    ShipRepairs.repair(bridge(data, germany, 0), germany);
    assertThat(eastern.getMatches(InPort::isInPort))
        .hasSize(1)
        .allMatch(u -> isType(u, "battleship") && yard.equals(u.getInPort()));

    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    place.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    place.start();
    declareWar(data, germany, britain);
    a12.getUnitCollection().addAll(type.apply("battleship").create(3, britain));
    final List<Unit> destroyers = type.apply("destroyer").create(6, germany);
    final List<Unit> submarine = type.apply("submarine").create(1, germany);
    germany.getUnitCollection().addAll(destroyers);
    germany.getUnitCollection().addAll(submarine);
    assertThat(place.placeUnits(destroyers.subList(0, 1), a12)).as("blockaded").isPresent();
    assertThat(place.placeUnits(submarine, eastern)).as("no Surface Ship").isPresent();
    assertThat(place.getPlaceableUnits(destroyers, eastern).getMaxUnits())
        .as("five slots, one used for the repair")
        .isEqualTo(4);
    assertThat(place.placeUnits(destroyers.subList(0, 4), eastern)).isEmpty();
    assertThat(destroyers.subList(0, 4)).allMatch(u -> yard.equals(u.getInPort()));
    assertThat(place.placeUnits(destroyers.subList(4, 5), eastern)).isPresent();

    final GamePlayer nationalists = data.getPlayerList().getPlayerId("Spanish_Nationalists");
    final Territory galicia = territory(data, "Galicia and León");
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    // the Nationalists' only naval facility
    final Unit shipyard = galicia.getMatches(u -> isType(u, "shipyard_major")).get(0);
    for (final Territory t : PlayerAttachment.get(nationalists).getHomeCountry()) {
      t.getUnitCollection()
          .removeAll(
              t.getMatches(u -> u.getUnitAttachment().getSupplyRange() > 0 && !u.equals(shipyard)));
    }
    final Unit sent = type.apply("destroyer").create(italy);
    data.performChange(ChangeFactory.addUnits(italy, List.of(sent)));
    assertThat(
            LendLease.declare(
                bridge(data, italy, 0), italy, List.of(LendLease.Order.held(nationalists, sent))))
        .isEmpty();
    LendLease.deliver(bridge(data, italy, 11), italy);
    assertThat(galicia.getMatches(InPort::isInPort))
        .hasSize(1)
        .allMatch(u -> isType(u, "destroyer") && u.isOwnedBy(nationalists));
  }

  /**
   * Rule 8.8, stage 1: a neutral's naval facilities may be used for going in port, transports
   * without cargo, unless enemy units are there.
   */
  @Test
  void diplomacyOpensANeutralsPorts() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(InPort.inUse(data) && Diplomacy.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ireland = data.getPlayerList().getPlayerId("Ireland");
    final Territory irish = territory(data, "Ireland");
    final Territory a17 = territory(data, "A17");
    final Unit transport =
        data.getUnitTypeList().getUnitTypeOrThrow("naval_transport").create(britain);
    a17.getUnitCollection().add(transport);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    declareWar(data, britain, germany);
    assertThat(InPort.ports(data, britain, transport, a17)).doesNotContain(irish);
    assertThat(
            Diplomacy.roll(
                bridge(data, britain, 0),
                britain,
                new Diplomacy.Orders(List.of(), List.of(ireland), null, null)))
        .isEmpty();
    assertThat(InPort.ports(data, britain, transport, a17)).contains(irish);
    final Unit infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(britain);
    a17.getUnitCollection().add(infantry);
    data.performChange(
        ChangeFactory.unitPropertyChange(infantry, transport, Unit.PropertyName.TRANSPORTED_BY));
    assertThat(InPort.ports(data, britain, transport, a17)).doesNotContain(irish);
    a17.getUnitCollection().remove(infantry);
    data.performChange(
        ChangeFactory.unitPropertyChange(infantry, null, Unit.PropertyName.TRANSPORTED_BY));
    irish
        .getUnitCollection()
        .add(data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(germany));
    assertThat(InPort.ports(data, britain, transport, a17)).doesNotContain(irish);
  }

  /**
   * The AI's ships in port: they leave at the start of combat movement; shut in, they break out
   * when they would win; after non-combat movement those in danger at sea go in port.
   */
  @Test
  void aiUsesPorts() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(InPort.inUse(data), "the full map only");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    setIncome(data, usa, 70); // above the peacetime limits on its ships
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    declareWar(data, usa, japan);
    final Territory hawaii = territory(data, "Hawaii");
    final Territory p29 = territory(data, "P29");
    final UnitType destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    final List<Unit> patrol = destroyer.create(1, japan);
    p29.getUnitCollection().addAll(patrol);
    final List<Unit> fleet = hawaii.getMatches(InPort::isInPort);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", usa);
    moves.setDelegateBridgeAndPlayer(bridge(data, usa, 0));

    assertThat(ProPorts.leave(data, usa, moves)).isTrue();
    assertThat(territory(data, "New York").getMatches(InPort::isInPort)).isEmpty();
    assertThat(fleet).as("a Japanese destroyer off Hawaii").allMatch(InPort::isInPort);
    final ConcurrentBattleCalculator battles = new ConcurrentBattleCalculator();
    battles.setGameData(data).join();
    final ProOddsCalculator calc = new ProOddsCalculator(battles);
    final ProData proData = new ProData();
    proData.initializeSimulation(null, data, usa);
    for (int i = 0; i < 20; i++) {
      assertThat(
              battles
                  .calculate(
                      usa,
                      japan,
                      p29,
                      hawaiiWarships(fleet),
                      patrol,
                      List.of(),
                      List.of(),
                      false,
                      1)
                  .getAverageAttackingUnitsRemaining())
          .as("a battleship damaged in the battle is not lost")
          .filteredOn(u -> u.getType().getName().startsWith("battleship"))
          .hasSize(2);
    }
    ProPorts.breakOut(proData, calc, data, usa, moves);
    assertThat(p29.getUnits()).containsAll(hawaiiWarships(fleet));
    assertThat(data.getBattleDelegate().getBattleTracker().hasPendingNonBombingBattle(p29))
        .isTrue();
    moves.end();

    // the battle over, a Japanese fleet far stronger than the Americans' comes within reach
    p29.getUnitCollection().removeAll(patrol);
    final Territory near =
        data.getMap().getNeighbors(p29, Matches.territoryIsWater()).iterator().next();
    near.getUnitCollection()
        .addAll(data.getUnitTypeList().getUnitTypeOrThrow("battleship").create(12, japan));
    data.getSequence().setRoundAndStep(1, "Non Combat Move", usa);
    moves.setDelegateBridgeAndPlayer(bridge(data, usa, 0));
    battles.setGameData(data).join();
    proData.initializeSimulation(null, data, usa);
    assertThat(ProPorts.enter(proData, calc, data, usa, moves)).isTrue();
    assertThat(fleet).allMatch(InPort::isInPort);
    assertThat(territory(data, "New York").getMatches(InPort::isInPort))
        .as("no danger off New York")
        .isEmpty();
  }

  private static List<Unit> hawaiiWarships(final List<Unit> fleet) {
    return fleet.stream().filter(Matches.unitIsSeaTransport().negate()).toList();
  }

  /**
   * Rule 10.6.4, at Pearl Harbor: one round in which fighters fight fighters first, Target
   * Selection hits are the attacker's choice, and the facility rolls a die for each aircraft. A
   * port attack is undone with its move.
   */
  @Test
  void aircraftAttackShipsInPort() {
    for (final int die : List.of(2, 3)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(PortAttacks.inUse(data), "the full map only");
      final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
      final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
      declareWar(data, japan, usa);
      final Territory hawaii = territory(data, "Hawaii");
      final Territory p28 = territory(data, "P28");
      final Territory p29 = territory(data, "P29");
      final List<Unit> aircraft = create(data, p28, japan, "fighter", 2);
      aircraft.addAll(create(data, p28, japan, "tactical_bomber", 1));
      create(data, p28, japan, "fleet_carrier", 2);
      final List<Unit> ships = hawaii.getMatches(InPort::isInPort);
      final List<Unit> interceptor = create(data, hawaii, usa, "fighter", 1);
      final int hitPoints = hitPoints(ships);

      final IDelegateBridge bridge = bridge(data, japan, die);
      final Player remote = remote(bridge);
      final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
      final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
      data.getSequence().setRoundAndStep(1, "Combat Move", japan);
      moves.setDelegateBridgeAndPlayer(bridge);
      moves.start();
      assertThat(hawaii.getMatches(u -> isType(u, "militia")))
          .as("with the crews of a heavy cruiser and two battleships")
          .hasSize(4);
      when(remote.shouldBomberBomb(p29)).thenReturn(true);
      final MoveDescription strike = new MoveDescription(aircraft, new Route(p28, p29));
      assertThat(moves.performMove(strike)).isEmpty();
      assertThat(tracker.getPendingBattle(p29, BattleType.PORT_ATTACK).getAttackingUnits())
          .containsExactlyInAnyOrderElementsOf(aircraft);
      assertThat(moves.undoMove(0)).isNull();
      assertThat(tracker.getPendingBattles(p29)).isEmpty();
      assertThat(moves.performMove(strike)).isEmpty();
      assertThat(tracker.hasPendingNonBombingBattle(p29)).isFalse();
      moves.end();

      when(remote.selectUnitsQuery(any(), any(), anyString())).thenReturn(interceptor);
      data.getSequence().setRoundAndStep(1, "Combat", japan);
      data.getBattleDelegate().setDelegateBridgeAndPlayer(bridge);
      data.getBattleDelegate().start();
      assertThat(tracker.getPendingBattles(p29)).isEmpty();
      assertThat(hawaii.getUnits())
          .as("the interceptor is shot down")
          .doesNotContain(interceptor.get(0));
      assertThat(p29.getMatches(Matches.unitIsAir()))
          .as("anti-aircraft fire hits at 3")
          .hasSize(die == 2 ? 0 : 2);
      final List<Unit> left = hawaii.getMatches(InPort::isInPort);
      assertThat(hitPoints(left)).as("a fighter and the bomber hit").isEqualTo(hitPoints - 2);
      if (die == 2) {
        assertThat(left.stream().filter(u -> u.getType().getName().startsWith("battleship")))
            .as("the bomber's Target Selection hit sinks the battleship the fighter damaged")
            .hasSize(1);
      }
      data.getBattleDelegate().end();
      assertThat(hawaii.getMatches(u -> isType(u, "militia"))).hasSize(1);
      assertThat(left).allMatch(u -> u.getCrewAshore() == null && u.getSkeletonCrew() == 0);
    }
  }

  /**
   * Rule 11.5: a Capital Ship or Heavy Cruiser in port whose Militia is lost has a skeleton crew,
   * and stays in port until the end of its owner's next turn.
   */
  @Test
  void crewsOfShipsInPortDefendTheLandZone() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(ShipCrews.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    setIncome(data, usa, 70); // above the peacetime limits on its ships
    declareWar(data, japan, usa);
    final Territory hawaii = territory(data, "Hawaii");
    final Territory p29 = territory(data, "P29");
    final List<Unit> battleships = hawaii.getMatches(u -> isType(u, "battleship"));
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    moves.setDelegateBridgeAndPlayer(bridge(data, japan, 0));
    moves.start();
    final Unit lost = battleships.get(0).getCrewAshore();
    assertThat(hawaii.getUnits()).contains(lost, battleships.get(1).getCrewAshore());
    data.performChange(ChangeFactory.removeUnits(hawaii, List.of(lost)));
    moves.end();
    data.getSequence().setRoundAndStep(1, "Combat", japan);
    data.getBattleDelegate().setDelegateBridgeAndPlayer(bridge(data, japan, 0));
    data.getBattleDelegate().end();
    assertThat(battleships).extracting(Unit::getSkeletonCrew).containsExactly(1, 0);
    assertThat(battleships).allMatch(u -> u.getCrewAshore() == null);
    assertThat(hawaii.getMatches(u -> isType(u, "militia"))).hasSize(1);

    // the Place Units Phase of a turn that did not begin with the skeleton crew is too early
    final PlaceDelegate place = new PlaceDelegate();
    place.initialize("place", "place");
    final Runnable placeUnits =
        () -> {
          data.getSequence().setRoundAndStep(1, "Place", usa);
          place.setDelegateBridgeAndPlayer(bridge(data, usa, 0));
          place.start();
          place.end();
        };
    placeUnits.run();
    assertThat(battleships.get(0).getSkeletonCrew()).isEqualTo(1);
    data.getSequence().setRoundAndStep(1, "Combat Move", usa);
    moves.setDelegateBridgeAndPlayer(bridge(data, usa, 0));
    moves.start();
    final Route out = new Route(hawaii, p29);
    assertThat(moves.performMove(new MoveDescription(battleships.subList(0, 1), out)))
        .hasValueSatisfying(e -> assertThat(e).contains("skeleton crew"));
    assertThat(moves.performMove(new MoveDescription(battleships.subList(1, 2), out))).isEmpty();
    moves.end();
    placeUnits.run();
    assertThat(battleships.get(0).getSkeletonCrew()).isZero();
  }

  /**
   * Rule 10.4: a base sends up to three units into an adjacent battle, its owner choosing among the
   * Aligned nations' units too; Radar lifts the limit. They go back afterwards, and are lost with
   * their land zone.
   */
  @Test
  void basesScrambleIntoAdjacentBattles() {
    for (final String theCase : List.of("returns", "captured", "radar")) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(ScrambleLogic.isByBase(data), "the full map only");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      declareWar(data, germany, britain);
      final Territory western = territory(data, "Western Germany");
      final Territory a11 = territory(data, "A11");
      create(data, western, germany, "airbase", 1);
      create(data, western, germany, "fighter", 3);
      final List<Unit> destroyers = inPort(data, western, a11, germany, "destroyer", 4);
      final List<Unit> transports = inPort(data, western, a11, germany, "naval_transport", 1);
      final List<Unit> submarines = inPort(data, western, a11, germany, "submarine", 1);
      for (final Territory sea : List.of(a11, territory(data, "A10"))) {
        create(data, sea, germany, "destroyer", 1);
        create(data, sea, britain, "destroyer", 1);
      }
      if (theCase.equals("radar")) {
        TechTracker.addAdvance(
            germany,
            bridge(data, germany, 0),
            TechAdvance.getTechAdvances(data.getTechnologyFrontier()).stream()
                .filter(a -> a.getName().equals("Radar"))
                .findFirst()
                .orElseThrow());
      }
      final IDelegateBridge bridge = bridge(data, britain, 11);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(any())).thenReturn(true);
      when(remote.scrambleUnitsQuery(any(), any()))
          .thenAnswer(
              invocation -> {
                final Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>> possible =
                    invocation.getArgument(1);
                final Map<Territory, Collection<Unit>> all = new HashMap<>();
                if (a11.equals(invocation.getArgument(0))) {
                  possible.forEach(
                      (from, bases) ->
                          all.put(
                              from,
                              bases.getSecond().stream()
                                  .limit(ScrambleLogic.getMaxScrambleCount(bases.getFirst()))
                                  .toList()));
                }
                return all;
              });
      data.getSequence().setRoundAndStep(1, "Combat", britain);
      data.getBattleDelegate().setDelegateBridgeAndPlayer(bridge);
      data.getBattleDelegate().start();
      final List<Unit> scrambled = a11.getMatches(Unit::getWasScrambled);
      final boolean radar = theCase.equals("radar");
      assertThat(scrambled.stream().filter(u -> isType(u, "fighter"))).hasSize(radar ? 4 : 3);
      assertThat(scrambled.stream().filter(destroyers::contains)).hasSize(radar ? 4 : 3);
      assertThat(scrambled).containsAll(submarines).doesNotContainAnyElementsOf(transports);
      assertThat(scrambled.stream().filter(u -> isType(u, "seaplane"))).hasSize(1);
      assertThat(scrambled).noneMatch(InPort::isInPort);
      assertThat(
              data.getBattleDelegate()
                  .getBattleTracker()
                  .getPendingBattle(a11, BattleType.NORMAL)
                  .getDefendingUnits())
          .containsAll(scrambled);

      if (theCase.equals("captured")) {
        data.performChange(ChangeFactory.changeOwner(western, britain));
      }
      data.getBattleDelegate().end();
      assertThat(a11.getUnits()).doesNotContainAnyElementsOf(scrambled);
      if (theCase.equals("captured")) {
        assertThat(western.getUnits()).doesNotContainAnyElementsOf(scrambled);
      } else {
        assertThat(western.getUnits()).containsAll(scrambled);
        assertThat(destroyers).allMatch(InPort::isInPort);
      }
    }
  }

  /**
   * Rule 11.5: when a raid damages a facility, up to three ships may leave at once, to fight an
   * enemy Surface Warship there; the others stay until it is repaired.
   */
  @Test
  void shipsLeaveADamagedFacility() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(ShipCrews.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    declareWar(data, germany, britain);
    final Territory western = territory(data, "Western Germany");
    final Territory london = territory(data, "London");
    final Territory a11 = territory(data, "A11");
    final Territory a23 = territory(data, "A23");
    data.performChange(
        ChangeFactory.removeUnits(a11, a11.getMatches(Matches.unitIsOwnedBy(germany))));
    final List<Unit> destroyers = inPort(data, western, a11, germany, "destroyer", 4);
    final Unit yard = destroyers.get(0).getInPort();
    create(data, a11, britain, "light_cruiser", 1);
    // a second battle, so that the delegate does not fight the only one
    create(data, a23, britain, "destroyer", 1);
    create(data, a23, germany, "destroyer", 1);
    final List<Unit> bombers = create(data, london, britain, "strategic_bomber", 1);

    final IDelegateBridge bridge = bridge(data, britain, 5);
    final Player remote = remote(bridge);
    when(remote.shouldBomberBomb(western)).thenReturn(true);
    when(remote.selectAttackUnits(any())).thenReturn(true);
    when(remote.whatShouldBomberBomb(any(), any(), any())).thenReturn(yard);
    when(remote.selectUnitsQuery(any(), any(), anyString()))
        .thenReturn(destroyers, destroyers.subList(0, 3));
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", britain);
    moves.setDelegateBridgeAndPlayer(bridge);
    assertThat(
            moves.performMove(new MoveDescription(bombers, new Route(london, a23, a11, western))))
        .isEmpty();
    moves.end();
    data.getSequence().setRoundAndStep(1, "Combat", britain);
    data.getBattleDelegate().setDelegateBridgeAndPlayer(bridge);
    data.getBattleDelegate().start();
    assertThat(yard.getUnitDamage()).isPositive();
    assertThat(a11.getUnits()).as("four were too many").containsAll(destroyers.subList(0, 3));
    assertThat(destroyers.subList(0, 3)).noneMatch(InPort::isInPort);
    assertThat(
            data.getBattleDelegate()
                .getBattleTracker()
                .getPendingBattle(a11, BattleType.NORMAL)
                .getDefendingUnits())
        .containsAll(destroyers.subList(0, 3));

    assertThat(InPort.isKept(destroyers.get(3))).isTrue();
    data.getSequence().setRoundAndStep(1, "Combat Move", germany);
    moves.setDelegateBridgeAndPlayer(bridge(data, germany, 0));
    final MoveDescription leave =
        new MoveDescription(destroyers.subList(3, 4), new Route(western, a11));
    assertThat(moves.performMove(leave))
        .hasValueSatisfying(e -> assertThat(e).contains("until it is repaired"));
    damage(data, yard, western, 0);
    assertThat(moves.performMove(leave)).isEmpty();
  }

  /**
   * The AI attacks ships in port when it should gain by it, and its battle odds count the crews of
   * ships in port on land and the ships themselves when they scramble.
   */
  @Test
  void aiAttacksPorts() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(PortAttacks.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    declareWar(data, japan, usa);
    final Territory hawaii = territory(data, "Hawaii");
    final Territory p28 = territory(data, "P28");
    final Territory p29 = territory(data, "P29");
    final List<Unit> strike = create(data, p28, japan, "tactical_bomber", 6);
    create(data, p28, japan, "fleet_carrier", 3);
    final List<Unit> interceptors = create(data, hawaii, usa, "fighter", 12);

    final ConcurrentBattleCalculator battles = new ConcurrentBattleCalculator();
    battles.setGameData(data).join();
    final ProOddsCalculator calc = new ProOddsCalculator(battles);
    final ProData proData = new ProData();
    proData.initializeSimulation(null, data, japan);
    final List<Unit> ships = hawaii.getMatches(InPort::isInPort);
    final List<Unit> landing =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, japan);
    final List<Unit> destroyer =
        data.getUnitTypeList().getUnitTypeOrThrow("destroyer").createTemp(1, japan);
    assertThat(
            calc.calculateBattleResults(proData, hawaii, landing, ships, List.of())
                .getWinPercentage())
        .as("three crews against one infantry")
        .isLessThan(50);
    assertThat(
            calc.calculateBattleResults(proData, p29, destroyer, ships, List.of())
                .getWinPercentage())
        .isLessThan(10);

    final IDelegateBridge bridge = bridge(data, japan, 0);
    final Player remote = remote(bridge);
    when(remote.shouldBomberBomb(p29)).thenReturn(true);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    moves.setDelegateBridgeAndPlayer(bridge);
    final IntegerMap<UnitType> values = new TuvCostsCalculator().getCostsForTuv(japan);
    ProPortAttacks.attack(data, japan, values, moves);
    assertThat(p28.getUnits()).as("twelve fighters defend").containsAll(strike);
    data.performChange(ChangeFactory.removeUnits(hawaii, interceptors));
    ProPortAttacks.attack(data, japan, values, moves);
    assertThat(
            data.getBattleDelegate()
                .getBattleTracker()
                .getPendingBattle(p29, BattleType.PORT_ATTACK)
                .getAttackingUnits())
        .containsExactlyInAnyOrderElementsOf(strike);
  }

  /**
   * Rules 9.4.4 and 9.4.5: surface warships at sea become escorts, and Battlecruisers raiders, in
   * combat movement. An escort that moves is one no more; a raider has no Naval Supply penalty, and
   * is taken off only before any move.
   */
  @Test
  void warshipsBecomeEscortsAndRaiders() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(EscortsAndRaiders.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final Territory a19 = territory(data, "A19");
    final Territory a18 = territory(data, "A18");
    final List<Unit> destroyers = create(data, a19, japan, "destroyer", 2);
    final List<Unit> transport = create(data, a19, japan, "naval_transport", 1);
    final List<Unit> battlecruiser = create(data, a19, japan, "battlecruiser", 1);
    final Unit raider = battlecruiser.get(0);
    assertThat(SupplyPaths.of(data, japan).sea()).doesNotContain(a19);

    final IDelegateBridge bridge = bridge(data, japan, 0);
    remote(bridge);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    assertThat(moves.designate(destroyers, Role.RAIDER)).isPresent();
    assertThat(moves.designate(transport, Role.ESCORT)).isPresent();
    assertThat(moves.designate(destroyers, Role.ESCORT)).isEmpty();
    assertThat(destroyers).allMatch(Unit::isEscort);
    assertThat(raider.getMovementLeft()).isEqualByComparingTo("2");
    assertThat(moves.designate(battlecruiser, Role.RAIDER)).isEmpty();
    assertThat(raider.getMovementLeft()).as("no Naval Supply").isEqualByComparingTo("3");
    assertThat(moves.designate(battlecruiser, Role.NONE)).isEmpty();
    assertThat(raider.getMovementLeft()).isEqualByComparingTo("2");
    assertThat(moves.designate(battlecruiser, Role.RAIDER)).isEmpty();

    final List<Unit> escort = List.of(destroyers.get(0));
    assertThat(moves.performMove(new MoveDescription(escort, new Route(a19, a18)))).isEmpty();
    assertThat(destroyers).extracting(Unit::isEscort).containsExactly(false, true);
    assertThat(moves.undoMove(0)).isNull();
    assertThat(destroyers).allMatch(Unit::isEscort);
    assertThat(moves.performMove(new MoveDescription(battlecruiser, new Route(a19, a18))))
        .isEmpty();
    assertThat(moves.designate(battlecruiser, Role.NONE)).as("it has moved").isPresent();
    assertThat(moves.designate(List.of(destroyers.get(1)), Role.NONE)).isEmpty();
    moves.end();

    data.getSequence().setRoundAndStep(2, "Combat Move", japan);
    moves.start();
    assertThat(destroyers).extracting(Unit::isEscort).containsExactly(true, false);
    assertThat(EscortsAndRaiders.isRaider(raider)).isTrue();
    assertThat(moves.designate(battlecruiser, Role.NONE)).as("a new turn").isEmpty();
  }

  /**
   * Rule 9.4.4: a raider slips through a sea zone with enemy warships when it wins the
   * Battlecruiser die roll; otherwise its move ends there, in combat. Enemy escorts and raiders are
   * in no one's way.
   */
  @Test
  void raidersSlipThroughEnemySeaZones() {
    for (final boolean caught : List.of(false, true)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(EscortsAndRaiders.inUse(data), "the full map only");
      final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
      final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
      declareWar(data, japan, usa);
      final Territory p27 = territory(data, "P27");
      final Territory p28 = territory(data, "P28");
      final Territory p29 = territory(data, "P29");
      final List<Unit> raider = create(data, p27, japan, "battlecruiser", 1);
      final List<Unit> destroyer = create(data, p27, japan, "destroyer", 1);
      final Unit enemy = create(data, p28, usa, "destroyer", 1).get(0);

      // 1 + 6 against 12 + 1, or 12 + 6 against 1 + 1
      final IDelegateBridge bridge = bridge(data, japan, 0);
      diceByPlayer(bridge, japan, caught ? 0 : 11, caught ? 11 : 0);
      remote(bridge);
      final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
      final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
      data.getSequence().setRoundAndStep(1, "Combat Move", japan);
      moves.setDelegateBridgeAndPlayer(bridge);
      moves.start();
      final MoveDescription slip = new MoveDescription(raider, new Route(p27, p28, p29));
      assertThat(moves.performMove(slip)).as("not a raider").isPresent();
      assertThat(moves.designate(raider, Role.RAIDER)).isEmpty();
      assertThat(moves.performMove(slip)).isEmpty();
      assertThat((caught ? p28 : p29).getUnits()).contains(raider.get(0));
      assertThat(tracker.hasPendingNonBombingBattle(p28)).isEqualTo(caught);
      assertThat(moves.undoMove(0)).as("dice were rolled").isNotNull();
      if (caught) {
        assertThat(raider.get(0).getMovementLeft()).isNotPositive();
        continue;
      }
      final MoveDescription pass = new MoveDescription(destroyer, new Route(p27, p28, p29));
      assertThat(moves.performMove(pass)).as("a destroyer in the way").isPresent();
      data.performChange(ChangeFactory.unitPropertyChange(enemy, true, Unit.PropertyName.ESCORT));
      assertThat(moves.performMove(pass)).as("an escort").isEmpty();
      assertThat(tracker.hasPendingNonBombingBattle(p28)).isFalse();
    }
  }

  /**
   * Rules 9.4.4 and 10.7: the attacker chooses to engage a raider, which slips away when it wins
   * the die roll; otherwise they fight one round, in which the raider has Target Selection.
   */
  @Test
  void raidersAreEngagedForOneRound() {
    for (final String outcome : List.of("ignored", "slips away", "fights")) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(EscortsAndRaiders.inUse(data), "the full map only");
      final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
      final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
      declareWar(data, japan, usa);
      final Territory p27 = territory(data, "P27");
      final Territory p28 = territory(data, "P28");
      final List<Unit> attackers = create(data, p27, japan, "destroyer", 3);
      attackers.addAll(create(data, p27, japan, "heavy_cruiser", 1));
      final Unit raider = create(data, p28, usa, "battlecruiser", 1).get(0);
      data.performChange(ChangeFactory.unitPropertyChange(raider, 2, Unit.PropertyName.RAIDER));

      // 1 + 6 against 12 + 4; in battle the raider hits and the Japanese miss
      final boolean fights = outcome.equals("fights");
      final IDelegateBridge bridge = bridge(data, japan, 0);
      diceByPlayer(bridge, japan, fights ? 11 : 0, 0);
      final Player remote = remote(bridge);
      when(remote.acceptAction(any(), anyString(), anyBoolean()))
          .thenReturn(!outcome.equals("ignored"));
      final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
      data.getSequence().setRoundAndStep(1, "Combat Move", japan);
      moves.setDelegateBridgeAndPlayer(bridge);
      moves.start();
      assertThat(moves.performMove(new MoveDescription(attackers, new Route(p27, p28)))).isEmpty();
      moves.end();
      fightAt(data, bridge, japan, p28);
      assertThat(p28.getUnits()).as(outcome).contains(raider);
      assertThat(p28.getMatches(Matches.unitIsOwnedBy(japan)))
          .as(outcome + ": one round, and the cruiser is the raider's choice")
          .hasSize(fights ? 3 : 4)
          .allMatch(u -> !fights || isType(u, "destroyer"));
    }
  }

  /** Rule 9.4.4: a raider attacks naval units alone, and cannot go in port. */
  @Test
  void raidersAttackAlone() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(EscortsAndRaiders.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    declareWar(data, japan, usa);
    final Territory p27 = territory(data, "P27");
    final Territory p28 = territory(data, "P28");
    final List<Unit> raider = create(data, p27, japan, "battlecruiser", 1);
    final List<Unit> destroyer = create(data, p27, japan, "destroyer", 1);
    final List<Unit> both = new ArrayList<>(raider);
    both.addAll(destroyer);
    create(data, p28, usa, "naval_transport", 1);

    final IDelegateBridge bridge = bridge(data, japan, 0);
    remote(bridge);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    final Route route = new Route(p27, p28);
    assertThat(moves.designate(raider, Role.RAIDER)).isEmpty();
    assertThat(moves.performMove(new MoveDescription(both, route))).isPresent();
    assertThat(moves.performMove(new MoveDescription(raider, route))).isEmpty();
    assertThat(moves.performMove(new MoveDescription(destroyer, route))).isPresent();
    assertThat(moves.undoMove(0)).isNull();
    assertThat(moves.performMove(new MoveDescription(destroyer, route))).isEmpty();
    assertThat(moves.designate(destroyer, Role.ESCORT)).as("it attacks").isPresent();
    assertThat(moves.performMove(new MoveDescription(raider, route))).isPresent();

    final Territory p29 = territory(data, "P29");
    final Unit american = create(data, p29, usa, "battlecruiser", 1).get(0);
    assertThat(InPort.ports(data, usa, american, p29)).isNotEmpty();
    data.performChange(ChangeFactory.unitPropertyChange(american, 2, Unit.PropertyName.RAIDER));
    assertThat(InPort.ports(data, usa, american, p29)).as("a raider stays at sea").isEmpty();
  }

  /** Units sharing a sea zone with enemies fight only when their owner chooses to. */
  @Test
  void unitsSharingASeaZoneMayFight() {
    for (final boolean attack : List.of(false, true)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(EscortsAndRaiders.inUse(data), "the full map only");
      final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
      final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
      declareWar(data, japan, usa);
      final Territory p28 = territory(data, "P28");
      create(data, p28, japan, "destroyer", 2);
      final Unit escort = create(data, p28, japan, "destroyer", 1).get(0);
      data.performChange(ChangeFactory.unitPropertyChange(escort, true, Unit.PropertyName.ESCORT));
      create(data, p28, usa, "destroyer", 1);

      final IDelegateBridge bridge = bridge(data, japan, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(p28)).thenReturn(attack);
      fightAt(data, bridge, japan, p28);
      assertThat(p28.getMatches(Matches.unitIsOwnedBy(usa))).hasSize(attack ? 0 : 1);
      assertThat(p28.getUnits()).contains(escort);
      assertThat(p28.getMatches(Matches.unitIsOwnedBy(japan))).hasSize(attack ? 2 : 3);
    }
  }

  /**
   * The AI makes a lone Battlecruiser far from port a raider, and two warships escorts on its
   * convoy line with an enemy submarine near; at the start of its turn it takes them off.
   */
  @Test
  void aiDesignatesEscortsAndRaiders() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(EscortsAndRaiders.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, britain, germany);
    final Territory a19 = territory(data, "A19");
    final Territory p28 = territory(data, "P28");
    assertThat(a19.getUnits()).isEmpty();
    final List<Unit> destroyers = create(data, a19, britain, "destroyer", 2);
    final Unit cruiser = create(data, a19, britain, "heavy_cruiser", 1).get(0);
    final Unit battlecruiser = create(data, p28, britain, "battlecruiser", 1).get(0);

    final IDelegateBridge bridge = bridge(data, britain, 0);
    remote(bridge);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", britain);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    final IntegerMap<UnitType> values = new TuvCostsCalculator().getCostsForTuv(britain);
    create(data, territory(data, "A18"), germany, "submarine", 1);
    ProEscorts.designate(data, britain, values, moves);
    assertThat(destroyers).allMatch(Unit::isEscort);
    assertThat(cruiser.isEscort()).isFalse();
    assertThat(EscortsAndRaiders.isRaider(battlecruiser)).isTrue();
    ProEscorts.clear(data, britain, moves);
    assertThat(destroyers).noneMatch(Unit::isEscort);
    assertThat(EscortsAndRaiders.isRaider(battlecruiser)).isFalse();
  }

  /**
   * Rule 10.9's first example, in A44: an Advanced Submarine rolls 6 + 4 against 1, and Great
   * Britain loses 9 IPP, from the lines in the attacker's order. The lines lose no more than their
   * values (15) until the end of Great Britain's turn. The British Convoys bonus is off while the
   * raider is there.
   */
  @Test
  void convoyRaidsTakeIncome() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(ConvoyRaids.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Territory a44 = emptySea(data, "A44");
    final List<Unit> submarine = create(data, a44, germany, "advanced_submarine", 1);
    final List<Unit> destroyer = create(data, a44, germany, "destroyer", 1);
    final List<String> lines = List.of("Mediterranean Line", "West African Line", "Atlantic Line");

    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    diceByPlayer(bridge, germany, 5, 0);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    assertThat(moves.raidConvoys(submarine, lines)).as("at peace").isPresent();
    declareWar(data, germany, britain);
    final int bonus = bonus(data, britain);
    assertThat(moves.raidConvoys(destroyer, lines)).as("a destroyer").isPresent();
    assertThat(moves.raidConvoys(submarine, List.of("East Asian Line"))).isPresent();
    assertThat(moves.raidConvoys(submarine, lines)).isEmpty();
    assertThat(submarine.get(0).getConvoyRaid()).isEqualTo(lines);
    assertThat(moves.raidConvoys(submarine, List.of())).isEmpty();
    assertThat(ConvoyRaids.isRaiding(submarine.get(0))).isFalse();
    assertThat(moves.raidConvoys(submarine, lines)).isEmpty();

    final int pus = britain.getResources().getQuantity(Constants.PUS);
    final int enough = 40;
    data.performChange(
        ChangeFactory.changeResourcesChange(
            britain, data.getResourceList().getResourceOrThrow(Constants.PUS), enough - pus));
    final Supplier<List<Integer>> lost =
        () ->
            lines.stream()
                .map(
                    name ->
                        ConvoyLines.in(data, a44).stream()
                            .filter(l -> l.name().equals(name))
                            .mapToInt(ConvoyRaids::lost)
                            .sum())
                .toList();
    makeRaids(data, bridge, germany);
    assertThat(britain.getResources().getQuantity(Constants.PUS)).isEqualTo(enough - 9);
    assertThat(lost.get()).containsExactly(6, 3, 0);
    assertThat(ConvoyRaids.isRaiding(submarine.get(0))).isFalse();
    assertThat(bonus(data, britain)).as("the British Convoys bonus").isEqualTo(bonus - 2);

    // again before Great Britain's turn is over: only 6 are left
    final MoveDelegate again = combatMove(data, bridge, germany);
    assertThat(bonus(data, britain)).as("a raid is over next turn").isEqualTo(bonus);
    assertThat(again.raidConvoys(submarine, lines)).isEmpty();
    makeRaids(data, bridge, germany);
    assertThat(britain.getResources().getQuantity(Constants.PUS)).isEqualTo(enough - 15);
    assertThat(lost.get()).containsExactly(6, 3, 6);

    final EndTurnDelegate endTurn = new EndTurnDelegate();
    endTurn.initialize("endTurn", "endTurn");
    data.getSequence().setRoundAndStep(1, "Collect Income", britain);
    final IDelegateBridge british = bridge(data, britain, 0);
    remote(british);
    endTurn.setDelegateBridgeAndPlayer(british);
    endTurn.start();
    endTurn.end();
    assertThat(lost.get()).containsExactly(0, 0, 0);

    data.performChange(ChangeFactory.changeOwner(territory(data, "Southern England"), germany));
    assertThat(ConvoyRaids.targets(data, germany, a44))
        .as("the Atlantic Line is closed")
        .extracting(ConvoyLines.Line::name)
        .containsExactlyInAnyOrder("Mediterranean Line", "West African Line");
  }

  /**
   * Rule 10.9's modifiers: Radar for both sides, Advanced Submarines for a wolfpack, and for the
   * defender Anti-submarine Warfare, Long-range Aircraft and each escort; a technology counts once
   * when the lines of several nations are raided together.
   */
  @Test
  void convoyRollModifiers() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(ConvoyRaids.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    final GamePlayer anzac = data.getPlayerList().getPlayerId("ANZAC");
    final GamePlayer fec = data.getPlayerList().getPlayerId("FEC");
    List.of(usa, anzac, fec).forEach(p -> declareWar(data, japan, p));
    final Territory p50 = emptySea(data, "P50");
    final Unit submarine = create(data, p50, japan, "submarine", 1).get(0);
    final Unit battlecruiser = create(data, p50, japan, "battlecruiser", 1).get(0);
    assertThat(ConvoyRaids.attackBonus(data, submarine, 2)).isEqualTo(2);
    assertThat(ConvoyRaids.attackBonus(data, battlecruiser, 2)).isEqualTo(2);
    addTechnology(data, japan, "Radar");
    addTechnology(data, japan, "Advanced Submarines");
    assertThat(ConvoyRaids.attackBonus(data, submarine, 1)).isEqualTo(3);
    assertThat(ConvoyRaids.attackBonus(data, submarine, 2)).isEqualTo(4);
    assertThat(ConvoyRaids.attackBonus(data, battlecruiser, 2)).isEqualTo(3);

    final List<ConvoyLines.Line> lines = ConvoyRaids.targets(data, japan, p50);
    assertThat(lines).extracting(ConvoyLines.Line::owner).contains(usa, anzac, fec);
    final List<ConvoyLines.Line> american =
        lines.stream().filter(l -> l.owner().equals(usa)).toList();
    assertThat(ConvoyRaids.defenseBonus(data, japan, p50, lines)).isZero();
    addTechnology(data, usa, "Radar");
    addTechnology(data, anzac, "Radar");
    assertThat(ConvoyRaids.defenseBonus(data, japan, p50, lines)).as("Radar once").isEqualTo(1);
    addTechnology(data, anzac, "Long-range Aircraft");
    assertThat(ConvoyRaids.defenseBonus(data, japan, p50, lines)).isEqualTo(2);
    assertThat(ConvoyRaids.defenseBonus(data, japan, p50, american)).isEqualTo(1);
    assertThat(ConvoyRaids.defenseRoll(data, american)).isZero();
    addTechnology(data, usa, "Anti-Submarine Warfare");
    assertThat(ConvoyRaids.defenseBonus(data, japan, p50, american)).isEqualTo(2);
    assertThat(ConvoyRaids.defenseRoll(data, american)).isEqualTo(2);
    create(data, p50, usa, "destroyer", 1);
    assertThat(ConvoyRaids.defenseBonus(data, japan, p50, american)).as("no escort").isEqualTo(2);
    final Unit escort = create(data, p50, usa, "destroyer", 1).get(0);
    data.performChange(ChangeFactory.unitPropertyChange(escort, true, Unit.PropertyName.ESCORT));
    assertThat(ConvoyRaids.defenseBonus(data, japan, p50, american)).isEqualTo(3);
  }

  /**
   * Rule 10.9: after the raids each escort rolls once against the raiding submarines, and
   * Anti-submarine Warfare once against each of them; nothing rolls against Battlecruisers.
   */
  @Test
  void convoysAreDefendedAgainstSubmarines() {
    for (final boolean technology : List.of(false, true)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(ConvoyRaids.inUse(data), "the full map only");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      declareWar(data, germany, britain);
      final Territory a19 = emptySea(data, "A19");
      final List<Unit> raiders = create(data, a19, germany, "battlecruiser", 1);
      final Unit advanced = create(data, a19, germany, "advanced_submarine", 1).get(0);
      final Unit submarine = create(data, a19, germany, "submarine", 1).get(0);
      raiders.addAll(List.of(submarine, advanced));
      if (technology) {
        addTechnology(data, britain, "Anti-Submarine Warfare");
      } else {
        final Unit escort = create(data, a19, britain, "destroyer", 1).get(0);
        data.performChange(
            ChangeFactory.unitPropertyChange(escort, true, Unit.PropertyName.ESCORT));
      }
      final IDelegateBridge bridge = bridge(data, germany, 0);
      remote(bridge);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      assertThat(moves.raidConvoys(raiders, List.of("Europe-America Line"))).isEmpty();
      makeRaids(data, bridge, germany);
      assertThat(a19.getMatches(Matches.unitIsOwnedBy(germany)))
          .as(technology ? "one roll for each submarine" : "the escort sinks the weaker one")
          .containsExactlyInAnyOrderElementsOf(
              technology ? raiders.subList(0, 1) : List.of(raiders.get(0), advanced));
    }
  }

  /**
   * Raiding submarines fight in no battle, even where they moved in on enemy ships; a Battlecruiser
   * that moved in attacks instead. Moving or undoing a move takes a declared raid back.
   */
  @Test
  void convoyRaidersStayOutOfBattle() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(ConvoyRaids.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    declareWar(data, germany, britain);
    final Territory a18 = emptySea(data, "A18");
    final Territory a19 = emptySea(data, "A19");
    final List<Unit> submarine = create(data, a18, germany, "submarine", 1);
    final List<Unit> battlecruiser = create(data, a18, germany, "battlecruiser", 1);
    final Unit destroyer = create(data, a19, britain, "destroyer", 1).get(0);
    final List<String> line = List.of("Europe-America Line");

    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    when(remote.selectAttackUnits(any())).thenReturn(true);
    when(remote.selectAttackSubs(any())).thenReturn(true);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    final Route route = new Route(a18, a19);
    assertThat(moves.raidConvoys(submarine, line)).isEmpty();
    assertThat(moves.performMove(new MoveDescription(submarine, route))).isEmpty();
    assertThat(ConvoyRaids.isRaiding(submarine.get(0))).as("it moved away").isFalse();
    assertThat(moves.performMove(new MoveDescription(battlecruiser, route))).isEmpty();
    assertThat(moves.raidConvoys(battlecruiser, line)).as("it attacks").isPresent();
    assertThat(moves.undoMove(1)).isNull();
    assertThat(moves.raidConvoys(submarine, line)).isEmpty();

    final int pus = britain.getResources().getQuantity(Constants.PUS);
    diceByPlayer(bridge, germany, 5, 0);
    fightAt(data, bridge, germany, a19);
    assertThat(a19.getUnits()).containsExactlyInAnyOrder(submarine.get(0), destroyer);
    data.getBattleDelegate().end();
    assertThat(britain.getResources().getQuantity(Constants.PUS))
        .as("6 + 2 against 1, but the line is worth 5")
        .isEqualTo(pus - Math.min(5, pus));
  }

  /** The AI moves a submarine to the convoy line nearby and raids it; a Battlecruiser raids too. */
  @Test
  void aiRaidsConvoys() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(ConvoyRaids.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    // nothing about that could sink them, and money to lose
    for (final Territory t : data.getMap().getTerritories()) {
      data.performChange(
          ChangeFactory.removeUnits(t, t.getMatches(Matches.unitIsSea().or(Matches.unitIsAir()))));
    }
    data.performChange(
        ChangeFactory.changeResourcesChange(
            britain, data.getResourceList().getResourceOrThrow(Constants.PUS), 40));
    final Unit submarine = create(data, territory(data, "A46"), germany, "submarine", 1).get(0);
    final Unit battlecruiser =
        create(data, territory(data, "A46"), germany, "battlecruiser", 1).get(0);

    final ConcurrentBattleCalculator battles = new ConcurrentBattleCalculator();
    battles.setGameData(data).join();
    final ProOddsCalculator calc = new ProOddsCalculator(battles);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    for (final boolean war : List.of(false, true)) {
      if (war) {
        declareWar(data, germany, britain);
      }
      final ProData proData = new ProData();
      proData.initializeSimulation(null, data, germany);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      ProConvoyRaids.raid(proData, calc, data, germany, moves);
      assertThat(List.of(submarine, battlecruiser))
          .allMatch(u -> ConvoyRaids.isRaiding(u) == war, "raiding: " + war);
    }
    assertThat(territory(data, "A44").getUnits())
        .as("the richest sea zone")
        .contains(submarine, battlecruiser);
    assertThat(EscortsAndRaiders.isRaider(battlecruiser)).isTrue();
  }

  /**
   * Rule 9.3.1: ranges (a fighter 1, a seaplane 2, or 3 from a Seaplane Base with Long-range
   * Aircraft), no strategic bombers, taking a patrol back, undoing the move, and landing with the
   * range as the movement.
   */
  @Test
  void aircraftGoOnMaritimeAirPatrol() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Territory england = territory(data, "Southern England");
    final Territory a21 = emptySea(data, "A21");
    final Territory a20 = emptySea(data, "A20");
    final Territory a19 = emptySea(data, "A19");
    final List<Unit> fighter = create(data, england, britain, "fighter", 1);
    final List<Unit> farFighter = create(data, england, britain, "fighter", 1);
    final List<Unit> seaplane = create(data, england, britain, "seaplane", 1);
    final List<Unit> farSeaplane = create(data, england, britain, "seaplane", 1);
    final List<Unit> strategic = create(data, england, britain, "strategic_bomber", 1);
    create(data, england, britain, "seaplane_base", 1);

    final IDelegateBridge bridge = bridge(data, britain, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, britain);
    final Route one = new Route(england, a21);
    final Route two = new Route(england, a21, a20);
    final Route three = new Route(england, a21, a20, a19);
    assertThat(moves.patrol(fighter, true)).as("over land").isPresent();
    assertThat(moves.performMove(new MoveDescription(fighter, one))).isEmpty();
    assertThat(moves.patrol(fighter, true)).isEmpty();
    assertThat(moves.performMove(new MoveDescription(farFighter, two))).isEmpty();
    assertThat(moves.patrol(farFighter, true))
        .hasValueSatisfying(e -> assertThat(e).contains("moved more than"));
    assertThat(moves.performMove(new MoveDescription(strategic, one))).isEmpty();
    assertThat(moves.patrol(strategic, true))
        .hasValueSatisfying(e -> assertThat(e).contains("cannot go on"));
    assertThat(moves.performMove(new MoveDescription(seaplane, two))).isEmpty();
    assertThat(moves.patrol(seaplane, true)).isEmpty();
    assertThat(moves.performMove(new MoveDescription(farSeaplane, three))).isEmpty();
    assertThat(moves.patrol(farSeaplane, true)).as("3 zones away").isPresent();
    addTechnology(data, britain, "Long-range Aircraft");
    assertThat(AirPatrol.range(farSeaplane.get(0))).isEqualTo(3);
    assertThat(moves.patrol(farSeaplane, true)).isEmpty();

    assertThat(moves.performMove(new MoveDescription(fighter, new Route(a21, a20))))
        .hasValueSatisfying(e -> assertThat(e).contains("off Maritime Air Patrol"));
    assertThat(moves.patrol(fighter, false)).isEmpty();
    assertThat(AirPatrol.isOnPatrol(fighter.get(0))).isFalse();
    assertThat(moves.patrol(fighter, true)).isEmpty();
    assertThat(moves.undoMove(0)).isNull();
    assertThat(AirPatrol.isOnPatrol(fighter.get(0))).as("its move was undone").isFalse();
    assertThat(england.getUnits()).contains(fighter.get(0));
    assertThat(moves.performMove(new MoveDescription(fighter, one))).isEmpty();
    assertThat(moves.patrol(fighter, true)).isEmpty();
    makeRaids(data, bridge, britain);
    assertThat(a21.getUnits()).contains(fighter.get(0));
    assertThat(a19.getUnits()).contains(farSeaplane.get(0));

    // it stays, for turns, and lands in non-combat movement
    final MoveDelegate next = combatMove(data, bridge, britain);
    assertThat(next.patrol(fighter, false)).as("no longer new").isPresent();
    assertThat(next.performMove(new MoveDescription(fighter, new Route(a21, england))))
        .hasValueSatisfying(e -> assertThat(e).contains("in non-combat movement"));
    next.end();
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    next.setDelegateBridgeAndPlayer(bridge);
    next.start();
    assertThat(fighter.get(0).getMovementLeft()).isEqualByComparingTo(BigDecimal.ONE);
    assertThat(next.performMove(new MoveDescription(fighter, new Route(a21, england)))).isEmpty();
    assertThat(AirPatrol.isOnPatrol(fighter.get(0))).isFalse();
    assertThat(AirPatrol.isOnPatrol(seaplane.get(0))).isTrue();
    next.end();
    assertThat(a20.getUnits()).contains(seaplane.get(0));
  }

  /** Aircraft on patrol without a landing spot within range are lost; a carrier is one. */
  @Test
  void airPatrolsNeedALandingSpot() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory a21 = emptySea(data, "A21");
    final Territory a20 = emptySea(data, "A20");
    for (final Territory t : data.getMap().getNeighbors(a21)) {
      if (t.isWater()) {
        emptySea(data, t.getName());
      }
    }
    final List<Unit> fighters = onPatrol(data, a21, britain, "fighter", 2);
    final Unit carrier = create(data, a20, britain, "light_carrier", 1).get(0);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    AirPatrol.removeStranded(bridge);
    assertThat(a21.getUnits()).containsAll(fighters);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Southern England"), germany));
    AirPatrol.removeStranded(bridge);
    assertThat(a21.getUnits()).as("room for one on the carrier").hasSize(1);
    data.performChange(ChangeFactory.removeUnits(a20, List.of(carrier)));
    AirPatrol.removeStranded(bridge);
    assertThat(a21.getUnits()).isEmpty();
  }

  /**
   * Rule 10.7: aircraft on patrol hit submarines, and each lets one Destroyer do so, but not an
   * Advanced Submarine. Submarines never hit aircraft, and submerge after the first round until the
   * end of the turn.
   */
  @Test
  void airPatrolsHuntSubmarines() {
    record Case(int fighters, int destroyers, String submarine, int left) {}

    for (final Case c :
        List.of(
            new Case(1, 0, "submarine", 2),
            new Case(1, 2, "submarine", 1),
            new Case(1, 2, "advanced_submarine", 2))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a21 = emptySea(data, "A21");
      onPatrol(data, a21, britain, "fighter", c.fighters());
      create(data, a21, britain, "destroyer", c.destroyers());
      create(data, a21, germany, c.submarine(), 3);

      final IDelegateBridge bridge = bridge(data, britain, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(a21)).thenReturn(true);
      when(remote.acceptAction(any(), anyString(), anyBoolean())).thenReturn(true);
      // without Destroyers the submarines roll hits too, with nothing they can hit
      diceByPlayer(bridge, britain, 0, c.destroyers() == 0 ? 0 : 11);
      fightAt(data, bridge, britain, a21);
      final List<Unit> submarines = a21.getMatches(Matches.unitIsOwnedBy(germany));
      assertThat(submarines).as(c.toString()).hasSize(c.left()).allMatch(Unit::getSubmerged);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain)))
          .hasSize(c.fighters() + c.destroyers());
      data.getBattleDelegate().end();

      final EndTurnDelegate endTurn = new EndTurnDelegate();
      endTurn.initialize("endTurn", "endTurn");
      data.getSequence().setRoundAndStep(1, "Collect Income", britain);
      endTurn.setDelegateBridgeAndPlayer(bridge);
      endTurn.start();
      endTurn.end();
      assertThat(submarines).noneMatch(Unit::getSubmerged);
    }
  }

  /**
   * Without aircraft on patrol among the attackers, submarines may decline combat and are safe; if
   * they join another defender, every attacker can hit them (the user's reading). Alone they always
   * decline.
   */
  @Test
  void submarinesMayDeclineCombat() {
    record Case(boolean join, boolean destroyer, int left) {}

    for (final Case c :
        List.of(new Case(false, true, 1), new Case(true, true, 0), new Case(true, false, 1))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a21 = emptySea(data, "A21");
      create(data, a21, britain, "destroyer", 2);
      create(data, a21, germany, "submarine", 1);
      create(data, a21, germany, "destroyer", c.destroyer() ? 1 : 0);
      final IDelegateBridge bridge = bridge(data, britain, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(a21)).thenReturn(true);
      when(remote.acceptAction(any(), anyString(), anyBoolean())).thenReturn(c.join());
      diceByPlayer(bridge, britain, 0, 11);
      fightAt(data, bridge, britain, a21);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(germany))).as(c.toString()).hasSize(c.left());
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain))).hasSize(2);
    }
  }

  /**
   * Seaplanes hit only submarines, and transports when nothing else is left; with Anti-submarine
   * Warfare one on patrol attacks at 5 when a submarine is there.
   */
  @Test
  void seaplanesHitSubmarinesAndTransports() {
    record Case(List<String> enemies, boolean technology, int die, int left, boolean lost) {}

    for (final Case c :
        List.of(
            new Case(List.of("destroyer"), false, 0, 1, true),
            new Case(List.of("naval_transport"), false, 0, 0, false),
            new Case(List.of("submarine", "naval_transport"), false, 0, 0, false),
            new Case(List.of("submarine"), false, 3, 1, false),
            new Case(List.of("submarine"), true, 4, 0, false),
            new Case(List.of("submarine"), true, 5, 1, false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      if (c.technology()) {
        addTechnology(data, britain, "Anti-Submarine Warfare");
      }
      final Territory a21 = emptySea(data, "A21");
      onPatrol(data, a21, britain, "seaplane", 1);
      c.enemies().forEach(type -> create(data, a21, germany, type, 1));
      final IDelegateBridge bridge = bridge(data, britain, 0);
      final Player remote = remote(bridge);
      when(remote.acceptAction(any(), anyString(), anyBoolean())).thenReturn(true);
      diceByPlayer(bridge, britain, c.die(), 0);
      fightAt(data, bridge, britain, a21);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(germany))).as(c.toString()).hasSize(c.left());
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain)))
          .as(c.toString())
          .hasSize(c.lost() ? 0 : 1);
    }
  }

  /** Aircraft on patrol are drawn into combat by attacking aircraft, and not by ships alone. */
  @Test
  void airPatrolsDeclineCombatWithShips() {
    for (final boolean aircraft : List.of(false, true)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      onPatrol(data, a21, britain, "fighter", 1);
      final List<Unit> attackers = create(data, a20, germany, "destroyer", 1);
      if (aircraft) {
        attackers.addAll(create(data, a20, germany, "light_carrier", 1));
        attackers.addAll(create(data, a20, germany, "fighter", 1));
      }
      final IDelegateBridge bridge = bridge(data, germany, 0);
      remote(bridge);
      diceByPlayer(bridge, germany, 0, 11);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      assertThat(moves.performMove(new MoveDescription(attackers, new Route(a20, a21)))).isEmpty();
      moves.end();
      fightAt(data, bridge, germany, a21);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain))).hasSize(aircraft ? 0 : 1);
      assertThat(a21.getUnits()).containsAll(attackers);
    }
  }

  /**
   * Rule 10.9 with aircraft: a medium bomber on patrol raids at +1. Enemy aircraft on patrol, and a
   * carrier's (the user's reading), stop it and add 2 each against a submarine; an escort fires at
   * it.
   */
  @Test
  void aircraftRaidAndProtectConvoys() {
    record Case(String raider, String protector, boolean patrol, int loss, boolean lost) {}

    for (final Case c :
        List.of(
            new Case("medium_bomber", "", false, 3, false),
            new Case("medium_bomber", "seaplane", true, 0, false),
            new Case("medium_bomber", "fighter", false, 0, false),
            new Case("medium_bomber", "destroyer", false, 2, true),
            new Case("submarine", "seaplane", true, 2, false),
            new Case("submarine", "", false, 4, false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      data.performChange(ChangeFactory.changeOwner(territory(data, "Newfoundland"), germany));
      data.performChange(
          ChangeFactory.changeResourcesChange(
              britain, data.getResourceList().getResourceOrThrow(Constants.PUS), 40));
      final Territory a18 = emptySea(data, "A18");
      final List<Unit> raider = create(data, a18, germany, c.raider(), 1);
      final Unit protector =
          c.protector().isEmpty() ? null : create(data, a18, britain, c.protector(), 1).get(0);
      if (c.patrol()) {
        data.performChange(
            ChangeFactory.unitPropertyChange(protector, 1, Unit.PropertyName.PATROL));
      } else if (c.protector().equals("fighter")) {
        create(data, a18, britain, "light_carrier", 1);
      } else if (c.protector().equals("destroyer")) {
        data.performChange(
            ChangeFactory.unitPropertyChange(protector, true, Unit.PropertyName.ESCORT));
      }
      final IDelegateBridge bridge = bridge(data, germany, 0);
      remote(bridge);
      diceByPlayer(bridge, germany, 2, 0);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      final List<String> line = List.of("Europe-America Line");
      if (!c.raider().equals("submarine")) {
        assertThat(moves.raidConvoys(raider, line))
            .hasValueSatisfying(e -> assertThat(e).contains("only on Maritime Air Patrol"));
        assertThat(moves.patrol(raider, true)).isEmpty();
      }
      assertThat(moves.raidConvoys(raider, line)).isEmpty();
      final int pus = britain.getResources().getQuantity(Constants.PUS);
      makeRaids(data, bridge, germany);
      assertThat(pus - britain.getResources().getQuantity(Constants.PUS))
          .as(c.toString())
          .isEqualTo(c.loss());
      assertThat(a18.getUnits().contains(raider.get(0))).as(c.toString()).isEqualTo(!c.lost());
    }
  }

  /**
   * Aircraft on patrol close narrow crossings, and enemy surface ships cannot enter their sea zone
   * in non-combat movement; submarines can.
   */
  @Test
  void airPatrolsCloseSeaZones() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory ireland = territory(data, "Northern Ireland");
    final Territory a17 = emptySea(data, "A17");
    final Territory a20 = emptySea(data, "A20");
    final List<Unit> infantry = create(data, ireland, britain, "infantry", 1);
    final List<Unit> destroyer = create(data, a20, britain, "destroyer", 1);
    final List<Unit> submarine = create(data, a20, britain, "submarine", 1);
    final List<Unit> patrol = onPatrol(data, a17, germany, "seaplane", 1);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge(data, britain, 0));
    final MoveDescription across =
        new MoveDescription(infantry, new Route(ireland, a17, territory(data, "Scotland")));
    final Route in = new Route(a20, a17);
    assertThat(moves.performMove(across)).hasValueSatisfying(e -> assertThat(e).contains("close"));
    assertThat(moves.performMove(new MoveDescription(destroyer, in))).isPresent();
    assertThat(moves.performMove(new MoveDescription(submarine, in))).isEmpty();
    data.performChange(ChangeFactory.removeUnits(a17, patrol));
    assertThat(moves.performMove(across)).isEmpty();
    assertThat(moves.performMove(new MoveDescription(destroyer, in))).isEmpty();
  }

  /** The AI hunts a lone submarine, raids a convoy line, protects its own, and lands. */
  @Test
  void aiFliesAirPatrols() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    for (final Territory t : data.getMap().getTerritories()) {
      data.performChange(
          ChangeFactory.removeUnits(t, t.getMatches(Matches.unitIsSea().or(Matches.unitIsAir()))));
    }
    declareWar(data, germany, britain);
    data.performChange(
        ChangeFactory.changeResourcesChange(
            britain, data.getResourceList().getResourceOrThrow(Constants.PUS), 40));
    final ProData proData = new ProData();
    proData.initializeSimulation(null, data, germany);

    // two fighters against the submarine; the third stays home
    final Territory england = territory(data, "Southern England");
    final Territory a21 = territory(data, "A21");
    final List<Unit> fighters = create(data, england, britain, "fighter", 3);
    final List<Unit> submarine = create(data, a21, germany, "submarine", 1);
    IDelegateBridge bridge = bridge(data, britain, 0);
    remote(bridge);
    MoveDelegate moves = combatMove(data, bridge, britain);
    ProAirPatrol.patrol(data, britain, proData.getUnitValueMap(), moves);
    assertThat(fighters.stream().filter(AirPatrol::isOnPatrol).count()).isEqualTo(2);
    moves.end();
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    ProAirPatrol.land(data, britain, moves);
    assertThat(england.getUnits()).containsAll(fighters);
    assertThat(fighters).noneMatch(AirPatrol::isOnPatrol);
    moves.end();

    // a seaplane stays over the lines the submarine threatens
    data.performChange(ChangeFactory.removeUnits(england, fighters));
    data.performChange(ChangeFactory.removeUnits(a21, submarine));
    final Territory a27 = territory(data, "A27");
    create(data, a27, germany, "submarine", 1);
    final Unit seaplane = create(data, territory(data, "Gibraltar"), britain, "seaplane", 1).get(0);
    moves = combatMove(data, bridge, britain);
    ProAirPatrol.patrol(data, britain, proData.getUnitValueMap(), moves);
    assertThat(AirPatrol.isOnPatrol(seaplane)).isTrue();
    moves.end();
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    ProAirPatrol.land(data, britain, moves);
    assertThat(territory(data, "A44").getUnits()).contains(seaplane);
    assertThat(AirPatrol.isOnPatrol(seaplane)).isTrue();
    moves.end();

    // a German medium bomber raids the line it can reach, where no aircraft protects it
    final Territory newfoundland = territory(data, "Newfoundland");
    data.performChange(ChangeFactory.changeOwner(newfoundland, germany));
    final Unit bomber = create(data, newfoundland, germany, "medium_bomber", 1).get(0);
    bridge = bridge(data, germany, 0);
    remote(bridge);
    moves = combatMove(data, bridge, germany);
    ProAirPatrol.patrol(data, germany, proData.getUnitValueMap(), moves);
    assertThat(territory(data, "A18").getUnits()).contains(bomber);
    assertThat(ConvoyRaids.isRaiding(bomber)).isTrue();
  }

  /**
   * Rule 11.4: submarines engage a passing fleet for one round and submerge; what is left moves on.
   * Every passing unit can hit them.
   */
  @Test
  void submarinesEngagePassingFleet() {
    record Case(String ship, boolean engage, int fleetDie, int submarineDie, String left) {}

    for (final Case c :
        List.of(
            new Case("battleship", false, 0, 1, "battleship"),
            new Case("battleship", true, 11, 11, "battleship"),
            new Case("battleship", true, 0, 11, "battleship"),
            new Case("battleship", true, 11, 1, "battleship_damaged"),
            new Case("naval_transport", true, 11, 1, ""))) {
      for (final String step : List.of("Combat Move", "Non Combat Move")) {
        final GameData data = GameParser.parse(xml, false).orElseThrow();
        Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
        final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
        final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
        declareWar(data, germany, britain);
        final Territory a20 = emptySea(data, "A20");
        final Territory a21 = emptySea(data, "A21");
        final Territory a29 = emptySea(data, "A29");
        final List<Unit> submarine = create(data, a21, germany, "submarine", 1);
        final List<Unit> fleet = create(data, a20, britain, c.ship(), 1);
        if (c.ship().equals("naval_transport")) {
          final Unit infantry = create(data, a20, britain, "infantry", 1).get(0);
          data.performChange(
              ChangeFactory.unitPropertyChange(
                  infantry, fleet.get(0), Unit.PropertyName.TRANSPORTED_BY));
          fleet.add(infantry);
        }
        final IDelegateBridge bridge = bridge(data, britain, 0);
        when(remote(bridge).acceptAction(any(), anyString(), anyBoolean())).thenReturn(c.engage());
        diceByPlayer(bridge, britain, c.fleetDie(), c.submarineDie());
        data.getSequence().setRoundAndStep(1, step, britain);
        final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
        moves.setDelegateBridgeAndPlayer(bridge);
        moves.start();
        assertThat(moves.performMove(new MoveDescription(fleet, new Route(a20, a21, a29))))
            .isEmpty();

        final String name = c + " " + step;
        final boolean sunk = c.engage() && c.fleetDie() == 0;
        assertThat(a21.getUnits()).as(name).hasSize(sunk ? 0 : 1);
        assertThat(submarine.get(0).getSubmerged()).as(name).isEqualTo(c.engage() && !sunk);
        assertThat(a20.getUnits()).as(name).isEmpty();
        if (c.left().isEmpty()) {
          assertThat(a29.getUnits()).as(name).isEmpty();
          assertThat(moves.getMovesMade()).as(name).isEmpty();
        } else {
          assertThat(a29.getUnits()).as(name).hasSize(1).allMatch(u -> isType(u, c.left()));
          final Unit ship = a29.getUnits().iterator().next();
          assertThat(ship.getAlreadyMoved().intValue()).as(name).isEqualTo(2);
          assertThat(moves.getMovesMade().get(0).getCanUndo()).as(name).isEqualTo(!c.engage());
        }
        // nothing is left to fight in the combat phase
        if (step.equals("Combat Move")) {
          assertThat(
                  data.getBattleDelegate()
                      .getBattleTracker()
                      .getPendingBattle(a21, BattleType.NORMAL))
              .as(name)
              .isNull();
        }
      }
    }
  }

  /** A ship that leaves port into a sea zone with a submarine that engages it. */
  @Test
  void submarinesEngageShipsLeavingPort() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory england = territory(data, "Southern England");
    final Territory a21 = emptySea(data, "A21");
    final List<Unit> ship = inPort(data, england, a21, britain, "battleship", 1);
    create(data, a21, germany, "submarine", 1);
    final IDelegateBridge bridge = bridge(data, britain, 0);
    when(remote(bridge).acceptAction(any(), anyString(), anyBoolean())).thenReturn(true);
    diceByPlayer(bridge, britain, 11, 1);
    final MoveDelegate moves = combatMove(data, bridge, britain);
    assertThat(moves.performMove(new MoveDescription(ship, new Route(england, a21)))).isEmpty();
    assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain)))
        .hasSize(1)
        .allMatch(u -> isType(u, "battleship_damaged") && u.getInPort() == null);
    assertThat(england.getUnits()).noneMatch(u -> isType(u, "battleship_damaged"));
  }

  /**
   * Rule 11.4: submarines ignore enemy ships: they pass them, and (the user's choice) stop with
   * them in non-combat movement. They need not attack where they stop.
   */
  @Test
  void submarinesIgnoreEnemyShips() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory a20 = emptySea(data, "A20");
    final Territory a21 = emptySea(data, "A21");
    final Territory a29 = emptySea(data, "A29");
    create(data, a21, britain, "destroyer", 2);
    create(data, a29, britain, "destroyer", 2);
    final List<Unit> passing = create(data, a20, germany, "submarine", 1);
    final List<Unit> stopping = create(data, a20, germany, "submarine", 1);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    assertThat(moves.performMove(new MoveDescription(passing, new Route(a20, a21, a29)))).isEmpty();
    assertThat(moves.performMove(new MoveDescription(stopping, new Route(a20, a21)))).isEmpty();
    moves.end();
    fightAt(data, bridge, germany, a21);
    assertThat(a21.getUnits()).hasSize(3).containsAll(stopping);
    assertThat(a29.getUnits()).hasSize(3).containsAll(passing);
    data.getBattleDelegate().end();

    data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    final List<Unit> later = create(data, a20, germany, "submarine", 1);
    assertThat(moves.performMove(new MoveDescription(later, new Route(a20, a21, a29)))).isEmpty();
    assertThat(a29.getUnits()).hasSize(4).containsAll(later);
  }

  /**
   * Rules 9.3.1 and 9.4: aircraft on patrol or on a carrier engage moving submarines for one round,
   * each with a Destroyer, which cannot hit Advanced Submarines. Even Fighters do not stop them.
   */
  @Test
  void aircraftEngageMovingSubmarines() {
    record Case(boolean carrier, int fighters, int destroyers, String submarine, int left) {}

    for (final Case c :
        List.of(
            new Case(false, 1, 0, "submarine", 2),
            new Case(true, 1, 0, "submarine", 2),
            new Case(false, 1, 2, "submarine", 1),
            new Case(false, 1, 2, "advanced_submarine", 2),
            new Case(false, 0, 2, "submarine", 3))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      final Territory a29 = emptySea(data, "A29");
      if (c.carrier()) {
        create(data, a21, britain, "light_carrier", 1);
        create(data, a21, britain, "fighter", c.fighters());
      } else {
        onPatrol(data, a21, britain, "fighter", c.fighters());
      }
      create(data, a21, britain, "destroyer", c.destroyers());
      final int defenders = a21.getUnits().size();
      final List<Unit> submarines = create(data, a20, germany, c.submarine(), 3);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      when(remote(bridge).acceptAction(any(), anyString(), anyBoolean())).thenReturn(true);
      // without Destroyers the submarines roll hits too, with nothing they can hit
      diceByPlayer(bridge, germany, c.destroyers() == 0 ? 1 : 11, 0);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      assertThat(moves.performMove(new MoveDescription(submarines, new Route(a20, a21, a29))))
          .isEmpty();
      assertThat(a29.getUnits()).as(c.toString()).hasSize(c.left()).noneMatch(Unit::getSubmerged);
      assertThat(a21.getUnits()).as(c.toString()).hasSize(defenders);
    }
  }

  /**
   * Rule 9.3.1: aircraft on patrol engage ships, and (the user's choice) flights, for one round. A
   * Fighter that engages ships stops them, for a battle in the combat phase; flights it always
   * stops (enemyFightersStopAircraft). Aircraft with an attack value among the ships force the
   * patrol to engage.
   */
  @Test
  void airPatrolsEngageMovers() {
    record Case(String patrol, List<String> movers, boolean engage, int left, boolean stopped) {}

    for (final Case c :
        List.of(
            new Case("medium_bomber", List.of("destroyer", "destroyer"), false, 2, false),
            new Case("medium_bomber", List.of("destroyer", "destroyer"), true, 1, false),
            new Case("fighter", List.of("destroyer", "destroyer"), false, 2, false),
            new Case("fighter", List.of("destroyer", "destroyer"), true, 2, true),
            new Case("medium_bomber", List.of("light_carrier", "fighter"), false, 1, false),
            new Case("fighter", List.of("light_carrier", "fighter"), false, 2, true),
            new Case("medium_bomber", List.of("medium_bomber", "medium_bomber"), false, 2, false),
            new Case("medium_bomber", List.of("medium_bomber", "medium_bomber"), true, 1, false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      final Territory a29 = emptySea(data, "A29");
      onPatrol(data, a21, britain, c.patrol(), 1);
      final List<Unit> movers = new ArrayList<>();
      c.movers().forEach(type -> movers.addAll(create(data, a20, germany, type, 1)));
      final boolean flight = c.movers().contains("medium_bomber");
      if (flight) {
        // something to attack, and somewhere to land
        data.performChange(ChangeFactory.changeOwner(territory(data, "Normandy"), germany));
        create(data, a29, britain, "destroyer", 1);
      }
      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      // the patrol's owner, then the mover's: to go on
      when(remote.acceptAction(any(), anyString(), anyBoolean()))
          .thenAnswer(
              i -> i.getArgument(1, String.class).startsWith("Enemies engaged") || c.engage());
      diceByPlayer(bridge, germany, 11, 0);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      assertThat(moves.performMove(new MoveDescription(movers, new Route(a20, a21, a29))))
          .as(c.toString())
          .isEmpty();
      final Territory end = c.stopped() ? a21 : a29;
      assertThat(end.getMatches(Matches.unitIsOwnedBy(germany))).as(c.toString()).hasSize(c.left());
      if (c.stopped()) {
        assertThat(moves.performMove(new MoveDescription(movers, new Route(a21, a29))))
            .hasValueSatisfying(e -> assertThat(e).contains("stop the ships"));
        diceByPlayer(bridge, germany, 0, 11);
        moves.end();
        fightAt(data, bridge, germany, a21);
        assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain))).as(c.toString()).isEmpty();
      }
    }
  }

  /** An AI's submarines engage transports, but not a strong fleet, and its patrols submarines. */
  @Test
  void aiEngagesMovers() {
    record Case(String defender, String mover, int movers, boolean engages) {}

    for (final Case c :
        List.of(
            new Case("submarine", "naval_transport", 1, true),
            new Case("submarine", "destroyer", 6, false),
            new Case("seaplane", "submarine", 1, true),
            new Case("seaplane", "destroyer", 1, false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      germany.setWhoAmI("AI:Hard (AI)");
      britain.setWhoAmI("AI:Hard (AI)");
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      final Territory a29 = emptySea(data, "A29");
      if (c.defender().equals("submarine")) {
        create(data, a21, germany, "submarine", 1);
      } else {
        onPatrol(data, a21, germany, c.defender(), 1);
      }
      final List<Unit> movers = create(data, a20, britain, c.mover(), c.movers());
      final IDelegateBridge bridge = bridge(data, britain, 0);
      remote(bridge);
      diceByPlayer(bridge, britain, 11, 1);
      final MoveDelegate moves = combatMove(data, bridge, britain);
      assertThat(moves.performMove(new MoveDescription(movers, new Route(a20, a21, a29))))
          .isEmpty();
      assertThat(a29.getUnits()).as(c.toString()).hasSize(c.movers() - (c.engages() ? 1 : 0));
    }
  }

  /**
   * Rule 9.4.2: enemy warships stop ships, and keep troops from landing, unless a screening force
   * eliminates them, even if it is lost itself. Otherwise the continuing force goes back.
   */
  @Test
  void screeningForcesClearTheWay() {
    record Case(int screening, int die, int others, boolean won) {}

    for (final Case c :
        List.of(
            new Case(2, 0, 11, true),
            new Case(1, 0, 0, true),
            new Case(2, 11, 0, false),
            new Case(0, 0, 11, false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory england = territory(data, "Southern England");
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      final Territory a29 = emptySea(data, "A29");
      create(data, a21, britain, "destroyer", 1);
      final List<Unit> screening = create(data, a20, germany, "destroyer", c.screening());
      final List<Unit> continuing = create(data, a20, germany, "battleship", 1);
      final List<Unit> troops = loaded(data, a20, germany, continuing);
      final List<Unit> fleet = new ArrayList<>(screening);
      fleet.addAll(continuing);
      fleet.addAll(troops);

      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      diceByPlayer(bridge, germany, c.die(), c.others());
      final MoveDelegate moves = combatMove(data, bridge, germany);
      suppliedShips(data, fleet);
      assertThat(moves.continuingForce(continuing, true)).as("no enemies in A20").isPresent();
      assertThat(moves.performMove(new MoveDescription(fleet, new Route(a20, a21)))).isEmpty();
      assertThat(moves.performMove(new MoveDescription(fleet, new Route(a21, a29))))
          .hasValueSatisfying(e -> assertThat(e).contains("stop the ships"));
      assertThat(moves.performMove(new MoveDescription(troops, new Route(a21, england))))
          .hasValueSatisfying(e -> assertThat(e).contains("Troops cannot land"));
      assertThat(moves.continuingForce(continuing, true)).isEmpty();
      moves.undoMove(0);
      assertThat(continuing).as("its move was undone").noneMatch(Screening::isDesignated);
      assertThat(moves.performMove(new MoveDescription(fleet, new Route(a20, a21)))).isEmpty();
      assertThat(moves.continuingForce(continuing, true)).isEmpty();
      moves.end();
      assertThat(continuing).allMatch(u -> u.getMovementLeft().signum() > 0);

      continuingMove(data, bridge, germany);
      assertThat(moves.delegateCurrentlyRequiresUserInput()).isEqualTo(c.won());
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain)))
          .as(c.toString())
          .hasSize(c.won() ? 0 : 1);
      final Territory now = c.won() ? a21 : a20;
      assertThat(now.getUnits()).as(c.toString()).containsAll(continuing).containsAll(troops);
      if (!c.won()) {
        assertThat(continuing).noneMatch(u -> u.getMovementLeft().signum() > 0);
        assertThat(moves.performMove(new MoveDescription(continuing, new Route(a20, a21))))
            .isPresent();
        moves.end();
        assertThat(moves.repeatsStep()).isFalse();
        continue;
      }
      final List<Unit> left = a21.getMatches(screening::contains);
      assertThat(left).hasSize(c.others() == 0 ? 0 : 2);
      if (!left.isEmpty()) {
        assertThat(moves.performMove(new MoveDescription(left, new Route(a21, a29))))
            .hasValueSatisfying(e -> assertThat(e).contains("Only a continuing force"));
        // the fleet moves on
        final List<Unit> all = new ArrayList<>(continuing);
        all.addAll(troops);
        assertThat(moves.performMove(new MoveDescription(all, new Route(a21, a29)))).isEmpty();
        assertThat(moves.undoMove(0)).isNull();
      }
      // or lands troops, with the support of the battleship
      assertThat(moves.performMove(new MoveDescription(troops, new Route(a21, england)))).isEmpty();
      moves.end();
      assertThat(moves.repeatsStep()).isFalse();
      fightAt(data, bridge, germany, england);
      verify(remote).selectShoreBombard(a21);
    }
  }

  /** Transports can pick up land units after a won screening battle, but nothing else loads. */
  @Test
  void continuingForcesPickUpTroops() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory normandy = territory(data, "Normandy");
    data.performChange(ChangeFactory.removeUnits(normandy, List.copyOf(normandy.getUnits())));
    data.performChange(ChangeFactory.changeOwner(normandy, germany));
    final List<Unit> infantry = create(data, normandy, germany, "infantry", 1);
    final Territory a20 = emptySea(data, "A20");
    final Territory a21 = emptySea(data, "A21");
    create(data, a21, britain, "destroyer", 1);
    final List<Unit> transport = create(data, a20, germany, "naval_transport", 1);
    final List<Unit> fleet = create(data, a20, germany, "destroyer", 2);
    fleet.addAll(transport);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    diceByPlayer(bridge, germany, 0, 11);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    assertThat(moves.performMove(new MoveDescription(fleet, new Route(a20, a21)))).isEmpty();
    final MoveDescription load =
        new MoveDescription(
            infantry, new Route(normandy, a21), Map.of(infantry.get(0), transport.get(0)));
    assertThat(moves.performMove(load)).isPresent();
    assertThat(moves.continuingForce(transport, true)).isEmpty();
    moves.end();
    continuingMove(data, bridge, germany);
    assertThat(moves.performMove(load)).isEmpty();
    assertThat(infantry.get(0).getTransportedBy()).isEqualTo(transport.get(0));
    assertThat(
            moves.performMove(
                new MoveDescription(infantry, new Route(a21, territory(data, "Southern England")))))
        .isEmpty();
  }

  /** The continuing force can be divided again, and the step repeats for the next battles. */
  @Test
  void continuingForcesAreDividedAgain() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory a20 = emptySea(data, "A20");
    final Territory a21 = emptySea(data, "A21");
    final Territory a29 = emptySea(data, "A29");
    create(data, a21, britain, "destroyer", 1);
    create(data, a29, britain, "destroyer", 1);
    final List<Unit> first = create(data, a20, germany, "destroyer", 1);
    final List<Unit> second = create(data, a20, germany, "destroyer", 1);
    final List<Unit> transport = create(data, a20, germany, "naval_transport", 1);
    final List<Unit> continuing = new ArrayList<>(second);
    continuing.addAll(transport);
    final List<Unit> fleet = new ArrayList<>(first);
    fleet.addAll(continuing);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    diceByPlayer(bridge, germany, 0, 11);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    suppliedShips(data, fleet);
    assertThat(moves.performMove(new MoveDescription(fleet, new Route(a20, a21)))).isEmpty();
    assertThat(moves.continuingForce(continuing, true)).isEmpty();
    moves.end();
    continuingMove(data, bridge, germany);
    assertThat(moves.performMove(new MoveDescription(continuing, new Route(a21, a29)))).isEmpty();
    assertThat(moves.continuingForce(first, true)).as("it fought").isPresent();
    assertThat(moves.continuingForce(transport, true)).isEmpty();
    moves.end();
    assertThat(moves.repeatsStep()).isTrue();
    continuingMove(data, bridge, germany);
    assertThat(a29.getMatches(Matches.unitIsOwnedBy(britain))).isEmpty();
    assertThat(transport).allMatch(Screening::mayMoveOn);
    assertThat(second).noneMatch(Screening::mayMoveOn);
    moves.end();
    assertThat(moves.repeatsStep()).isFalse();
  }

  /** Rules 10.7 and 10.8.1: submarines may engage the continuing force after the battle. */
  @Test
  void submarinesEngageTheContinuingForce() {
    for (final boolean engage : List.of(false, true)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      create(data, a21, britain, "destroyer", 1);
      final Unit submarine = create(data, a21, britain, "submarine", 1).get(0);
      final List<Unit> transport = create(data, a20, germany, "naval_transport", 1);
      final List<Unit> fleet = create(data, a20, germany, "destroyer", 1);
      fleet.addAll(transport);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      when(remote.acceptAction(any(), anyString(), anyBoolean()))
          .thenAnswer(i -> engage && i.getArgument(1, String.class).contains(" goes on after "));
      diceByPlayer(bridge, germany, 0, 0);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      assertThat(moves.performMove(new MoveDescription(fleet, new Route(a20, a21)))).isEmpty();
      assertThat(moves.continuingForce(transport, true)).isEmpty();
      moves.end();
      continuingMove(data, bridge, germany);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(germany))).hasSize(engage ? 0 : 1);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain))).containsExactly(submarine);
      assertThat(submarine.getSubmerged()).isEqualTo(engage);
    }
  }

  /**
   * Rules 9.3, 9.4.2 and 11.3: enemy Fighters, over land or on patrol, stop aircraft in both
   * movement phases. A continuing force goes on when they have been shot down.
   */
  @Test
  void enemyFightersStopAircraft() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory normandy = territory(data, "Normandy");
    data.performChange(ChangeFactory.changeOwner(normandy, germany));
    final Territory england = territory(data, "Southern England");
    final Territory north = territory(data, "Northern England");
    data.performChange(ChangeFactory.removeUnits(north, List.copyOf(north.getUnits())));
    create(data, north, britain, "infantry", 1);
    // somewhere near to land
    final Territory london = territory(data, "London");
    data.performChange(ChangeFactory.removeUnits(london, List.copyOf(london.getUnits())));
    data.performChange(ChangeFactory.changeOwner(london, germany));
    final Territory a21 = emptySea(data, "A21");
    final Territory a29 = emptySea(data, "A29");
    create(data, england, britain, "fighter", 1);
    final List<Unit> screening = create(data, normandy, germany, "fighter", 3);
    final List<Unit> bomber = create(data, normandy, germany, "medium_bomber", 1);
    final List<Unit> flight = new ArrayList<>(screening);
    flight.addAll(bomber);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    diceByPlayer(bridge, germany, 0, 11);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    assertThat(
            moves.performMove(
                new MoveDescription(bomber, new Route(normandy, a21, england, north))))
        .hasValueSatisfying(e -> assertThat(e).contains("Aircraft cannot fly over enemy Fighters"));
    assertThat(moves.performMove(new MoveDescription(flight, new Route(normandy, a21, england))))
        .isEmpty();
    assertThat(moves.performMove(new MoveDescription(bomber, new Route(england, north))))
        .hasValueSatisfying(e -> assertThat(e).contains("stop the aircraft"));
    assertThat(moves.continuingForce(bomber, true)).isEmpty();
    moves.end();
    continuingMove(data, bridge, germany);
    assertThat(england.getUnits()).containsAll(flight);
    assertThat(moves.performMove(new MoveDescription(screening, new Route(england, north))))
        .isPresent();
    assertThat(moves.performMove(new MoveDescription(bomber, new Route(england, north)))).isEmpty();
    moves.end();
    fightAt(data, bridge, germany, north);
    assertThat(north.getUnits()).containsExactlyElementsOf(bomber);
    data.getBattleDelegate().end();

    // a Fighter on patrol shuts the way over A21, but not the one over A29
    final List<Unit> patrol = onPatrol(data, a21, britain, "fighter", 1);
    final List<Unit> home = create(data, normandy, germany, "fighter", 1);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    final Territory a28 = territory(data, "A28");
    assertThat(moves.performMove(new MoveDescription(home, new Route(normandy, a21, a28))))
        .hasValueSatisfying(e -> assertThat(e).contains("Aircraft cannot fly over enemy Fighters"));
    assertThat(Screening.aircraftMayPass(germany).test(a21)).isFalse();
    assertThat(Screening.aircraftMayPass(germany).test(a29)).isTrue();
    assertThat(MoveValidator.getBestRoute(normandy, a28, data, germany, home, false))
        .contains(new Route(normandy, a29, a28));
    data.performChange(ChangeFactory.removeUnits(a21, patrol));
    assertThat(Screening.aircraftMayPass(germany).test(a21)).isTrue();
  }

  /** The AI holds its transports back behind a sea battle, and lands when it is won. */
  @Test
  void aiLandsBehindAScreeningForce() {
    for (final boolean won : List.of(true, false)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory england = territory(data, "Southern England");
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      create(data, a21, britain, "destroyer", 1);
      final List<Unit> fleet = create(data, a20, germany, "destroyer", 2);
      final List<Unit> troops = loaded(data, a20, germany, fleet);
      fleet.addAll(troops);
      final ProData proData = new ProData();
      proData.initializeSimulation(null, data, germany);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      remote(bridge);
      diceByPlayer(bridge, germany, won ? 0 : 11, won ? 11 : 0);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      ProMoveUtils.doMove(
          proData,
          new ArrayList<>(
              List.of(
                  new MoveDescription(fleet, new Route(a20, a21)),
                  new MoveDescription(troops, new Route(a21, england)))),
          moves);
      assertThat(proData.getHeldLandings()).hasSize(1);
      final List<MoveDescription> held =
          ProScreening.hold(data, germany, proData.getHeldLandings(), moves);
      assertThat(held).hasSize(1);
      moves.end();
      continuingMove(data, bridge, germany);
      ProScreening.land(held, moves);
      assertThat((won ? england : a20).getUnits()).containsAll(troops);
    }
  }

  /** The Hard Beta AI plans a landing behind a sea battle itself, and makes it. */
  @Test
  void betaAiPlansAScreenedLanding() {
    final ServerGame game = GameTestUtils.setUpGameWithAis(xml, hardBeta());
    try {
      final GameData data = game.getData();
      Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
      GameTestUtils.runStepsUntil(game, "gameInitDelegate");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      // no other wars: the AI might plan for one of those instead
      data.getProperties().set("Use Politics", false);
      // nor Poland Aligning with Great Britain (rule 4.7), which would give Germany easier targets
      final PlayerAttachment poland =
          PlayerAttachment.get(data.getPlayerList().getPlayerId("Poland"));
      data.performChange(
          ChangeFactory.attachmentPropertyChange(poland, new ArrayList<String>(), "alignsWith"));
      declareWar(data, germany, britain);
      for (final Territory t : data.getMap().getTerritories()) {
        data.performChange(
            ChangeFactory.removeUnits(
                t,
                t.getMatches(
                    Matches.unitIsOwnedBy(britain).and(Matches.unitIsInfrastructure().negate()))));
      }
      final Territory london = territory(data, "London");
      create(data, london, britain, "infantry", 1);
      for (final String zone : List.of("A22", "A23")) {
        create(data, emptySea(data, zone), britain, "destroyer", 1);
      }
      create(data, emptySea(data, "A11"), germany, "battleship", 6);
      GameTestUtils.runStepsUntil(game, "germanyCombatMove");
      final Predicate<Unit> germanTroops = Matches.unitIsOwnedBy(germany).and(Matches.unitIsLand());
      assertThat(london.anyUnitsMatch(germanTroops)).isFalse();
      GameTestUtils.runStepsUntil(game, "germanyContinuingMove");
      assertThat(london.anyUnitsMatch(germanTroops)).isTrue();
    } finally {
      game.stopGame();
    }
  }

  /**
   * Rules 10.2 and 10.7: naval transports are the last casualties, except that submarines cannot
   * hit aircraft; in round 1 the hits of fighters go to enemy aircraft first.
   */
  @Test
  void casualtiesAreTakenInOrder() {
    record Case(List<String> attackers, int die, List<String> defenders, List<String> left) {}

    final String destroyer = "destroyer";
    final String transport = "naval_transport";
    for (final Case c :
        List.of(
            new Case(
                List.of(destroyer),
                0,
                List.of(destroyer, transport, transport),
                List.of(transport, transport)),
            new Case(
                List.of(destroyer, destroyer, destroyer),
                0,
                List.of(destroyer, transport, transport, "attack_naval_transport"),
                List.of("1 of the transports")),
            new Case(List.of("submarine"), 1, List.of("fighter", transport), List.of("fighter")),
            new Case(
                List.of("light_carrier", "fighter"),
                3,
                List.of("light_carrier", "fighter", destroyer),
                List.of("light_carrier", destroyer)),
            new Case(
                List.of("light_carrier", "tactical_bomber"),
                3,
                List.of("light_carrier", "fighter", destroyer),
                List.of("2 with the fighter")))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      data.getProperties().set(Constants.SEA_BATTLE_ROUNDS, 1);
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a21 = emptySea(data, "A21");
      c.attackers().forEach(type -> create(data, a21, britain, type, 1));
      c.defenders().forEach(type -> create(data, a21, germany, type, 1));
      final IDelegateBridge bridge = bridge(data, britain, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(a21)).thenReturn(true);
      diceByPlayer(bridge, britain, c.die(), 11);
      fightAt(data, bridge, britain, a21);
      final List<String> left =
          a21.getMatches(Matches.unitIsOwnedBy(germany)).stream()
              .map(u -> u.getType().getName())
              .toList();
      if (c.left().get(0).startsWith("1 ")) {
        assertThat(left).as(c.toString()).hasSize(1).allMatch(type -> type.endsWith(transport));
      } else if (c.left().get(0).startsWith("2 ")) {
        assertThat(left).as(c.toString()).hasSize(2).contains("fighter");
      } else {
        assertThat(left).as(c.toString()).containsExactlyInAnyOrderElementsOf(c.left());
      }
    }
  }

  /** One Target Selection hit and one ordinary hit of two submarines sink a lone Battleship. */
  @Test
  void ordinaryHitsFollowTargetSelection() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
    data.getProperties().set(Constants.SEA_BATTLE_ROUNDS, 1);
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, britain);
    final Territory a21 = emptySea(data, "A21");
    create(data, a21, germany, "submarine", 2);
    create(data, a21, britain, "battleship", 1);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    when(remote.selectAttackUnits(a21)).thenReturn(true);
    when(bridge.getRandom(anyInt(), anyInt(), any(), any(), anyString()))
        .thenAnswer(
            i ->
                germany.equals(i.getArgument(2))
                    ? new int[] {0, 1}
                    : java.util.stream.IntStream.generate(() -> 11)
                        .limit(i.getArgument(1, Integer.class))
                        .toArray());
    fightAt(data, bridge, germany, a21);
    assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain))).isEmpty();
  }

  /** Rule 10.2: submarines strike first in round 1 only. */
  @Test
  void submarinesStrikeFirstInRoundOne() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    for (final String type : List.of("submarine", "coastal_submarine", "advanced_submarine")) {
      final Unit unit =
          data.getUnitTypeList().getUnitTypeOrThrow(type).createTemp(1, germany).get(0);
      assertThat(Matches.unitIsFirstStrike(1)).as(type).accepts(unit);
      assertThat(Matches.unitIsFirstStrike(2)).as(type).rejects(unit);
    }
  }

  /** Rule 8.2: with Anti-Submarine Warfare, naval transports defend at 1 against submarines. */
  @Test
  void transportsDefendAgainstSubmarines() {
    record Case(boolean technology, String attacker, int die, boolean sunk) {}

    for (final Case c :
        List.of(
            new Case(true, "submarine", 0, true),
            new Case(true, "submarine", 1, false),
            new Case(false, "submarine", 0, false),
            new Case(true, "destroyer", 0, false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      data.getProperties().set(Constants.SEA_BATTLE_ROUNDS, 1);
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      if (c.technology()) {
        addTechnology(data, britain, "Anti-Submarine Warfare");
      }
      final Territory a21 = emptySea(data, "A21");
      create(data, a21, britain, "naval_transport", 1);
      create(data, a21, germany, c.attacker(), 1);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(a21)).thenReturn(true);
      diceByPlayer(bridge, germany, 11, c.die());
      fightAt(data, bridge, germany, a21);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(germany)))
          .as(c.toString())
          .hasSize(c.sunk() ? 0 : 1);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain))).as(c.toString()).hasSize(1);
    }
  }

  /**
   * Rule 9.4: enemy naval transports do not stop ships, which may leave them alone, but troops do
   * not land past them.
   */
  @Test
  void transportsDoNotStopShips() {
    for (final boolean attack : List.of(false, true)) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(Screening.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory a20 = emptySea(data, "A20");
      final Territory a21 = emptySea(data, "A21");
      final Territory a29 = emptySea(data, "A29");
      create(data, a21, britain, "naval_transport", 1);
      create(data, a21, britain, "attack_naval_transport", 1);
      final List<Unit> fleet = create(data, a20, germany, "destroyer", 1);
      final List<Unit> troops = loaded(data, a20, germany, fleet);
      final List<Unit> all = new ArrayList<>(fleet);
      all.addAll(troops);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackTransports(a21)).thenReturn(attack);
      diceByPlayer(bridge, germany, 0, 11);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      suppliedShips(data, fleet);
      assertThat(moves.performMove(new MoveDescription(all, new Route(a20, a21, a29)))).isEmpty();
      assertThat(moves.undoMove(0)).isNull();
      assertThat(moves.performMove(new MoveDescription(all, new Route(a20, a21)))).isEmpty();
      final Territory england = territory(data, "Southern England");
      assertThat(moves.performMove(new MoveDescription(troops, new Route(a21, england))))
          .hasValueSatisfying(e -> assertThat(e).contains("Troops cannot land"));
      moves.end();
      fightAt(data, bridge, germany, a21);
      verify(remote).selectAttackTransports(a21);
      assertThat(a21.getMatches(Matches.unitIsOwnedBy(britain))).hasSize(attack ? 0 : 2);
      assertThat(a21.getUnits()).containsAll(all);
    }
  }

  /**
   * Rules 10.5 and 10.7: the defender may keep aircraft on the ground or on carriers out of the
   * battle; they are eliminated if it is lost.
   */
  @Test
  void defendingAircraftMayStayOut() {
    record Case(boolean sea, boolean stayOut, boolean attackersHit, boolean survives) {}

    for (final Case c :
        List.of(
            new Case(true, true, false, true),
            new Case(true, true, true, false),
            new Case(true, false, true, false),
            new Case(false, true, false, true),
            new Case(false, true, true, false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final Territory site = emptySea(data, c.sea() ? "A21" : "Northern Ireland");
      final Unit fighter = create(data, site, britain, "fighter", 1).get(0);
      create(data, site, britain, c.sea() ? "destroyer" : "infantry", 1);
      create(data, site, britain, "light_carrier", c.sea() ? 1 : 0);
      final List<Unit> attackers =
          create(data, site, germany, c.sea() ? "destroyer" : "infantry", 3);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(site)).thenReturn(true);
      when(remote.acceptAction(any(), anyString(), anyBoolean())).thenReturn(c.stayOut());
      diceByPlayer(bridge, germany, c.attackersHit() ? 0 : 11, c.attackersHit() ? 11 : 0);
      fightAt(data, bridge, germany, site);
      verify(remote).acceptAction(any(), anyString(), anyBoolean());
      assertThat(site.getUnits().contains(fighter)).as(c.toString()).isEqualTo(c.survives());
      assertThat(site.getMatches(attackers::contains))
          .as(c.toString())
          .hasSize(c.attackersHit() ? 3 : 0);
      if (!c.sea()) {
        assertThat(site.getOwner()).isEqualTo(c.attackersHit() ? germany : britain);
      }
    }
  }

  /** Rule 10.7: aircraft whose carrier is sunk move 1 zone to land, if they can. */
  @Test
  void aircraftOfSunkCarriersLandNearby() {
    record Case(int carriers, int landing) {}

    // with a carrier beside the battle, nothing, and land
    for (final Case c : List.of(new Case(1, 1), new Case(0, 0), new Case(-1, 2))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      declareWar(data, germany, britain);
      final boolean besideLand = c.carriers() < 0;
      final Territory sea =
          besideLand
              ? emptySea(data, "A21")
              : data.getMap().getTerritories().stream()
                  .filter(Territory::isWater)
                  .filter(t -> data.getMap().getNeighbors(t).stream().allMatch(Territory::isWater))
                  .filter(t -> t.getUnits().isEmpty())
                  .findFirst()
                  .orElseThrow();
      final List<Unit> fighters = create(data, sea, britain, "fighter", 2);
      create(data, sea, britain, "destroyer", 1);
      if (c.carriers() > 0) {
        final Territory beside = data.getMap().getNeighbors(sea).iterator().next();
        data.performChange(ChangeFactory.removeUnits(beside, List.copyOf(beside.getUnits())));
        create(data, beside, britain, "light_carrier", c.carriers());
      }
      create(data, sea, germany, "destroyer", 1);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      when(remote.selectAttackUnits(sea)).thenReturn(true);
      diceByPlayer(bridge, germany, 11, 0);
      fightAt(data, bridge, germany, sea);
      assertThat(sea.getUnits()).containsAll(fighters);
      data.getBattleDelegate().end();
      assertThat(sea.getUnits()).doesNotContainAnyElementsOf(fighters);
      assertThat(
              data.getMap().getNeighbors(sea).stream()
                  .mapToInt(t -> t.getMatches(fighters::contains).size())
                  .sum())
          .as(c.toString())
          .isEqualTo(c.landing());
    }
  }

  /**
   * Rule 8.2: a Heavy Fleet Carrier carries 3 Fighters or Tactical Bombers, or 1 Medium Bomber and
   * 1 of those. No other carrier takes a Medium Bomber.
   */
  @Test
  void mediumBombersLandOnHeavyFleetCarriers() {
    record Case(List<String> carriers, List<String> aircraft, boolean land) {}

    final String heavy = "heavy_fleet_carrier";
    final String bomber = "medium_bomber";
    final String fighter = "fighter";
    for (final Case c :
        List.of(
            new Case(List.of(heavy), List.of(fighter, fighter, "tactical_bomber"), true),
            new Case(List.of(heavy), List.of(bomber, fighter), true),
            new Case(List.of(heavy), List.of(bomber, fighter, fighter), false),
            new Case(List.of(heavy), List.of(bomber, bomber), false),
            new Case(List.of(heavy, heavy), List.of(fighter, bomber, bomber, fighter), true),
            new Case(List.of(heavy, "fleet_carrier"), List.of(bomber, bomber), false),
            new Case(List.of("fleet_carrier", "fleet_carrier"), List.of(bomber), false))) {
      final GameData data = GameParser.parse(xml, false).orElseThrow();
      Assumptions.assumeTrue(AirPatrol.inUse(data), "the full map only");
      final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
      final Territory sea = emptySea(data, "A21");
      c.carriers().forEach(type -> create(data, sea, usa, type, 1));
      final List<Unit> aircraft = new ArrayList<>();
      c.aircraft().forEach(type -> aircraft.addAll(create(data, sea, usa, type, 1)));
      assertThat(AirMovementValidator.canLand(aircraft, sea, usa, data))
          .as(c.toString())
          .isEqualTo(c.land());
      assertThat(
              AirMovementValidator.whatAirCanLandOnTheseCarriers(
                      sea.getMatches(Matches.unitIsCarrier()), aircraft, sea)
                  .containsAll(aircraft))
          .as(c.toString())
          .isEqualTo(c.land());
    }
  }

  /**
   * Amphibious Doctrine: Marines get +1 attack when assaulting from an Attack Naval Transport, and
   * the nation's infantry-class units take no double casualties.
   */
  @Test
  void amphibiousDoctrineHelpsAssaults() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final Territory picardy = data.getMap().getTerritoryOrNull("Picardy");
    Assumptions.assumeTrue(picardy != null, "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    declareWar(data, germany, data.getPlayerList().getPlayerId("France"));
    final Territory a23 = emptySea(data, "A23");
    for (final String type : List.of("naval_transport", "attack_naval_transport")) {
      for (final boolean unloaded : List.of(false, true)) {
        final Unit transport = create(data, a23, germany, type, 1).get(0);
        final Unit marine = create(data, picardy, germany, "marines", 1).get(0);
        if (unloaded) {
          // as after a landing with no battle at sea
          transport.setUnloaded(List.of(marine));
          data.performChange(
              ChangeFactory.unitPropertyChange(marine, picardy, Unit.PropertyName.UNLOADED_TO));
        } else {
          marine.setTransportedBy(transport);
        }
        assertThat(attackValue(data, List.of(marine), List.of())).isEqualTo(2);
        data.performChange(
            ChangeFactory.unitPropertyChange(marine, true, Unit.PropertyName.UNLOADED_AMPHIBIOUS));
        assertThat(attackValue(data, List.of(marine), List.of()))
            .as(type)
            .isEqualTo(type.startsWith("attack") ? 3 : 2);
      }
    }
    final List<Unit> infantry = create(data, a23, germany, "infantry", 1);
    final List<Unit> armor = create(data, a23, germany, "medium_armor", 1);
    final List<Unit> attackers = new ArrayList<>(infantry);
    attackers.addAll(armor);
    final MustFightBattle battle = headlessBattle(data, picardy, germany, attackers, List.of());
    assertThat(battle.getDoubleCasualtyUnits()).containsExactlyInAnyOrderElementsOf(attackers);
    addTechnology(data, germany, "Amphibious Doctrine");
    assertThat(battle.getDoubleCasualtyUnits()).containsExactlyInAnyOrderElementsOf(armor);
  }

  /** A new transport with an infantry aboard in {@code sea}; adds the transport to the ships. */
  private static List<Unit> loaded(
      final GameData data, final Territory sea, final GamePlayer owner, final List<Unit> ships) {
    final Unit transport = create(data, sea, owner, "naval_transport", 1).get(0);
    final List<Unit> infantry = create(data, sea, owner, "infantry", 1);
    infantry.get(0).setTransportedBy(transport);
    ships.add(transport);
    return infantry;
  }

  /** Makes up for the movement that ships lose out of Naval Supply. */
  private static void suppliedShips(final GameData data, final List<Unit> ships) {
    ships.forEach(
        u ->
            data.performChange(
                ChangeFactory.unitPropertyChange(u, 1, Unit.PropertyName.BONUS_MOVEMENT)));
  }

  /** Starts {@code player}'s continuing move, with its screening battles. */
  private static void continuingMove(
      final GameData data, final IDelegateBridge bridge, final GamePlayer player) {
    data.getSequence().setRoundAndStep(1, "Continuing Move", player);
    data.getMoveDelegate().setDelegateBridgeAndPlayer(bridge);
    data.getMoveDelegate().start();
  }

  /** New aircraft on Maritime Air Patrol in {@code sea}, since an earlier turn. */
  private static List<Unit> onPatrol(
      final GameData data,
      final Territory sea,
      final GamePlayer owner,
      final String type,
      final int count) {
    final List<Unit> aircraft = create(data, sea, owner, type, count);
    aircraft.forEach(
        u -> data.performChange(ChangeFactory.unitPropertyChange(u, 1, Unit.PropertyName.PATROL)));
    return aircraft;
  }

  /** {@code name} without the units that start there. */
  private static Territory emptySea(final GameData data, final String name) {
    final Territory sea = territory(data, name);
    data.performChange(ChangeFactory.removeUnits(sea, List.copyOf(sea.getUnits())));
    return sea;
  }

  private static void addTechnology(
      final GameData data, final GamePlayer player, final String name) {
    TechTracker.addAdvance(
        player,
        bridge(data, player, 0),
        TechAdvance.getTechAdvances(data.getTechnologyFrontier()).stream()
            .filter(a -> a.getName().equals(name))
            .findFirst()
            .orElseThrow());
  }

  /** Starts {@code player}'s combat movement. */
  private static MoveDelegate combatMove(
      final GameData data, final IDelegateBridge bridge, final GamePlayer player) {
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    data.getSequence().setRoundAndStep(1, "Combat Move", player);
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    return moves;
  }

  /** {@code player}'s combat, with nothing but convoy raids. */
  private static void makeRaids(
      final GameData data, final IDelegateBridge bridge, final GamePlayer player) {
    data.getMoveDelegate().end();
    data.getSequence().setRoundAndStep(1, "Combat", player);
    data.getBattleDelegate().setDelegateBridgeAndPlayer(bridge);
    data.getBattleDelegate().start();
    data.getBattleDelegate().end();
  }

  /** Starts {@code player}'s combat and fights the battle in {@code sea}, if there is one. */
  private static void fightAt(
      final GameData data,
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Territory sea) {
    data.getSequence().setRoundAndStep(1, "Combat", player);
    data.getBattleDelegate().setDelegateBridgeAndPlayer(bridge);
    data.getBattleDelegate().start();
    final IBattle battle =
        data.getBattleDelegate().getBattleTracker().getPendingBattle(sea, BattleType.NORMAL);
    if (battle != null) {
      battle.fight(bridge);
    }
  }

  /** {@code player}'s dice all roll {@code die}, and everyone else's {@code others} (0-based). */
  private static void diceByPlayer(
      final IDelegateBridge bridge, final GamePlayer player, final int die, final int others) {
    when(bridge.getRandom(anyInt(), anyInt(), any(), any(), anyString()))
        .thenAnswer(
            invocation -> {
              final int[] dice = new int[invocation.getArgument(1, Integer.class)];
              java.util.Arrays.fill(dice, player.equals(invocation.getArgument(2)) ? die : others);
              return dice;
            });
  }

  private static int hitPoints(final List<Unit> units) {
    return units.stream().mapToInt(u -> u.getUnitAttachment().getHitPoints() - u.getHits()).sum();
  }

  private static List<Unit> create(
      final GameData data,
      final Territory at,
      final GamePlayer owner,
      final String type,
      final int count) {
    final List<Unit> units =
        new ArrayList<>(data.getUnitTypeList().getUnitTypeOrThrow(type).create(count, owner));
    data.performChange(ChangeFactory.addUnits(at, units));
    return units;
  }

  /** New ships in port in {@code land}, at a facility that faces {@code sea}. */
  private static List<Unit> inPort(
      final GameData data,
      final Territory land,
      final Territory sea,
      final GamePlayer owner,
      final String type,
      final int count) {
    final List<Unit> ships = create(data, land, owner, type, count);
    final Unit facility =
        land.getMatches(
                f ->
                    f.getUnitAttachment().getTakesInPort().contains(ships.get(0).getType())
                        && InPort.seas(data, f, land).contains(sea))
            .get(0);
    ships.forEach(u -> data.performChange(InPort.inPort(u, facility)));
    return ships;
  }

  /** The player on the other end of {@code bridge}, for everyone: it takes default casualties. */
  private static Player remote(final IDelegateBridge bridge) {
    final Player remote = mock(Player.class);
    when(bridge.getRemotePlayer()).thenReturn(remote);
    when(bridge.getRemotePlayer(any())).thenReturn(remote);
    when(bridge.getCostsForTuv(any()))
        .thenAnswer(i -> new TuvCostsCalculator().getCostsForTuv(i.getArgument(0)));
    when(remote.selectCasualties(
            any(),
            any(),
            anyInt(),
            any(),
            any(),
            any(),
            any(),
            any(),
            anyBoolean(),
            any(),
            any(),
            any(),
            any(),
            anyBoolean()))
        .thenAnswer(
            invocation ->
                new CasualtyDetails(invocation.getArgument(10, CasualtyList.class), true));
    // no declarations of war unless a test says so
    when(remote.chooseDeclarationOfWar(any(), any(), any(), any())).thenReturn(-1);
    // conquered Chinese land zones kept unless a test says so (rule 10.10.1)
    when(remote.chooseGift(any(), any())).thenReturn(-1);
    return remote;
  }

  /** Answers the questions about declarations of war: the option {@code answer} gives, or none. */
  private static void answerDeclarations(
      final Player remote, final BiFunction<String, List<String>, Integer> answer) {
    when(remote.chooseDeclarationOfWar(any(), any(), any(), any()))
        .thenAnswer(i -> answer.apply(i.getArgument(0), i.getArgument(1)));
  }

  private static int optionStarting(final List<String> options, final String start) {
    for (int i = 0; i < options.size(); i++) {
      if (options.get(i).startsWith(start)) {
        return i;
      }
    }
    return -1;
  }

  /** Rule 1.8: canals join their sea zones for those who hold the canal's land zone. */
  @Test
  void convoyLinesCloseWhenAnEnemyHoldsAnEnd() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeFalse(ConvoyLines.all(data).isEmpty(), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");

    assertThat(ConvoyLines.all(data)).hasSize(18).allMatch(ConvoyLines.Line::isOpen);
    assertThat(ConvoyLines.in(data, territory(data, "A44")))
        .as("rule 10.9's example")
        .extracting(ConvoyLines.Line::value)
        .containsExactlyInAnyOrder(6, 6, 3);

    final Supplier<ConvoyLines.Line> nagasaki =
        () ->
            ConvoyLines.of(data, japan).stream()
                .filter(l -> l.name().equals("Nagasaki Line"))
                .findAny()
                .orElseThrow();
    data.performChange(ChangeFactory.changeOwner(territory(data, "Rehe"), ussr));
    assertThat(nagasaki.get().isOpen()).as("a nation at peace holds an end").isTrue();
    declareWar(data, japan, ussr);
    assertThat(nagasaki.get().isOpen()).isFalse();
    data.performChange(ChangeFactory.changeOwner(territory(data, "Rehe"), japan));
    assertThat(nagasaki.get().isOpen()).isTrue();

    // the USSR's Arctic Lend-lease bonus: no enemy submarines on the line, Kola held, no war with
    // an Allies' Major Power
    final UnitType submarine = data.getUnitTypeList().getUnitTypeOrThrow("submarine");
    final Territory a17 = territory(data, "A17");
    final int base = bonus(data, ussr);
    a17.getUnitCollection().addAll(submarine.create(1, germany));
    assertThat(bonus(data, ussr)).as("a submarine at peace with the USSR").isEqualTo(base);
    declareWar(data, germany, ussr);
    assertThat(bonus(data, ussr)).as("an enemy submarine").isEqualTo(base - 2);
    a17.getUnitCollection()
        .removeAll(a17.getUnitCollection().getMatches(u -> u.isOwnedBy(germany)));
    assertThat(bonus(data, ussr)).isEqualTo(base);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Kola"), germany));
    assertThat(bonus(data, ussr)).as("Kola lost").isEqualTo(base - 2);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Kola"), ussr));
    declareWar(data, usa, ussr);
    assertThat(bonus(data, ussr)).as("at war with the USA").isEqualTo(base - 2);
  }

  @Test
  void canalsAreOpenToTheirHolders() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final Territory a11 = data.getMap().getTerritoryOrNull("A11");
    Assumptions.assumeTrue(germany != null && a11 != null, "the full map only");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Territory a12 = territory(data, "A12");
    final UnitType destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    final Unit german = destroyer.create(germany);
    final Unit british = destroyer.create(britain);
    a11.getUnitCollection().addAll(List.of(german, british));
    final var validator = new MoveValidator(data, true);
    final Route kiel = new Route(a11, a12);
    assertThat(validator.validateCanal(kiel, List.of(german), germany)).isNull();
    assertThat(validator.validateCanal(kiel, List.of(british), britain))
        .as("Western Germany is German")
        .isNotNull();
    data.performChange(ChangeFactory.changeOwner(territory(data, "Western Germany"), britain));
    assertThat(validator.validateCanal(kiel, List.of(british), britain)).isNull();
    assertThat(data.getMap().getNeighbors(territory(data, "M7"))).contains(territory(data, "M10"));
    assertThat(data.getMap().getNeighbors(territory(data, "A14")))
        .as("the Baltic-White Sea Canal takes one submarine a turn, by a move of its own")
        .doesNotContain(territory(data, "A9"));
  }

  /** Rule 8.2: technology in stages, rolled for with Major Factories, on the full map. */
  @Test
  void technologyIsResearchedInStages() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && StagedTechnology.inUse(data), "the full map with technology");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer fec = data.getPlayerList().getPlayerId("FEC");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    assertThat(TechAdvance.getPlayerTechCategories(germany)).hasSize(16);
    assertThat(TechAdvance.getPlayerTechCategories(fec)).as("shares Britain's").isEmpty();

    // one roll for every undamaged Major Factory in its own territory
    final long majors =
        data.getMap().getTerritories().stream()
            .filter(t -> t.isOwnedBy(germany))
            .flatMap(t -> t.getUnits().stream())
            .filter(u -> u.getType().getName().equals("factory_major") && u.isOwnedBy(germany))
            .filter(u -> u.getUnitDamage() == 0)
            .count();
    assertThat(majors).isPositive();
    assertThat(StagedTechnology.rolls(data, germany)).isEqualTo(majors);
    assertThat(StagedTechnology.rolls(data, usa) == 0)
        .as("USA below 10 IPP income")
        .isEqualTo(StagedTechnology.income(data, usa) < 10);
    assertThat(StagedTechnology.rolls(data, ussr) == 0)
        .as("USSR below 15 IPP income")
        .isEqualTo(StagedTechnology.income(data, ussr) < 15);

    // Stage III waits for July 1939
    final StagedTechnology.Option armor = option(data, germany, "Heavy Armor");
    assertThat(armor.roll()).isEqualTo(8);
    final IDelegateBridge bridge = bridge(data, germany, 11);
    for (int i = 0; i < 2; i++) {
      assertThat(
              StagedTechnology.roll(bridge, germany, List.of(armor.technology()), List.of())
                  .getHits())
          .isOne();
    }
    assertThat(option(data, germany, "Heavy Armor").available()).isFalse();
    TechTracker.addAdvance(germany, bridge, armor.technology().getTechs().get(2));
    assertThat(buys(germany, "tiger")).isFalse();
    assertThat(
            StagedTechnology.roll(bridge, germany, List.of(armor.technology()), List.of())
                .getAdvances())
        .containsExactly("Heavy Armor");
    fireBeforePurchase(data, bridge, germany);
    assertThat(buys(germany, "tiger")).as("available after developing Heavy Armor").isTrue();
    assertThat(buys(germany, "heavy_armor")).isTrue();
    assertThat(buys(germany, "jet_fighter")).isFalse();

    // Improved Factories: a Major Factory produces 8 instead of 5
    final Unit factory =
        data.getMap().getTerritories().stream()
            .filter(t -> t.isOwnedBy(germany))
            .flatMap(t -> t.getUnits().stream())
            .filter(u -> u.getType().getName().equals("factory_major"))
            .findFirst()
            .orElseThrow();
    final Territory where =
        data.getMap().getTerritories().stream()
            .filter(t -> t.getUnits().contains(factory))
            .findFirst()
            .orElseThrow();
    final int before = UnitUtils.getHowMuchCanUnitProduce(factory, where, true, true);
    for (final TechAdvance stage :
        option(data, germany, "Improved Factories").technology().getTechs()) {
      TechTracker.addAdvance(germany, bridge, stage);
    }
    assertThat(UnitUtils.getHowMuchCanUnitProduce(factory, where, true, true))
        .isEqualTo(before + 3);

    // the Commonwealth shares technology: Britain's jets are FEC's too
    final IDelegateBridge british = bridge(data, britain, 11);
    for (final TechAdvance stage : option(data, britain, "Jet Fighters").technology().getTechs()) {
      assertThat(stage.hasTech(fec.getTechAttachment())).isFalse();
      TechTracker.addAdvance(britain, british, stage);
    }
    final StagedTechnology.Option radar = option(data, britain, "Radar");
    StagedTechnology.roll(british, britain, List.of(radar.technology()), List.of());
    assertThat(radar.technology().getTechs().get(0).hasTech(fec.getTechAttachment())).isTrue();
    fireBeforePurchase(data, british, fec);
    assertThat(buys(fec, "jet_fighter")).isFalse();
    // (Jet Fighters were given to Britain alone above, so FEC still lacks them)
    for (final TechAdvance stage : option(data, britain, "Jet Fighters").technology().getTechs()) {
      TechTracker.addAdvance(fec, british, stage);
    }
    fireBeforePurchase(data, british, fec);
    assertThat(buys(fec, "jet_fighter")).isTrue();

    assertThat(ProStagedTechUtils.choose(data, germany, List.of())).hasSize((int) majors);
  }

  private static StagedTechnology.Option option(
      final GameData data, final GamePlayer player, final String name) {
    return StagedTechnology.options(data, player).stream()
        .filter(o -> o.getName().equals(name))
        .findFirst()
        .orElseThrow();
  }

  private static boolean buys(final GamePlayer player, final String unit) {
    return player.getProductionFrontier().getRules().stream()
        .anyMatch(r -> r.getName().equals("buy_" + unit));
  }

  private static Territory territory(final GameData data, final String name) {
    final Territory territory = data.getMap().getTerritoryOrNull(name);
    assertThat(territory).as(name).isNotNull();
    return territory;
  }

  /**
   * Rule 5.3 on the full map: Wartime Bonus Income is paid with income while at war with a Major
   * Power, while the national sheet's conditions hold.
   */
  @Test
  void wartimeBonusIncomeIsPaidAtWar() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(
        germany != null && !RulesAttachment.getNationalObjectives(germany).isEmpty(),
        "the full map only");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer anzac = data.getPlayerList().getPlayerId("ANZAC");
    final GamePlayer kmt = data.getPlayerList().getPlayerId("KMT");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");

    // at peace with every Major Power: nothing
    for (final GamePlayer p : List.of(germany, italy, japan, anzac, kmt, usa)) {
      assertThat(bonus(data, p)).as(p.getName()).isZero();
    }
    final int germanIncome = income(data, "Germany");

    // Germany at war with France: Sweden is neutral (+3); Northern Norway and Romania are not
    // German
    declareWar(data, germany, france);
    assertThat(bonus(data, germany)).isEqualTo(3);
    assertThat(income(data, "Germany")).as("the income estimate").isEqualTo(germanIncome + 3);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Northern Norway"), germany));
    data.performChange(ChangeFactory.changeOwner(territory(data, "Southern Iran"), germany));
    assertThat(bonus(data, germany))
        .as("+2 each for Northern Norway and Southern Iran")
        .isEqualTo(7);

    // Japan's Chinese zones pay at peace too, +1 each
    data.performChange(ChangeFactory.changeOwner(territory(data, "Nanking"), japan));
    data.performChange(ChangeFactory.changeOwner(territory(data, "Beiping"), japan));
    assertThat(bonus(data, japan)).isEqualTo(2);

    // the USA at war: all its Home Country cities (+12)
    declareWar(data, usa, japan);
    assertThat(bonus(data, usa)).isEqualTo(12);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Chicago"), japan));
    assertThat(bonus(data, usa)).isZero();

    // Italy at war: the Allies' warships in the Mediterranean, not their transports, stop it
    declareWar(data, italy, britain);
    final List<Territory> mediterranean =
        data.getMap().getTerritories().stream()
            .filter(t -> t.isWater() && t.getName().matches("M[1-9]"))
            .toList();
    final UnitType transport = data.getUnitTypeList().getUnitTypeOrThrow("naval_transport");
    final UnitType destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    for (final Territory t : mediterranean) {
      t.getUnitCollection()
          .removeAll(t.getUnitCollection().getMatches(u -> u.getUnitAttachment().isSea()));
    }
    mediterranean.get(0).getUnitCollection().addAll(transport.create(1, britain));
    assertThat(bonus(data, italy)).isEqualTo(2);
    mediterranean.get(0).getUnitCollection().addAll(destroyer.create(1, france));
    assertThat(bonus(data, italy)).as("a French destroyer, though not at war").isZero();

    // ANZAC at war: no enemy warships within two sea zones of Australia
    declareWar(data, japan, anzac);
    final Territory p72 = territory(data, "P72");
    p72.getUnitCollection()
        .removeAll(p72.getUnitCollection().getMatches(u -> u.getUnitAttachment().isSea()));
    final int anzacBonus = bonus(data, anzac);
    assertThat(anzacBonus).isEqualTo(2);
    p72.getUnitCollection().addAll(destroyer.create(1, japan));
    assertThat(bonus(data, anzac)).isEqualTo(anzacBonus - 2);

    // the Burma Road: from July 1938, Japan and KMT at war, KMT in Yunnan, the Allies in Burma
    data.performChange(ChangeFactory.changeOwner(territory(data, "Yunnan"), kmt));
    declareWar(data, japan, kmt);
    assertThat(bonus(data, kmt)).as("before July 1938").isZero();
    data.getSequence().setRoundOffset(4); // July 1938
    assertThat(bonus(data, kmt)).isEqualTo(2);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Burma"), japan));
    assertThat(bonus(data, kmt)).isZero();
  }

  private static int bonus(final GameData data, final GamePlayer player) {
    return EndTurnDelegate.findNationalObjectiveAndTriggerResources(player, data)
        .getInt(data.getResourceList().getResourceOrThrow("PUs"));
  }

  @Test
  void incomeStartsBelowFullProductionAndRises() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    Assumptions.assumeTrue(
        ussr != null && PlayerAttachment.getIncomeShortfall(ussr) > 0, "the income rules only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    assertThat(income(data, "USSR")).isEqualTo(4);
    assertThat(income(data, "Great_Britain")).isEqualTo(11);
    assertThat(income(data, "USA")).isEqualTo(6);
    assertThat(income(data, "Germany")).isEqualTo(20);

    // every die rolls a 1
    final IDelegateBridge bridge = bridge(data, germany, 0);
    data.getSequence().setRoundOffset(1); // January 1937
    fireBeforePurchase(data, bridge, ussr);
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).as("rearmament 1D6").isEqualTo(41);
    fireBeforePurchase(data, bridge, ussr);
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).as("once in January 1937").isEqualTo(41);

    final PoliticsDelegate politics = data.getPoliticsDelegate();
    politics.setDelegateBridgeAndPlayer(bridge);
    for (final String target : List.of("USSR", "Poland")) {
      politics.attemptAction(
          (PoliticalActionAttachment)
              germany.getAttachment("politicalActionAttachment_Germany_DeclareWar_" + target));
    }
    assertThat(PlayerAttachment.getDeclaredWarOn(germany))
        .extracting(GamePlayer::getName)
        .containsExactly("USSR", "Poland");
    // rule 5.2: rolled immediately
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).as("Full Production").isZero();
    assertThat(PlayerAttachment.getIncomeShortfall(britain))
        .as("+1D12 for the USSR, +2D12 for Poland")
        .isEqualTo(14 - 1 - 2);
    assertThat(PlayerAttachment.getIncomeShortfall(france))
        .as("+5 for the USSR, +2D12 for Poland")
        .isEqualTo(12 - 5 - 2);
    assertThat(income(data, "USSR"))
        .as(
            "Full Production, +3 Wartime Bonus Income for Moscow, Leningrad and Stalingrad, +2"
                + " for Arctic Lend-lease, and Mongolia's land zones: it Aligns at war (rule 4.7)")
        .isEqualTo(46 + 3 + 2 + 2);
    TriggerAttachment.fireImmediateTriggers(bridge);
    assertThat(PlayerAttachment.getIncomeShortfall(britain)).as("each only once").isEqualTo(11);
  }

  /** Rules 5.1 and 5.4: who may declare war on whom, and what it costs. */
  @Test
  void declarationsOfWarFollowRule51() {
    GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(
        data.getPlayerList()
                .getPlayerId("Germany")
                .getAttachment("politicalActionAttachment_Germany_DeclareWar_British_Commonwealth")
            != null,
        "the declaration of war rules only");
    // July 1936
    assertThat(mayDeclareWar(data, "Germany", "British_Commonwealth")).isTrue();
    assertThat(mayDeclareWar(data, "Germany", "Vichy")).as("same alliance").isFalse();
    assertThat(mayDeclareWar(data, "USSR", "Poland")).as("below Wartime Income").isFalse();
    assertThat(mayDeclareWar(data, "Great_Britain", "Ireland")).isFalse();
    assertThat(mayDeclareWar(data, "KMT", "Japan")).as("in Chinese Home Country").isTrue();
    assertThat(mayDeclareWar(data, "KMT", "Germany")).isFalse();
    assertThat(mayDeclareWar(data, "CCP", "British_Commonwealth")).as("Hong Kong").isTrue();

    // Great Britain at Wartime Income: the Axis nation must have given cause
    setShortfall(data, "Great_Britain", 0);
    assertThat(mayDeclareWar(data, "Great_Britain", "Siam")).as("Axis Minor Power").isTrue();
    assertThat(mayDeclareWar(data, "Great_Britain", "Vichy")).as("not in the game").isFalse();
    assertThat(mayDeclareWar(data, "Great_Britain", "Italy")).isFalse();
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Territory malta = data.getMap().getTerritoryOrThrow("Malta");
    data.performChange(ChangeFactory.changeOwner(malta, italy));
    assertThat(mayDeclareWar(data, "Great_Britain", "Italy")).as("it has Malta").isTrue();
    data.performChange(ChangeFactory.changeOwner(malta, britain));
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(italy), List.of(britain), "lendLeaseInterdictions"));
    assertThat(mayDeclareWar(data, "Great_Britain", "Italy")).as("Lend-lease").isTrue();
    assertThat(mayDeclareWar(data, "Great_Britain", "Germany")).isFalse();
    declare(data, "Germany", "Poland");
    assertThat(mayDeclareWar(data, "Great_Britain", "Germany")).as("war on Poland").isTrue();

    // a neutral: 10 IPP, and the USA's income falls by 10; once at Wartime Income, always
    setShortfall(data, "USA", 0);
    data.performChange(
        ChangeFactory.changeResourcesChange(
            britain,
            data.getResourceList().getResourceOrThrow("PUs"),
            15 - britain.getResources().getQuantity("PUs")));
    declare(data, "Great_Britain", "Ireland");
    assertThat(britain.getResources().getQuantity("PUs")).isEqualTo(5);
    assertThat(data.getPlayerList().getPlayerId("ANZAC"))
        .matches(p -> p.isAtWar(player(p, "Ireland")), "the Commonwealth is one nation");
    assertThat(PlayerAttachment.getIncomeShortfall(player(britain, "USA"))).isEqualTo(10);
    assertThat(mayDeclareWar(data, "USA", "Germany")).as("Wartime Income reached").isTrue();
    declare(data, "Great_Britain", "Nepal");
    assertThat(britain.isAtWar(player(britain, "Nepal"))).as("cannot pay").isFalse();

    // the USSR: the Allied nation at Full Production, and 10 IPP less income
    data = GameParser.parse(xml, false).orElseThrow();
    setShortfall(data, "USSR", 28);
    assertThat(mayDeclareWar(data, "USSR", "Japan")).as("18 IPP").isFalse();
    setShortfall(data, "USSR", 27);
    assertThat(mayDeclareWar(data, "USSR", "Japan")).as("19 IPP").isTrue();
    assertThat(mayDeclareWar(data, "USSR", "France")).as("France at 6 IPP").isFalse();
    setShortfall(data, "France", 0);
    setShortfall(data, "USA", 0);
    assertThat(mayDeclareWar(data, "Great_Britain", "USSR")).isFalse();
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final Territory viipuri = data.getMap().getTerritoryOrThrow("Viipuri Province");
    final Territory crete = data.getMap().getTerritoryOrThrow("Crete");
    final GamePlayer greece = crete.getOwner();
    data.performChange(ChangeFactory.changeOwner(viipuri, ussr));
    assertThat(mayDeclareWar(data, "Great_Britain", "USSR")).as("Soviet sphere").isFalse();
    data.performChange(ChangeFactory.changeOwner(crete, ussr));
    assertThat(mayDeclareWar(data, "Great_Britain", "USSR")).as("outside it").isTrue();
    data.performChange(ChangeFactory.changeOwner(crete, greece));
    declare(data, "USSR", "France");
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).isEqualTo(37);
    assertThat(mayDeclareWar(data, "USSR", "Japan")).as("Wartime Income reached").isTrue();
    assertThat(PlayerAttachment.getIncomeShortfall(player(ussr, "Great_Britain")))
        .as("war on France moves Great Britain to Full Production")
        .isZero();
    assertThat(mayDeclareWar(data, "Great_Britain", "USSR")).as("war on France").isTrue();

    // war on China is war on all of it
    declare(data, "Japan", "China");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    assertThat(List.of("KMT", "CCP", "Warlord_Yunnan", "Warlord_Sinkiang"))
        .allMatch(name -> japan.isAtWar(player(japan, name)));
    assertThat(mayDeclareWar(data, "Japan", "China")).isFalse();
  }

  /** Rule 4.6: members of an Alliance are Aligned once at war with the same Major Power. */
  @Test
  void alliancesAlignAtWarWithTheSameMajorPower() {
    final GameData data = alignmentData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer france = player(germany, "France");
    final GamePlayer usa = player(germany, "USA");
    final GamePlayer italy = player(germany, "Italy");
    final GamePlayer japan = player(germany, "Japan");
    declare(data, "Germany", "British_Commonwealth");
    assertThat(britain.isAllied(france)).isFalse();
    declare(data, "Germany", "France");
    assertThat(List.of("Great_Britain", "FEC", "ANZAC"))
        .allMatch(name -> france.isAllied(player(france, name)));
    assertThat(britain.isAllied(usa)).as("the USA is at peace").isFalse();
    assertThat(germany.isAllied(italy)).isFalse();
    declare(data, "Italy", "France");
    assertThat(germany.isAllied(italy)).isTrue();
    declare(data, "Japan", "China");
    declare(data, "Germany", "China");
    assertThat(germany.isAllied(japan)).as("China is not a Major Power").isFalse();
    declare(data, "Japan", "USA");
    assertThat(britain.isAllied(usa)).as("no common enemy").isFalse();
    declare(data, "Japan", "British_Commonwealth");
    assertThat(britain.isAllied(usa)).isTrue();
    assertThat(france.isAllied(usa)).as("France is not at war with Japan").isFalse();
    assertThat(germany.isAllied(japan)).isTrue();
    assertThat(italy.isAllied(japan)).as("Italy is not at war with them").isFalse();
    assertThat(usa.isAllied(player(usa, "KMT"))).as("a Minor Power until evolved").isFalse();
  }

  /** Rule 4.6: "Aircraft may not utilize Carriers from another Major Power." */
  @Test
  void aircraftUseOnlyTheirOwnCarriers() {
    final GameData data = alignmentData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer france = player(germany, "France");
    declare(data, "Germany", "British_Commonwealth");
    declare(data, "Germany", "France");
    final Territory a20 = emptySea(data, "A20");
    create(data, a20, britain, "fleet_carrier", 1);
    final List<Unit> french = fighterType(data).create(1, france);
    final List<Unit> british = fighterType(data).create(1, britain);
    final List<Unit> anzac = fighterType(data).create(1, player(germany, "ANZAC"));
    assertThat(AirMovementValidator.canLand(british, a20, britain, data)).isTrue();
    assertThat(AirMovementValidator.canLand(anzac, a20, anzac.get(0).getOwner(), data))
        .as("the Commonwealth is one Major Power")
        .isTrue();
    assertThat(AirMovementValidator.canLand(french, a20, france, data)).isFalse();

    // nor do carriers carry the other nation's aircraft along; battles count room by nation
    create(data, a20, france, "fleet_carrier", 1);
    data.performChange(ChangeFactory.addUnits(a20, french));
    assertThat(MoveValidator.carrierMustMoveWith(a20, britain)).isEmpty();
    final List<List<Unit>> groups =
        AirMovementValidator.groupsSharingCarriers(data, a20.getUnits());
    assertThat(groups).hasSize(2);
    assertThat(groups).allMatch(g -> g.stream().map(Unit::getOwner).distinct().count() == 1);
  }

  private static UnitType fighterType(final GameData data) {
    return data.getUnitTypeList().getUnitTypeOrThrow("fighter");
  }

  /**
   * Rule 0.3: units in an Aligned land zone that a nation they are not at war with attacks take no
   * part, and move to the nearest Friendly land zone when it is captured.
   */
  @Test
  void unitsNotAtWarWithTheAttackerTakeNoPart() {
    for (final boolean defended : List.of(false, true)) {
      final GameData data = alignmentData();
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer britain = player(germany, "Great_Britain");
      final GamePlayer france = player(germany, "France");
      declare(data, "Italy", "British_Commonwealth");
      declare(data, "Italy", "France");
      declare(data, "Germany", "France");
      assertThat(britain.isAllied(france)).isTrue();
      final Territory picardy = territory(data, "Picardy");
      final Territory normandy = territory(data, "Normandy");
      final Territory a22 = emptySea(data, "A22");
      for (final Territory t : List.of(picardy, normandy)) {
        data.performChange(
            ChangeFactory.removeUnits(t, t.getMatches(Matches.unitIsNotInfrastructure())));
      }
      data.performChange(ChangeFactory.changeOwner(picardy, germany));
      final List<Unit> attackers = create(data, picardy, germany, "infantry", 3);
      final List<Unit> guests = create(data, normandy, britain, "infantry", 2);
      final List<Unit> ships = inPort(data, normandy, a22, britain, "destroyer", 1);
      final List<Unit> french =
          defended ? create(data, normandy, france, "infantry", 1) : List.of();
      final IDelegateBridge bridge = bridge(data, germany, 0);
      remote(bridge);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      assertThat(moves.performMove(new MoveDescription(attackers, new Route(picardy, normandy))))
          .isEmpty();
      if (defended) {
        assertThat(normandy.getUnits()).containsAll(guests);
        moves.end();
        fightAt(data, bridge, germany, normandy);
      }
      assertThat(normandy.getOwner()).isEqualTo(germany);
      assertThat(normandy.getUnits()).noneMatch(french::contains);
      assertThat(normandy.getUnits()).doesNotContainAnyElementsOf(guests);
      assertThat(data.getMap().getTerritories())
          .filteredOn(t -> t.getUnits().containsAll(guests))
          .as("the nearest Friendly land zone")
          .singleElement()
          .matches(t -> t.isOwnedBy(france) && data.getMap().getDistance(normandy, t) == 1);
      assertThat(a22.getUnits()).as("put to sea").containsAll(ships);
      assertThat(ships).noneMatch(InPort::isInPort);
      if (!defended) {
        moves.undoMove(0);
        assertThat(normandy.getOwner()).isEqualTo(france);
        assertThat(normandy.getUnits()).containsAll(guests).containsAll(ships);
        assertThat(ships).allMatch(InPort::isInPort);
      }
    }
  }

  /** Rule 10.10.1: liberated land zones go back to the Major Power that Originally owned them. */
  @Test
  void liberatedLandZonesGoBack() {
    final GameData data = alignmentData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer usa = player(germany, "USA");
    final GamePlayer france = player(germany, "France");
    final GamePlayer fec = player(germany, "FEC");
    for (final String target : List.of("British_Commonwealth", "France", "USA", "Poland")) {
      declare(data, "Germany", target);
    }
    final IDelegateBridge bridge = bridge(data, usa, 0);
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    final Function<String, GamePlayer> liberate =
        name -> {
          final Territory t = territory(data, name);
          data.performChange(ChangeFactory.changeOwner(t, germany));
          tracker.takeOver(t, usa, bridge, null, List.of());
          return t.getOwner();
        };
    assertThat(liberate.apply("Scotland"))
        .extracting(GamePlayer::getName)
        .isEqualTo("Great_Britain");
    assertThat(liberate.apply("Picardy")).isEqualTo(france);
    assertThat(liberate.apply("Warsaw")).as("Originally a Minor Power's").isEqualTo(usa);
    // London alone is not a surrender
    data.performChange(ChangeFactory.changeOwner(territory(data, "London"), germany));
    assertThat(liberate.apply("Scotland"))
        .extracting(GamePlayer::getName)
        .isEqualTo("Great_Britain");
    assertThat(liberate.apply("Calcutta")).isEqualTo(fec);
    // without Paris France has not surrendered yet: that comes at the end of the Combat Phase
    final Territory paris = territory(data, "Paris");
    data.performChange(ChangeFactory.changeOwner(paris, germany));
    assertThat(liberate.apply("Picardy")).isEqualTo(france);
    assertThat(liberate.apply("Paris")).isEqualTo(france);
  }

  /** Rule 5.1: war on a Minor Power comes only from a land unit's combat move. */
  @Test
  void landUnitsDeclareWarOnMinorPowersByMovingIn() {
    final GameData data = warByMoveData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer poland = player(germany, "Poland");
    final Territory dolnoslaske = territory(data, "Dolnoslaske");
    final Territory warsaw = territory(data, "Warsaw");
    final Territory westPoland = territory(data, "West Poland");
    final Territory from = germanNeighbor(data, dolnoslaske);
    final Territory fromWest = germanNeighbor(data, westPoland);

    // the politics step offers Major Powers only
    assertThat(politics(data, "Germany").getValidActions())
        .contains(declaration(data, "Germany", "France"))
        .doesNotContain(declaration(data, "Germany", "Poland"));

    final List<Unit> infantry = create(data, from, germany, "infantry", 3);
    final List<Unit> others = create(data, fromWest, germany, "infantry", 1);
    final List<Unit> fighter = create(data, from, germany, "fighter", 1);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    final Function<List<Unit>, Optional<String>> attack =
        units -> moves.performMove(new MoveDescription(units, new Route(from, dolnoslaske)));
    final MoveDescription west = new MoveDescription(others, new Route(fromWest, westPoland));
    assertThat(attack.apply(fighter)).as("aircraft cannot declare war").isPresent();
    assertThat(poland.isAtWar(germany)).isFalse();

    // the land move does, and the aircraft may follow
    assertThat(attack.apply(infantry)).isEmpty();
    assertThat(poland.isAtWar(germany)).isTrue();
    assertThat(PlayerAttachment.get(germany).getDeclaredWarOn()).contains(poland);
    assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(dolnoslaske))
        .hasSize(1);
    assertThat(attack.apply(fighter)).isEmpty();
    assertThat(moves.performMove(west)).isEmpty();
    assertThat(moves.undoMove(0)).as("other moves need the war").isNotNull();
    assertThat(moves.undoMove(2)).isNull();
    assertThat(moves.undoMove(1)).isNull();
    assertThat(moves.undoMove(0)).isNull();
    assertThat(poland.isAtWar(germany)).isFalse();
    assertThat(PlayerAttachment.get(germany).getDeclaredWarOn()).doesNotContain(poland);
    assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(dolnoslaske))
        .isEmpty();
    assertThat(dolnoslaske.getUnits()).doesNotContainAnyElementsOf(infantry);

    // not in non-combat movement
    moves.end();
    data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
    moves.start();
    assertThat(attack.apply(infantry)).isPresent();
    assertThat(poland.isAtWar(germany)).isFalse();
    assertThat(warsaw.getOwner()).isEqualTo(poland);
  }

  /** Rule 5.4: the Allies pay 10 IPP, and it triggers the USA's loss when the moves are done. */
  @Test
  void warByMoveCostsAndTriggersIncome() {
    final GameData data = warByMoveData();
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer ireland = player(britain, "Ireland");
    final GamePlayer usa = player(britain, "USA");
    final Territory ulster = territory(data, "Northern Ireland");
    final List<Unit> infantry = create(data, ulster, britain, "infantry", 2);
    final MoveDescription attack =
        new MoveDescription(infantry, new Route(ulster, territory(data, "Ireland")));
    final IDelegateBridge bridge = bridge(data, britain, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, britain);
    assertThat(moves.performMove(attack).orElseThrow()).contains("may not declare war on Ireland");
    setShortfall(data, "Great_Britain", 0);
    setShortfall(data, "USA", 0);
    setPus(data, britain, 9);
    assertThat(moves.performMove(attack).orElseThrow()).contains("costs 10");
    setPus(data, britain, 15);
    assertThat(moves.performMove(attack)).isEmpty();
    assertThat(britain.getResources().getQuantity("PUs")).isEqualTo(5);
    assertThat(player(britain, "ANZAC").isAtWar(ireland)).isTrue();
    assertThat(PlayerAttachment.getIncomeShortfall(usa)).as("may still be undone").isZero();
    assertThat(moves.undoMove(0)).isNull();
    assertThat(britain.getResources().getQuantity("PUs")).isEqualTo(15);
    assertThat(player(britain, "ANZAC").isAtWar(ireland)).isFalse();
    assertThat(moves.performMove(attack)).isEmpty();
    moves.end();
    assertThat(PlayerAttachment.getIncomeShortfall(usa)).isEqualTo(10);
  }

  /** A landing is a land unit's move too, also on a nation without units; no ship starts it. */
  @Test
  void landingsDeclareWarOnUndefendedMinorPowers() {
    final GameData data = warByMoveData();
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    final Territory albania = territory(data, "Albania");
    final GamePlayer albanians = albania.getOwner();
    final Territory m5 = emptySea(data, "M5");
    final Unit transport = create(data, m5, italy, "naval_transport", 1).get(0);
    final List<Unit> infantry = create(data, m5, italy, "infantry", 1);
    data.performChange(
        ChangeFactory.unitPropertyChange(
            infantry.get(0), transport, Unit.PropertyName.TRANSPORTED_BY));
    final IDelegateBridge bridge = bridge(data, italy, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, italy);
    // not the Annexation (rule 5.6)
    PoliticalActionAttachment.getPoliticalActionAttachments(italy).stream()
        .filter(a -> !a.getAnnexes().isEmpty())
        .forEach(
            a ->
                data.performChange(
                    ChangeFactory.attachmentPropertyChange(a, 0, "attemptsLeftThisTurn")));
    final MoveDescription landing = new MoveDescription(infantry, new Route(m5, albania));
    assertThat(moves.performMove(landing)).isEmpty();
    assertThat(italy.isAtWar(albanians)).isTrue();
    assertThat(moves.undoMove(0)).isNull();
    assertThat(italy.isAtWar(albanians)).isFalse();
    assertThat(albania.getOwner()).isEqualTo(albanians);
    assertThat(moves.performMove(landing)).isEmpty();
    moves.end();
    fightAt(data, bridge, italy, albania);
    assertThat(albania.getOwner()).isEqualTo(italy);
  }

  /** The AI opens a war by moving in where it is strong enough, and never pays for one. */
  @Test
  void aiDeclaresWarByMovingIn() {
    final GameData data = warByMoveData();
    withoutWarPlans(data);
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final Territory dolnoslaske = territory(data, "Dolnoslaske");
    for (final Territory t : data.getMap().getTerritories()) {
      data.performChange(
          ChangeFactory.removeUnits(
              t, t.getMatches(Matches.unitIsOwnedBy(germany).and(Matches.unitIsLand()))));
    }
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    AiRandom.setSource(
        () ->
            new Random() {
              @Override
              public double nextDouble() {
                return 0;
              }
            });
    try {
      data.getSequence().setRoundAndStep(2, "Combat Move", germany);
      // no Annexations (rule 5.6)
      PoliticalActionAttachment.getPoliticalActionAttachments(germany).stream()
          .filter(a -> !a.getAnnexes().isEmpty())
          .forEach(
              a ->
                  data.performChange(
                      ChangeFactory.attachmentPropertyChange(a, 0, "attemptsLeftThisTurn")));
      final Territory from = germanNeighbor(data, dolnoslaske);
      create(data, from, germany, "infantry", 1);
      assertThat(ProWarByMove.attack(data, germany, moves)).as("too weak").isFalse();
      create(data, from, germany, "infantry", 12);
      assertThat(ProWarByMove.attack(data, germany, moves)).isTrue();
      // one nation, where most is won for the least
      final List<GamePlayer> enemies =
          data.getPlayerList().getPlayers().stream().filter(germany::isAtWar).toList();
      assertThat(enemies).hasSize(1);
      assertThat(data.getMap().getTerritories())
          .anyMatch(
              t ->
                  data.getMap().getNeighbors(from).contains(t)
                      && t.anyUnitsMatch(Matches.unitIsOwnedBy(germany).and(Matches.unitIsLand())));

      setShortfall(data, "Great_Britain", 0);
      setPus(data, britain, 50);
      create(data, territory(data, "Northern Ireland"), britain, "infantry", 9);
      final IDelegateBridge british = bridge(data, britain, 0);
      remote(british);
      ProWarByMove.attack(data, britain, combatMove(data, british, britain));
      assertThat(britain.isAtWar(player(britain, "Ireland"))).as("10 IPP").isFalse();
    } finally {
      AiRandom.setSource(null);
    }
  }

  /**
   * Milestone 8 step 2: the AI's war plans (data/rules/war_plans.toml): a window around history's
   * round, conditions first, and the strength it needs.
   */
  @Test
  void warPlansKeepToTheirWindowsAndConditions() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer usa = player(germany, "USA");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer ussr = player(germany, "USSR");
    assertThat(ProWarPlans.hasPlan(germany)).isTrue();
    assertThat(ProWarPlans.hasPlan(player(germany, "Siam"))).as("a Minor Power").isFalse();

    // the USA: from December 1941 (round 11), whatever the strength
    final PoliticalActionAttachment usaOnJapan = declaration(data, "USA", "Japan");
    data.getSequence().setRoundAndStep(10, "Combat Move", usa);
    assertThat(ProWarPlans.due(data, usa, usaOnJapan)).isFalse();
    data.getSequence().setRoundAndStep(11, "Combat Move", usa);
    assertThat(ProWarPlans.due(data, usa, usaOnJapan)).isTrue();

    // Great Britain: as soon as Germany has declared war on another nation
    final PoliticalActionAttachment britainOnGermany =
        declaration(data, "Great_Britain", "Germany");
    data.getSequence().setRoundAndStep(3, "Combat Move", britain);
    assertThat(ProWarPlans.due(data, britain, britainOnGermany)).isFalse();
    declare(data, "Germany", "France");
    assertThat(germany.isAtWar(player(germany, "France"))).isTrue();
    assertThat(ProWarPlans.due(data, britain, britainOnGermany)).isTrue();

    // Germany on the USSR: after France's surrender, or from round 14; history's round is 10
    final PoliticalActionAttachment barbarossa = declaration(data, "Germany", "USSR");
    removeUnitsOf(data, ussr);
    // German units at the border, none of the USSR's
    create(data, territory(data, "Moscow"), germany, "infantry", 5);
    data.getSequence().setRoundAndStep(10, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, barbarossa)).as("France fights on").isFalse();
    assertThat(ProWarPlans.wantsWarWith(data, germany, ussr)).isFalse();
    data.getSequence().setRoundAndStep(12, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, barbarossa)).as("France fights on").isFalse();
    data.getSequence().setRoundAndStep(14, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, barbarossa)).as("round 14").isTrue();
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(player(germany, "France")), true, "surrendered"));
    data.getSequence().setRoundAndStep(7, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, barbarossa)).as("before the window").isFalse();
    data.getSequence().setRoundAndStep(9, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, barbarossa)).as("clearly stronger").isTrue();
    // the treaty in its way is ended once the war is due
    assertThat(ProWarPlans.wantsWarWith(data, germany, ussr)).isTrue();

    // badly outmatched: no war, even late
    removeUnitsOf(data, germany);
    create(data, territory(data, "Moscow"), ussr, "infantry", 5);
    data.getSequence().setRoundAndStep(14, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, barbarossa)).isFalse();
  }

  /**
   * Milestone 8 step 6: a nation an AI plays by a war plan, at peace with the player by both plans
   * for the coming rounds, is neither a threat to the player's AI nor an enemy whose land it
   * values; a person may go to war at any time.
   */
  @Test
  void warPlansKeepThePeaceOutOfTheAisThreats() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final GamePlayer france = player(germany, "France");
    data.getSequence().setRoundAndStep(3, "Combat Move", germany);
    assertThat(ProWarPlans.peaceHolds(data, germany, ussr, 1)).isTrue();
    assertThat(ProWarPlans.peaceHolds(data, germany, france, 1)).isTrue();
    ussr.setWhoAmI("Human:" + PlayerTypes.PLAYER_TYPE_HUMAN_LABEL);
    assertThat(ProWarPlans.peaceHolds(data, germany, ussr, 1)).as("a person").isFalse();
    ussr.setWhoAmI("AI:" + PlayerTypes.PRO_AI.getLabel());

    // France goes to war once Germany has declared war on another nation
    data.getSequence().setRoundAndStep(7, "Combat Move", germany);
    declare(data, "Germany", "Poland");
    assertThat(ProWarPlans.peaceHolds(data, germany, france, 1)).isFalse();

    // Barbarossa: after France's surrender, or from round 14
    assertThat(ProWarPlans.peaceHolds(data, germany, ussr, 1)).isTrue();
    data.getSequence().setRoundAndStep(12, "Combat Move", germany);
    assertThat(ProWarPlans.peaceHolds(data, germany, ussr, 1)).isTrue();
    assertThat(ProWarPlans.peaceHolds(data, germany, ussr, 2)).isFalse();
    data.getSequence().setRoundAndStep(13, "Combat Move", germany);
    assertThat(ProWarPlans.peaceHolds(data, germany, ussr, 1)).isFalse();
  }

  /**
   * Milestone 8 step 6, tuning round 4: France falls when Paris is taken (rule 4.11), so its units
   * do not counter-attack Paris; Germany keeps its Blitzkrieg for the turn its two sequences can
   * take Paris, until round 10; and a planned war by move opens at even strength from its round.
   */
  @Test
  void warPlansKeepBlitzkriegForParis() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final GamePlayer italy = player(germany, "Italy");
    final Territory paris = territory(data, "Paris");
    final Territory alsace = territory(data, "Alsace-Lorraine");
    data.getSequence().setRoundAndStep(7, "Combat Move", germany);
    assertThat(ProFall.fallsWith(germany, paris)).as("at peace").isFalse();
    assertThat(ProFall.targets(data, germany)).isEmpty();
    declareWar(data, germany, france);
    assertThat(ProFall.fallsWith(germany, paris)).isTrue();
    assertThat(ProFall.fallsWith(germany, alsace)).isFalse();
    assertThat(ProFall.fallsWith(italy, paris)).as("Italy at peace with France").isFalse();
    assertThat(ProFall.targets(data, germany)).containsExactly(paris);
    assertThat(ProFall.fallingThisTurn(data, germany)).as("no Blitzkrieg this turn").isEmpty();

    // Alsace-Lorraine left empty would pay, but Paris, well held, cannot be reached
    final List<Unit> inAlsace = alsace.getMatches(Matches.unitIsNotInfrastructure());
    alsace.getUnitCollection().removeAll(inAlsace);
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    paris.getUnitCollection().addAll(infantry.create(40, france));
    assertThat(ProFall.reachable(data, germany, paris)).isFalse();
    assertThat(ProAbilities.useAbility(germany, Blitzkrieg.KIND)).as("kept for Paris").isFalse();
    data.getSequence().setRoundAndStep(10, "Combat Move", germany);
    assertThat(ProAbilities.useAbility(germany, Blitzkrieg.KIND)).as("its last round").isTrue();
    data.getSequence().setRoundAndStep(7, "Combat Move", germany);
    paris.getUnitCollection().removeAll(paris.getMatches(Matches.unitIsNotInfrastructure()));
    assertThat(ProFall.reachable(data, germany, paris)).as("through Alsace-Lorraine").isTrue();
    assertThat(ProAbilities.useAbility(germany, Blitzkrieg.KIND)).isTrue();

    // the war on the Low Countries: from round 8 once Germany has Warsaw, or round 9; at even
    // strength
    final GamePlayer belgium = player(germany, "Belgium");
    final PoliticalActionAttachment west =
        PoliticalActionAttachment.getPoliticalActionAttachments(germany).stream()
            .filter(a -> a.getAiWarPlan() != null)
            .filter(a -> ProWarPlans.enemies(data, germany, a).contains(belgium))
            .findFirst()
            .orElseThrow();
    data.getSequence().setRoundAndStep(8, "Combat Move", germany);
    assertThat(ProWarPlans.neededEstimate(data, germany, west)).as("Warsaw not taken").isEmpty();
    data.getSequence().setRoundAndStep(9, "Combat Move", germany);
    assertThat(ProWarPlans.neededEstimate(data, germany, west)).contains(50.0);
    data.getSequence().setRoundAndStep(8, "Combat Move", germany);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Warsaw"), germany));
    assertThat(ProWarPlans.neededEstimate(data, germany, west)).contains(50.0);
  }

  /**
   * Milestone 8 step 6, tuning round 5: while none of Germany's land zones borders Paris, the enemy
   * zone beside it that Germany can best attack is the way in, worth Paris, so that its army masses
   * beside it.
   */
  @Test
  void warPlansMassOnTheWayInToParis() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final Territory paris = territory(data, "Paris");
    final Territory alsace = territory(data, "Alsace-Lorraine");
    final Territory picardy = territory(data, "Picardy");
    final Territory belgium = territory(data, "Belgium");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    data.getSequence().setRoundAndStep(9, "Combat Move", germany);
    assertThat(ProFall.waysIn(data, germany)).as("at peace").isEmpty();
    declareWar(data, germany, france);
    assertThat(ProFall.waysIn(data, germany))
        .as("only Alsace-Lorraine borders Germany")
        .containsOnlyKeys(alsace)
        .containsEntry(alsace, paris);

    // with Belgium taken: Picardy, while France's army holds Alsace-Lorraine
    belgium.getUnitCollection().removeAll(belgium.getMatches(Matches.unitIsNotInfrastructure()));
    data.performChange(ChangeFactory.changeOwner(belgium, germany));
    alsace.getUnitCollection().addAll(infantry.create(30, france));
    belgium.getUnitCollection().addAll(infantry.create(10, germany));
    assertThat(ProFall.waysIn(data, germany))
        .containsOnlyKeys(picardy)
        .containsEntry(picardy, paris);

    // a zone of Germany's beside Paris: no way in needed
    data.performChange(ChangeFactory.changeOwner(picardy, germany));
    assertThat(ProFall.waysIn(data, germany)).isEmpty();
  }

  /**
   * Milestone 8 step 6: the AI gathers its land units on the targets of a planned war from two
   * rounds before the war's window, once its conditions hold, until the war is on.
   */
  @Test
  void warPlansGatherOnTheirTargetsBeforehand() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer japan = player(germany, "Japan");
    final Territory warsaw = territory(data, "Warsaw");
    final Territory paris = territory(data, "Paris");

    // Japan on China: history's round 3, from round 1; by Beiping, next to Japan's Rehe
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    assertThat(ProWarPlans.gatherTargets(data, japan))
        .contains(
            territory(data, "Beiping"), territory(data, "Nanking"), territory(data, "Shantung"));

    // Germany on Poland: history's round 7 and not before, however strong; gathering from round 5
    data.getSequence().setRoundAndStep(4, "Combat Move", germany);
    assertThat(ProWarPlans.gatherTargets(data, germany)).isEmpty();
    data.getSequence().setRoundAndStep(5, "Combat Move", germany);
    assertThat(ProWarPlans.gatherTargets(data, germany)).containsExactly(warsaw);
    final PoliticalActionAttachment poland = declaration(data, "Germany", "Poland");
    data.getSequence().setRoundAndStep(6, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, poland)).isFalse();
    data.getSequence().setRoundAndStep(7, "Combat Move", germany);
    assertThat(ProWarPlans.due(data, germany, poland)).isTrue();

    // the West waits for Warsaw, or round 9: gathering from round 7
    data.getSequence().setRoundAndStep(6, "Combat Move", germany);
    assertThat(ProWarPlans.gatherTargets(data, germany)).doesNotContain(paris);
    data.getSequence().setRoundAndStep(7, "Combat Move", germany);
    assertThat(ProWarPlans.gatherTargets(data, germany)).contains(paris);

    // once at war, the targets are an enemy's: no more gathering
    declare(data, "Germany", "Poland");
    assertThat(ProWarPlans.gatherTargets(data, germany)).doesNotContain(warsaw);
  }

  /**
   * Milestone 8 step 5: the AI beside people. It makes no weakening attacks for a person or a
   * passive player to follow up; a person's units count as defenders of its zones only when every
   * player at war with it moves before that person's next turn; the Commonwealth's units are moved
   * by Great Britain.
   */
  @Test
  void aiCountsOnPeopleOnlyWhereSure() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer fec = player(germany, "FEC");
    final GamePlayer france = player(germany, "France");
    final GamePlayer usa = player(germany, "USA");
    assertThat(ProUtils.mover(fec)).as("the Commonwealth's").isEqualTo(britain);
    assertThat(ProUtils.mover(france)).isEqualTo(france);
    britain.setWhoAmI("AI:" + PlayerTypes.PRO_AI.getLabel());
    france.setWhoAmI("Human:" + PlayerTypes.PLAYER_TYPE_HUMAN_LABEL);
    usa.setWhoAmI("AI:" + PlayerTypes.DOES_NOTHING_PLAYER_LABEL);
    assertThat(ProUtils.isHuman(france)).isTrue();
    assertThat(ProUtils.isHuman(usa)).isFalse();
    // no weakening attacks for a person or a passive player to follow up
    assertThat(ProUtils.movesAsAi(britain)).isTrue();
    assertThat(ProUtils.movesAsAi(france)).isFalse();
    assertThat(ProUtils.movesAsAi(usa)).isFalse();
    assertThat(ProUtils.movesAsAi(ProUtils.mover(fec))).isTrue();

    // a person's units defend Britain's zones only if every enemy of Britain moves before them
    data.getSequence().setRoundAndStep(1, "Combat Move", britain);
    final List<GamePlayer> order = ProUtils.getOtherPlayersInTurnOrder(britain);
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final Unit french = infantry.create(1, france).get(0);
    final Unit british = infantry.create(1, britain).get(0);
    final Unit american = infantry.create(1, usa).get(0);
    final Unit commonwealth = infantry.create(1, fec).get(0);
    assertThat(ProUtils.unitStaysToDefend(britain).test(french)).as("no enemy").isTrue();
    declareWar(data, germany, britain);
    assertThat(ProUtils.unitStaysToDefend(britain).test(french))
        .isEqualTo(ProUtils.isPlayersTurnFirst(order, germany, france));
    final GamePlayer later =
        order.subList(order.indexOf(france) + 1, order.size()).stream()
            .filter(p -> !p.isAllied(britain) && PlayerAttachment.get(p) != null)
            .filter(p -> PlayerAttachment.get(p).isMajorPower())
            .findFirst()
            .orElseThrow();
    declareWar(data, later, britain);
    final Predicate<Unit> stays = ProUtils.unitStaysToDefend(britain);
    assertThat(stays.test(french)).as(later + " moves after France").isFalse();
    assertThat(stays.test(british)).isTrue();
    assertThat(stays.test(commonwealth)).isTrue();
    assertThat(stays.test(american)).as("a passive player's stay").isTrue();
  }

  /**
   * Milestone 8 step 4: a purchase profile counts only the attacks of the players that threaten it
   * (ProOtherMoveOptions.retainOnly): other players' units leave the largest attacks, and
   * territories only they could attack leave the estimate.
   */
  @Test
  void enemyAttacksKeepOnlyThreats() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer poland = player(germany, "Poland");
    final GamePlayer france = player(germany, "France");
    final List<Territory> land =
        data.getMap().getTerritoriesOwnedBy(germany).stream()
            .filter(t -> !t.isWater())
            .limit(2)
            .toList();
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final ProData proData = new ProData();
    // Poland may attack the first territory, with France's ships bombarding; France the second
    final ProTerritory fromPoland = new ProTerritory(land.get(0), proData);
    fromPoland.getMaxUnits().addAll(infantry.create(2, poland));
    fromPoland.getMaxBombardUnits().addAll(infantry.create(1, france));
    final ProTerritory fromFrance = new ProTerritory(land.get(1), proData);
    fromFrance.getMaxUnits().addAll(infantry.create(1, france));
    final ProOtherMoveOptions attacks =
        new ProOtherMoveOptions(
            List.of(Map.of(land.get(0), fromPoland), Map.of(land.get(1), fromFrance)),
            germany,
            true);
    assertThat(attacks.getMax(land.get(1))).isNotNull();

    attacks.retainOnly(u -> u.getOwner().equals(poland));
    assertThat(attacks.getMax(land.get(0)).getMaxUnits()).hasSize(2);
    assertThat(attacks.getMax(land.get(0)).getMaxBombardUnits()).isEmpty();
    assertThat(attacks.getMax(land.get(1))).isNull();
    assertThat(attacks.getAll(land.get(1))).isEmpty();
  }

  /**
   * Milestone 8 step 4: a nation's purchase profile (data/rules/purchases.toml). Its peace shares
   * until it is at war with anyone, then its war shares; each turn's budget leans towards the kind
   * its forces are short of; what a purchase buys; who threatens it (at war, a person, or a planned
   * war within two rounds); the technologies it rolls for first; where a border defense pays.
   */
  @Test
  void purchaseProfilesSteerSharesThreatsAndResearch() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    Assumptions.assumeTrue(ProPurchaseProfile.inUse(germany), "the full map only");
    final GamePlayer poland = player(germany, "Poland");
    final GamePlayer france = player(germany, "France");
    assertThat(ProPurchaseProfile.inUse(poland)).isFalse();
    assertThat(ProPurchaseProfile.shares(poland)).isEmpty();

    final var land = ProPurchaseProfile.Kind.LAND;
    final var air = ProPurchaseProfile.Kind.AIR;
    final var naval = ProPurchaseProfile.Kind.NAVAL;
    assertThat(ProPurchaseProfile.shares(germany).orElseThrow())
        .as("at peace")
        .containsEntry(land, .55)
        .containsEntry(air, .30)
        .containsEntry(naval, .15);

    // what a purchase buys
    final Function<String, ProPurchaseProfile.Kind> kind =
        name -> ProPurchaseProfile.kind(data.getUnitTypeList().getUnitTypeOrThrow(name));
    assertThat(kind.apply("infantry")).isEqualTo(land);
    assertThat(kind.apply("fighter")).isEqualTo(air);
    assertThat(kind.apply("destroyer")).isEqualTo(naval);
    assertThat(kind.apply("advance_battleship_queue2")).as("a stage payment").isEqualTo(naval);
    assertThat(kind.apply("upgrade_motorized")).as("an upgrade").isEqualTo(land);
    assertThat(kind.apply("fortification")).isEqualTo(ProPurchaseProfile.Kind.FACILITY);
    final List<Unit> army = new ArrayList<>();
    army.addAll(data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(2, germany));
    army.addAll(data.getUnitTypeList().getUnitTypeOrThrow("fighter").create(1, germany));
    assertThat(ProPurchaseProfile.force(germany, army))
        .containsEntry(land, 6.0)
        .containsEntry(air, 10.0)
        .containsEntry(naval, 0.0);

    // the budget leans towards what the forces are short of, at most double, at least half
    final Map<ProPurchaseProfile.Kind, Double> shares = Map.of(land, .6, air, .3, naval, .1);
    final Map<ProPurchaseProfile.Kind, Double> even =
        ProPurchaseProfile.budget(shares, Map.of(land, 60.0, air, 30.0, naval, 10.0));
    assertThat(even.get(land)).isCloseTo(.6, within(1e-9));
    assertThat(even.get(naval)).isCloseTo(.1, within(1e-9));
    final Map<ProPurchaseProfile.Kind, Double> landOnly =
        ProPurchaseProfile.budget(shares, Map.of(land, 100.0, air, 0.0, naval, 0.0));
    // land .6 x .6, air .3 x 2, naval .1 x 2, over their sum 1.16
    assertThat(landOnly.get(land)).isCloseTo(.36 / 1.16, within(1e-9));
    assertThat(landOnly.get(air)).isCloseTo(.6 / 1.16, within(1e-9));
    assertThat(landOnly.values().stream().mapToDouble(Double::doubleValue).sum())
        .isCloseTo(1, within(1e-9));
    assertThat(ProPurchaseProfile.budget(Map.of(land, 1.0, air, 0.0, naval, 0.0), Map.of()))
        .containsEntry(land, 1.0)
        .containsEntry(naval, 0.0);

    // threats: none at peace early; Poland once Germany's war on it is two rounds off; a person
    assertThat(ProPurchaseProfile.threatens(data, germany, poland)).isFalse();
    assertThat(ProPurchaseProfile.threatens(data, germany, france)).isFalse();
    data.getSequence().setRoundAndStep(4, "Purchase", germany);
    assertThat(ProPurchaseProfile.threatens(data, germany, poland))
        .as("Germany's war on Poland comes from round 7")
        .isFalse();
    data.getSequence().setRoundAndStep(5, "Purchase", germany);
    assertThat(ProPurchaseProfile.threatens(data, germany, poland))
        .as("Germany's war on Poland may come from round 7")
        .isTrue();
    assertThat(ProPurchaseProfile.threatens(data, poland, germany)).isTrue();
    assertThat(ProPurchaseProfile.threatens(data, germany, france)).isFalse();
    final Territory paris = territory(data, "Paris");
    final List<Unit> french = paris.getUnitCollection().getMatches(Matches.unitIsOwnedBy(france));
    assertThat(ProPurchaseProfile.threatening(data, germany, french)).isEmpty();
    france.setWhoAmI("Human:Human");
    assertThat(ProPurchaseProfile.threatens(data, germany, france)).as("a person").isTrue();
    assertThat(ProPurchaseProfile.threatening(data, germany, french)).hasSameSizeAs(french);
    france.setWhoAmI("AI:Hard (AI)");
    declareWar(data, germany, france);
    assertThat(ProPurchaseProfile.threatens(data, germany, france)).isTrue();
    assertThat(ProPurchaseProfile.shares(germany).orElseThrow())
        .as("at war")
        .containsEntry(land, .60)
        .containsEntry(naval, .10);

    // research: the profile's list first, in its order
    assertThat(ProPurchaseProfile.research(germany)).startsWith("Heavy Armor");
    assertThat(ProPurchaseProfile.research(player(germany, "FEC"))).isEmpty();
    final var rolls = ProStagedTechUtils.choose(data, germany, Set.of());
    assertThat(rolls).isNotEmpty();
    assertThat(rolls.get(0).getName()).isEqualTo("Heavy Armor");
    assertThat(ProStagedTechUtils.choose(data, germany, Set.of("Heavy Armor")))
        .extracting(TechnologyFrontier::getName)
        .doesNotContain("Heavy Armor");

    // a fortification faces a threatening neighbour, in the zone most worth it
    final UnitType fortification = data.getUnitTypeList().getUnitTypeOrThrow("fortification");
    final List<Territory> german = data.getMap().getTerritoriesOwnedBy(germany);
    final Predicate<Territory> frenchLand = t -> !t.isWater() && t.isOwnedBy(france);
    final Territory site =
        ProPurchaseProfile.borderDefenseSite(
                fortification,
                german,
                frenchLand,
                t -> true,
                t -> TerritoryAttachment.get(t).map(TerritoryAttachment::getProduction).orElse(0))
            .orElseThrow();
    assertThat(site.isOwnedBy(germany)).isTrue();
    assertThat(data.getMap().getNeighbors(site).stream().anyMatch(frenchLand)).isTrue();
    assertThat(
            ProPurchaseProfile.borderDefenseSite(
                fortification, german, frenchLand, t -> false, t -> 1))
        .as("not threatened")
        .isEmpty();
    assertThat(
            ProPurchaseProfile.borderDefenseSite(
                fortification, german, t -> false, t -> true, t -> 1))
        .as("no threatening neighbour")
        .isEmpty();
    final UnitType coastal = data.getUnitTypeList().getUnitTypeOrThrow("coastal_artillery");
    final Territory coast =
        ProPurchaseProfile.borderDefenseSite(coastal, german, Territory::isWater, t -> true, t -> 1)
            .orElseThrow();
    assertThat(data.getMap().getNeighbors(coast).stream().anyMatch(Territory::isWater)).isTrue();
  }

  /**
   * Milestone 8 step 3: what the AI values for winning: a victory point worth more as the game end
   * nears, its war plan's targets once the war is due, the zones around an enemy city before the
   * city, and the Game End Capitals by who leads.
   */
  @Test
  void warAimsValueVictoryPointsTargetsAndSurrounding() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final Territory moscow = territory(data, "Moscow");
    assertThat(ProWarAims.inUse(data)).isTrue();

    // a victory point: modest until four rounds before the first game end roll (round 17)
    data.getSequence().setRoundAndStep(13, "Combat Move", germany);
    assertThat(ProWarAims.vpWorth(data)).isEqualTo(ProWarAims.VP_EARLY);
    data.getSequence().setRoundAndStep(15, "Combat Move", germany);
    assertThat(ProWarAims.vpWorth(data)).isEqualTo((ProWarAims.VP_EARLY + ProWarAims.VP_LATE) / 2);
    data.getSequence().setRoundAndStep(19, "Combat Move", germany);
    assertThat(ProWarAims.vpWorth(data)).isEqualTo(ProWarAims.VP_LATE);

    // Moscow: a victory city, and a target of Germany's war on the USSR once that is due
    data.getSequence().setRoundAndStep(2, "Combat Move", germany);
    final double before = ProWarAims.value(data, germany, moscow);
    assertThat(before).isGreaterThanOrEqualTo(ProWarAims.VP_EARLY);
    assertThat(ProWarPlans.targets(data, germany)).doesNotContain(moscow);
    data.performChange(
        ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(france), true, "surrendered"));
    data.getSequence().setRoundAndStep(9, "Combat Move", germany);
    assertThat(ProWarPlans.targets(data, germany)).contains(moscow);
    assertThat(ProWarAims.value(data, germany, moscow) - before)
        .isCloseTo(ProWarAims.TARGET, within(1e-9));

    // Paris: the zones around it are worth a share of it while it is not surrounded, more as
    // fewer are left to take; it is stormed only with good odds until then, unless the war plan
    // targets it (milestone 8 step 6: Germany's, not Italy's)
    final GameData war = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany2 = war.getPlayerList().getPlayerId("Germany");
    final Territory paris2 = territory(war, "Paris");
    final Territory picardy2 = territory(war, "Picardy");
    war.getSequence().setRoundAndStep(3, "Combat Move", germany2);
    assertThat(ProWarAims.surroundValue(war, germany2, picardy2)).as("not at war").isZero();
    assertThat(ProWarAims.waitsToSurround(germany2, paris2)).isFalse();
    declare(war, "Germany", "France");
    assertThat(ProWarPlans.targets(war, germany2)).contains(paris2);
    assertThat(ProWarAims.waitsToSurround(germany2, paris2)).isFalse();
    final GamePlayer italy2 = war.getPlayerList().getPlayerId("Italy");
    declare(war, "Italy", "France");
    assertThat(ProWarPlans.targets(war, italy2)).doesNotContain(paris2);
    assertThat(ProWarAims.waitsToSurround(italy2, paris2)).isTrue();
    final List<Territory> around =
        new ArrayList<>(war.getMap().getNeighbors(paris2, Matches.territoryIsLand()));
    assertThat(around).contains(picardy2);
    final double share = ProWarAims.surroundValue(war, germany2, picardy2);
    assertThat(share).isPositive();
    final Territory other = around.stream().filter(t -> !t.equals(picardy2)).findFirst().get();
    war.performChange(ChangeFactory.changeOwner(other, germany2));
    assertThat(ProWarAims.surroundValue(war, germany2, picardy2))
        .isCloseTo(share * around.size() / (around.size() - 1), within(1e-9));
    for (final Territory t : around) {
      war.performChange(ChangeFactory.changeOwner(t, germany2));
    }
    war.performChange(ChangeFactory.removeUnits(paris2, new ArrayList<>(paris2.getUnits())));
    assertThat(ProWarAims.waitsToSurround(italy2, paris2)).as("surrounded").isFalse();
    assertThat(ProWarAims.surroundValue(war, germany2, picardy2)).as("German now").isZero();

    // the Game End Capitals: worth a point to take while leading, to hold while trailing
    final int lead = ProWarAims.lead(war, germany2);
    final Map<String, Integer> points = VictoryPoints.byAlliance(war);
    assertThat(points).containsKeys("Axis", "Allies");
    final int axis = points.get("Axis");
    final int best =
        points.entrySet().stream()
            .filter(e -> !e.getKey().equals("Axis"))
            .mapToInt(Map.Entry::getValue)
            .max()
            .orElse(0);
    assertThat(lead).isEqualTo(Integer.compare(axis, best));
  }

  /** Milestone 8 step 2: a planned war on a Minor Power is opened by moving in, in its window. */
  @Test
  void warPlansOpenWarsOnMinorPowersByMovingIn() {
    final GameData data = warByMoveData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer poland = player(germany, "Poland");
    for (final Territory t : data.getMap().getTerritories()) {
      data.performChange(
          ChangeFactory.removeUnits(
              t, t.getMatches(Matches.unitIsOwnedBy(germany).and(Matches.unitIsLand()))));
    }
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    AiRandom.setSource(
        () ->
            new Random() {
              @Override
              public double nextDouble() {
                return 0;
              }
            });
    try {
      PoliticalActionAttachment.getPoliticalActionAttachments(germany).stream()
          .filter(a -> !a.getAnnexes().isEmpty())
          .forEach(
              a ->
                  data.performChange(
                      ChangeFactory.attachmentPropertyChange(a, 0, "attemptsLeftThisTurn")));
      final Territory from = germanNeighbor(data, territory(data, "Dolnoslaske"));
      create(data, from, germany, "infantry", 12);
      data.getSequence().setRoundAndStep(4, "Combat Move", germany);
      assertThat(ProWarByMove.attack(data, germany, moves)).as("before its window").isFalse();
      data.getSequence().setRoundAndStep(7, "Combat Move", germany);
      assertThat(ProWarByMove.attack(data, germany, moves)).isTrue();
      assertThat(
              data.getPlayerList().getPlayers().stream()
                  .filter(p -> !p.equals(germany) && germany.isAtWar(p))
                  .toList())
          .as("only the war its plan has due")
          .containsExactly(poland);
    } finally {
      AiRandom.setSource(null);
    }
  }

  /**
   * Milestone 8 step 6: a planned war may open by a landing, where no land unit is next to the
   * nation: Japan's war on China (once the Hopeh warlord has joined the Dadao Government, Japan's
   * land zones border none of China's), from Korea by its transports beside China's coast.
   */
  @Test
  void warPlansOpenByLanding() {
    final GameData data = warByMoveData();
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer kmt = player(japan, "KMT");
    for (final Territory t : data.getMap().getTerritories()) {
      data.performChange(
          ChangeFactory.removeUnits(
              t,
              t.getMatches(
                  Matches.unitIsOwnedBy(japan)
                      .and(Matches.unitIsLand())
                      .and(Matches.unitIsNotInfrastructure()))));
    }
    final IDelegateBridge bridge = bridge(data, japan, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, japan);
    PoliticalActionAttachment.getPoliticalActionAttachments(japan).stream()
        .filter(a -> !a.getAnnexes().isEmpty())
        .forEach(
            a ->
                data.performChange(
                    ChangeFactory.attachmentPropertyChange(a, 0, "attemptsLeftThisTurn")));
    // Korea borders no Chinese land zone, only the sea beside Shantung and Nanking
    final Territory korea = territory(data, "Korea");
    create(data, korea, japan, "infantry", 8);
    data.getSequence().setRoundAndStep(3, "Combat Move", japan);
    assertThat(ProWarByMove.attack(data, japan, moves)).isTrue();
    assertThat(japan.isAtWar(kmt)).isTrue();
    assertThat(
            data.getMap().getTerritories().stream()
                .filter(t -> !t.isWater() && t.anyUnitsMatch(Matches.unitIsOwnedBy(japan)))
                .filter(t -> OriginalOwnerTracker.getOriginalOwner(t).orElse(null) == kmt)
                .toList())
        .as("landed in a KMT zone")
        .isNotEmpty();
    assertThat(korea.getMatches(Matches.unitIsOwnedBy(japan).and(Matches.unitIsLand())))
        .as("only the units it needed")
        .isNotEmpty();
  }

  /**
   * Rule 5.1: declarations at any time wait for a safe point, and the Attacking player and its
   * Alliance may declare war first.
   */
  @Test
  void declarationsAtAnyTimeComeAtSafePoints() {
    for (final boolean germanyFirst : List.of(false, true)) {
      final GameData data = declarationsData();
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer ussr = player(germany, "USSR");
      setShortfall(data, "USSR", 0);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      final Player remote = remote(bridge);
      final List<String> asked = new ArrayList<>();
      answerDeclarations(
          remote,
          (question, options) -> {
            asked.add(question);
            return germanyFirst ? optionStarting(options, "Germany: war on USSR") : -1;
          });
      final MoveDelegate moves = combatMove(data, bridge, germany);
      final DiplomacyDelegate diplomacy =
          (DiplomacyDelegate) data.getDelegate(Declarations.DELEGATE_NAME);
      diplomacy.setDelegateBridgeAndPlayer(bridge(data, ussr, 0));
      assertThat(diplomacy.requestWar(player(germany, "Great_Britain"), "nothing")).isNotNull();
      assertThat(diplomacy.requestWar(ussr, "politicalActionAttachment_USSR_DeclareWar_Germany"))
          .isNull();
      assertThat(ussr.isAtWar(germany)).as("not before a safe point").isFalse();

      final Territory berlin = territory(data, "Berlin");
      final List<Unit> infantry = create(data, berlin, germany, "infantry", 1);
      final Territory to =
          data.getMap().getNeighbors(berlin, Matches.isTerritoryOwnedBy(germany)).iterator().next();
      assertThat(moves.performMove(new MoveDescription(infantry, new Route(berlin, to)))).isEmpty();
      assertThat(ussr.isAtWar(germany)).isTrue();
      assertThat(asked).first().asString().contains("USSR intends to declare war on Germany");
      assertThat(PlayerAttachment.get(germany).getDeclaredWarOn().contains(ussr))
          .isEqualTo(germanyFirst);
      assertThat(PlayerAttachment.get(ussr).getDeclaredWarOn().contains(germany))
          .isEqualTo(!germanyFirst);
    }
  }

  /**
   * Rule 9.1: ships meet a nation of another Alliance at peace only in combat movement; it may then
   * declare war, and the ships stop there.
   */
  @Test
  void shipsMeetingANationAtPeaceMayStartAWar() {
    final GameData data = declarationsData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    declare(data, "Germany", "France");
    setShortfall(data, "Great_Britain", 0);
    final Territory a16 = emptySea(data, "A16");
    final Territory a20 = emptySea(data, "A20");
    final Territory a21 = emptySea(data, "A21");
    final List<Unit> german = create(data, a16, germany, "destroyer", 1);
    final List<Unit> british = create(data, a20, britain, "destroyer", 1);
    final MoveDescription through = new MoveDescription(german, new Route(a16, a20, a21));
    assertThat(new MoveValidator(data, true).validateMove(through, germany).getError())
        .contains("only in Combat Movement");
    data.performChange(ChangeFactory.removeUnits(a20, british));
    create(data, a20, player(germany, "Netherlands"), "destroyer", 1);
    assertThat(new MoveValidator(data, true).validateMove(through, germany).isMoveValid())
        .as("a neutral is in no Alliance")
        .isTrue();
    data.performChange(ChangeFactory.removeUnits(a20, List.copyOf(a20.getUnits())));
    data.performChange(ChangeFactory.addUnits(a20, british));

    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    final List<String> asked = new ArrayList<>();
    answerDeclarations(
        remote,
        (question, options) -> {
          asked.add(question);
          return question.startsWith("Germany's units enter") ? 0 : -1;
        });
    final MoveDelegate moves = combatMove(data, bridge, germany);
    assertThat(moves.performMove(through)).isEmpty();
    assertThat(asked).hasSize(2);
    assertThat(asked.get(0)).startsWith("Your units enter A20");
    assertThat(britain.isAtWar(germany)).isTrue();
    assertThat(a20.getUnits()).as("they stop where they meet the new enemy").containsAll(german);
    assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(a20))
        .singleElement()
        .satisfies(b -> assertThat(b.getDefendingUnits()).containsAll(british));
    assertThat(moves.undoMove(0)).isNotNull();
  }

  /**
   * Rule 0.3: units of a new enemy join the defence where the Attacker has moved in, but in the
   * Combat Phase only those of an Alliance already defending there.
   */
  @Test
  void newEnemiesJoinTheDefenceBeforeTheBattles() {
    for (final boolean combatPhase : List.of(false, true)) {
      final GameData data = declarationsData();
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer ussr = player(germany, "USSR");
      declare(data, "Germany", "France");
      setShortfall(data, "USSR", 0);
      final Territory a16 = emptySea(data, "A16");
      final Territory a20 = emptySea(data, "A20");
      create(data, a16, germany, "destroyer", 3);
      create(data, a20, player(germany, "France"), "destroyer", 1);
      final List<Unit> soviet = create(data, a20, ussr, "destroyer", 1);
      final IDelegateBridge bridge = bridge(data, germany, 0);
      remote(bridge);
      final MoveDelegate moves = combatMove(data, bridge, germany);
      assertThat(moves.performMove(new MoveDescription(a16.getUnits(), new Route(a16, a20))))
          .isEmpty();
      assertThat(ussr.isAtWar(germany)).isFalse();
      if (combatPhase) {
        moves.end();
        data.getSequence().setRoundAndStep(1, "Combat", germany);
      }
      final DiplomacyDelegate diplomacy =
          (DiplomacyDelegate) data.getDelegate(Declarations.DELEGATE_NAME);
      diplomacy.setDelegateBridgeAndPlayer(bridge(data, ussr, 0));
      diplomacy.requestWar(ussr, "politicalActionAttachment_USSR_DeclareWar_Germany");
      Declarations.atSafePoint(bridge);
      assertThat(ussr.isAtWar(germany)).isTrue();
      assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(a20))
          .singleElement()
          .satisfies(
              b -> assertThat(b.getDefendingUnits().containsAll(soviet)).isEqualTo(!combatPhase));
    }
  }

  /** Rule 0.3: units in an Aligned land zone under attack may join in by declaring war. */
  @Test
  void bystandersMayDeclareWarToDefend() {
    final GameData data = declarationsData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer france = player(germany, "France");
    declare(data, "Italy", "British_Commonwealth");
    declare(data, "Italy", "France");
    declare(data, "Germany", "France");
    final Territory picardy = territory(data, "Picardy");
    final Territory normandy = territory(data, "Normandy");
    for (final Territory t : List.of(picardy, normandy)) {
      data.performChange(
          ChangeFactory.removeUnits(t, t.getMatches(Matches.unitIsNotInfrastructure())));
    }
    data.performChange(ChangeFactory.changeOwner(picardy, germany));
    final List<Unit> attackers = create(data, picardy, germany, "infantry", 3);
    final List<Unit> guests = create(data, normandy, britain, "infantry", 2);
    create(data, normandy, france, "infantry", 1);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    answerDeclarations(
        remote, (question, options) -> question.startsWith("Germany's units enter") ? 0 : -1);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    assertThat(moves.performMove(new MoveDescription(attackers, new Route(picardy, normandy))))
        .isEmpty();
    assertThat(britain.isAtWar(germany)).isTrue();
    assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(normandy))
        .singleElement()
        .satisfies(b -> assertThat(b.getDefendingUnits()).containsAll(guests));
  }

  /** The AI declares war where it is met only on a nation already at war with its friends. */
  @Test
  void aiDeclaresWarWhereItIsStrongEnough() {
    final GameData data = declarationsData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final Territory a20 = emptySea(data, "A20");
    create(data, a20, britain, "destroyer", 3);
    final List<Unit> one = germanyFleet(data, germany, "destroyer", 1);
    final List<Unit> many = germanyFleet(data, germany, "battleship", 6);
    assertThat(ProDeclarations.shouldDeclare(data, britain, a20, one)).as("no war yet").isFalse();
    declare(data, "Italy", "France");
    declare(data, "Italy", "British_Commonwealth");
    declare(data, "Germany", "France");
    assertThat(britain.isAllied(player(germany, "France"))).isTrue();
    assertThat(ProDeclarations.shouldDeclare(data, britain, a20, one)).isTrue();
    assertThat(ProDeclarations.shouldDeclare(data, britain, a20, many)).isFalse();
  }

  private static List<Unit> germanyFleet(
      final GameData data, final GamePlayer germany, final String type, final int count) {
    return new ArrayList<>(data.getUnitTypeList().getUnitTypeOrThrow(type).create(count, germany));
  }

  /**
   * Rule 4.5: a nation a Major Power attacks comes under the Control of a Major Power of another
   * Alliance at the end of the Attacker's Combat Phase; until then that Major Power decides for it.
   */
  @Test
  void attackedMinorPowersComeUnderControl() {
    final GameData data = controlData();
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer greece = player(britain, "Greece");
    final GamePlayer italy = player(britain, "Italy");
    // "Great Britain attacks Greece. After the British Combat Phase, Greece becomes controlled by
    // Italy, as it is the closest Axis Major Power."
    relate(data, britain, greece, "War");
    data.getSequence().setRoundAndStep(1, "Combat", britain);
    assertThat(Control.controller(data, greece)).isEmpty();
    assertThat(Control.decider(data, greece)).isEqualTo(italy);
    assertThat(Control.decider(data, player(britain, "Turkey")))
        .as("not at war")
        .isNotEqualTo(italy);
    Control.assign(bridge(data, britain, 0));
    assertThat(Control.controller(data, greece)).contains(italy);
    assertThat(data.getRelationshipTracker().getRelationshipType(greece, italy).getName())
        .isEqualTo("Control");
    assertThat(Control.decider(data, greece)).isEqualTo(italy);
    // "Once a nation is controlled, attacks by Major Powers do not change Control"
    final GamePlayer germany = player(britain, "Germany");
    relate(data, germany, greece, "War");
    data.getSequence().setRoundAndStep(1, "Combat", germany);
    Control.assign(bridge(data, germany, 0));
    assertThat(Control.controller(data, greece)).contains(italy);

    // the Axis and Comintern: "Americas (USA), All others (GB)"
    final GamePlayer ussr = player(britain, "USSR");
    relate(data, germany, player(britain, "Poland"), "War");
    relate(data, germany, player(britain, "Brazil"), "War");
    relate(data, ussr, player(britain, "Finland"), "War");
    Control.assign(bridge(data, germany, 0));
    Control.assign(bridge(data, ussr, 0));
    assertThat(Control.controller(data, player(britain, "Poland"))).contains(britain);
    assertThat(Control.controller(data, player(britain, "Brazil")))
        .contains(player(britain, "USA"));
    assertThat(Control.controller(data, player(britain, "Finland"))).contains(britain);

    // the closest Axis Major Power that has not surrendered
    final GamePlayer norway = player(britain, "Norway");
    assertThat(Control.toGainControl(data, norway, britain)).contains(germany);
    assertThat(Control.toGainControl(data, greece, britain)).contains(italy);
    relate(data, britain, italy, "War");
    data.performChange(ChangeFactory.changeOwner(territory(data, "Rome"), britain));
    assertThat(Control.toGainControl(data, greece, britain))
        .as("Italy has surrendered, Germany is at war with Greece")
        .contains(player(britain, "Japan"));
    // only Major Powers' attacks
    assertThat(Control.toGainControl(data, norway, player(britain, "Siam"))).isEmpty();
  }

  /**
   * Rule 4.5: the controller plays the nation's steps in its own Player Turn, decides for it, flies
   * over it and traces Supply Paths through it.
   */
  @Test
  void controllersPlayTheirMinorPowers() {
    final GameData data = controlData();
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany = player(britain, "Germany");
    final GamePlayer poland = player(britain, "Poland");
    final GameStep british = step(data, "greatBritainPolandCombatMove");
    final GameStep german = step(data, "germanyPolandCombatMove");
    assertThat(british.getPlayerId()).isEqualTo(poland);
    assertThat(Control.skips(data, british)).isTrue();
    assertThat(Control.skips(data, step(data, "greatBritainCombatMove"))).isFalse();

    final Territory konigsberg = territory(data, "Königsberg");
    final Territory bohemia = territory(data, "Bohemia");
    for (final Territory t : List.of(konigsberg, bohemia)) {
      data.performChange(ChangeFactory.changeOwner(t, britain));
      data.performChange(ChangeFactory.removeUnits(t, List.copyOf(t.getUnits())));
    }
    final List<Unit> fighter = create(data, konigsberg, britain, "fighter", 1);
    final MoveDescription over =
        new MoveDescription(
            fighter,
            new Route(
                konigsberg,
                territory(data, "West Poland"),
                territory(data, "Dolnoslaske"),
                bohemia));
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    assertThat(new MoveValidator(data, true).validateMove(over, britain).isMoveValid()).isFalse();
    assertThat(SupplyPaths.friendly(data, poland, britain)).isFalse();
    final LocalPlayers local = new LocalPlayers(Set.of(human(britain)));
    assertThat(local.playing(poland)).isFalse();

    relate(data, germany, poland, "War");
    data.getSequence().setRoundAndStep(1, "Combat", germany);
    assertThat(local.playing(poland)).as("Great Britain will gain Control").isTrue();
    Control.assign(bridge(data, germany, 0));
    assertThat(Control.skips(data, british)).isFalse();
    assertThat(Control.skips(data, german)).isTrue();
    assertThat(Control.actingFor(data, poland)).isEqualTo(britain);
    assertThat(Control.actingFor(data, germany)).isEqualTo(germany);
    assertThat(local.playing(poland)).isTrue();
    assertThat(SupplyPaths.friendly(data, poland, britain)).isTrue();
    data.getSequence().setRoundAndStep(1, "Non Combat Move", britain);
    assertThat(new MoveValidator(data, true).validateMove(over, britain).getError()).isNull();
  }

  /**
   * Rules 4.5, 4.6: a controlled nation at war with the same Major Power as its controller Aligns
   * at once (not Turkey); Poland Aligns with Great Britain once it is at war, unless controlled. An
   * Aligned nation's land zones and units become the Major Power's.
   */
  @Test
  void minorPowersAlignAtWar() {
    final GameData data = alignData();
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer italy = player(britain, "Italy");
    final GamePlayer greece = player(britain, "Greece");
    final GamePlayer turkey = player(britain, "Turkey");
    final IDelegateBridge bridge = bridge(data, britain, 0);
    remote(bridge);
    // "Had British Commonwealth and Italy been at war, Greece would have immediately Aligned with
    // Italy."
    relate(data, britain, italy, "War");
    relate(data, britain, greece, "War");
    relate(data, britain, turkey, "War");
    data.getSequence().setRoundAndStep(1, "Combat", britain);
    final List<Unit> greek = new ArrayList<>(territory(data, "Thessaly").getUnits());
    assertThat(greek).isNotEmpty();
    Control.assign(bridge);
    final GamePlayer turkeysController = Control.controller(data, turkey).orElseThrow();
    relate(data, britain, turkeysController, "War");
    Alignment.update(bridge);
    assertThat(MinorAlignments.incorporated(data, greece)).isTrue();
    assertThat(territory(data, "Thessaly").getOwner()).isEqualTo(italy);
    assertThat(greek).allMatch(u -> u.isOwnedBy(italy));
    assertThat(greece.isAllied(italy)).isTrue();
    assertThat(Control.controller(data, greece)).isEmpty();
    assertThat(OriginalOwnerTracker.getOriginalOwner(territory(data, "Thessaly"))).contains(greece);
    assertThat(MinorAlignments.incorporated(data, turkey)).as("Turkey never Aligns").isFalse();
    assertThat(Control.controller(data, turkey)).contains(turkeysController);

    // Poland, not controlled: as soon as Great Britain is at war with a Major Power
    final GameData other = alignData();
    final GamePlayer britain2 = other.getPlayerList().getPlayerId("Great_Britain");
    final IDelegateBridge bridge2 = bridge(other, britain2, 0);
    remote(bridge2);
    relate(other, britain2, player(britain2, "Japan"), "War");
    Alignment.update(bridge2);
    assertThat(territory(other, "Warsaw").getOwner()).isEqualTo(britain2);
    // controlled by Great Britain, it Aligns only at war with Poland's enemy
    final GameData third = alignData();
    final GamePlayer britain3 = third.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germany3 = player(britain3, "Germany");
    final IDelegateBridge german = bridge(third, germany3, 0);
    remote(german);
    relate(third, germany3, player(britain3, "Poland"), "War");
    third.getSequence().setRoundAndStep(1, "Combat", germany3);
    Control.assign(german);
    relate(third, britain3, player(britain3, "Japan"), "War");
    Alignment.update(german);
    assertThat(territory(third, "Warsaw").getOwner().getName()).isEqualTo("Poland");
    relate(third, britain3, germany3, "War");
    Alignment.update(german);
    assertThat(territory(third, "Warsaw").getOwner()).isEqualTo(britain3);
  }

  /**
   * Rule 4.7: Bulgaria, Hungary and Romania Align with Germany when the USSR attacks them, and
   * Sweden when the USSR attacks Sweden, Norway or Denmark, at the end of the Soviet Combat Phase,
   * instead of coming under Control.
   */
  @Test
  void minorPowersAlignWhenTheUssrAttacks() {
    final GameData data = alignData();
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer germany = player(ussr, "Germany");
    final IDelegateBridge bridge = bridge(data, ussr, 0);
    remote(bridge);
    // attacked without a declaration of war (a sphere of influence attack): no Alignment
    final GameData undeclared = alignData();
    final GamePlayer ussr2 = undeclared.getPlayerList().getPlayerId("USSR");
    final IDelegateBridge bridge2 = bridge(undeclared, ussr2, 0);
    remote(bridge2);
    relate(undeclared, ussr2, player(ussr2, "Hungary"), "War");
    undeclared.getSequence().setRoundAndStep(1, "Combat", ussr2);
    MinorAlignments.afterCombat(bridge2);
    assertThat(territory(undeclared, "Hungary").getOwner().getName()).isEqualTo("Hungary");

    relate(data, ussr, player(ussr, "Hungary"), "War");
    relate(data, ussr, player(ussr, "Norway"), "War");
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(ussr),
            new ArrayList<>(List.of(player(ussr, "Hungary"))),
            "declaredWarOn"));
    data.getSequence().setRoundAndStep(1, "Combat", ussr);
    MinorAlignments.afterCombat(bridge);
    Control.assign(bridge);
    assertThat(territory(data, "Hungary").getOwner()).isEqualTo(germany);
    assertThat(territory(data, "Götaland").getOwner()).isEqualTo(germany);
    assertThat(Control.controller(data, player(ussr, "Hungary"))).isEmpty();
    assertThat(Control.controller(data, player(ussr, "Norway")))
        .contains(player(ussr, "Great_Britain"));
    assertThat(territory(data, "Bulgaria").getOwner().getName()).isEqualTo("Bulgaria");
  }

  /**
   * Rule 4.7: after France has surrendered, Germany may Align one of Bulgaria, Hungary and Romania
   * in each of its next three Place Units Phases; the others Align once it is at war with the USSR.
   */
  @Test
  void germanyAlignsTheBalkansAfterFranceSurrenders() {
    final GameData data = alignData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    final List<List<String>> asked = new ArrayList<>();
    when(remote.chooseAlignment(any(), any()))
        .thenAnswer(
            i -> {
              final List<String> nations = i.getArgument(1);
              asked.add(nations);
              return asked.size() == 1 ? nations.indexOf("Hungary") : -1;
            });
    data.getSequence().setRoundAndStep(1, "Place Units", germany);
    MinorAlignments.atStepStart(bridge);
    relate(data, germany, ussr, "War");
    Alignment.update(bridge);
    assertThat(asked).as("France has not surrendered").isEmpty();
    assertThat(territory(data, "Hungary").getOwner().getName()).isEqualTo("Hungary");

    final GameData after = alignData();
    final GamePlayer germany2 = after.getPlayerList().getPlayerId("Germany");
    final IDelegateBridge bridge2 = bridge(after, germany2, 0);
    final Player remote2 = remote(bridge2);
    asked.clear();
    when(remote2.chooseAlignment(any(), any()))
        .thenAnswer(
            i -> {
              final List<String> nations = i.getArgument(1);
              asked.add(nations);
              return asked.size() == 1 ? nations.indexOf("Hungary") : -1;
            });
    relate(after, germany2, player(germany2, "France"), "War");
    after.performChange(ChangeFactory.changeOwner(territory(after, "Paris"), germany2));
    // France surrenders at the end of the Combat Phase in which Paris fell (rule 10.10.1)
    final PlayerAttachment french = PlayerAttachment.get(player(germany2, "France"));
    after.performChange(ChangeFactory.attachmentPropertyChange(french, true, "surrendered"));
    after.performChange(ChangeFactory.attachmentPropertyChange(french, 1, "fallenRound"));
    after.getSequence().setRoundAndStep(1, "Place Units", germany2);
    for (int i = 0; i < 4; i++) {
      MinorAlignments.atStepStart(bridge2);
    }
    assertThat(asked)
        .containsExactly(
            List.of("Bulgaria", "Hungary", "Romania"),
            List.of("Bulgaria", "Romania"),
            List.of("Bulgaria", "Romania"));
    assertThat(territory(after, "Hungary").getOwner()).isEqualTo(germany2);
    assertThat(PlayerAttachment.get(germany2).getAlignmentPhases()).isEqualTo(3);
    relate(after, germany2, player(germany2, "USSR"), "War");
    Alignment.update(bridge2);
    assertThat(territory(after, "Bulgaria").getOwner()).isEqualTo(germany2);
    assertThat(territory(after, "Central Romania").getOwner()).isEqualTo(germany2);
  }

  /**
   * Rule 4.7: Iraq Aligns with Germany or Italy at the beginning of its Production Phase when one
   * of its land units is next to a neutral or British-controlled Iraq; Siam with Japan in January
   * 1939. The AI Aligns the nation that produces the most.
   */
  @Test
  void minorPowersAlignAtTheBeginningOfAPlayerTurn() {
    final GameData data = alignData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer italy = player(germany, "Italy");
    final IDelegateBridge italian = bridge(data, italy, 0);
    remote(italian);
    create(data, territory(data, "Syria"), germany, "infantry", 1);
    data.getSequence().setRoundAndStep(1, "Politics", italy);
    MinorAlignments.atStepStart(italian);
    assertThat(territory(data, "Northern Iraq").getOwner().getName()).isEqualTo("Iraq");
    final IDelegateBridge german = bridge(data, germany, 0);
    remote(german);
    data.getSequence().setRoundAndStep(1, "Politics", germany);
    MinorAlignments.atStepStart(german);
    assertThat(territory(data, "Northern Iraq").getOwner()).isEqualTo(germany);
    assertThat(territory(data, "Southern Iraq").getOwner()).isEqualTo(germany);

    final GamePlayer japan = player(germany, "Japan");
    final IDelegateBridge japanese = bridge(data, japan, 0);
    remote(japanese);
    data.getSequence().setRoundAndStep(5, "Politics", japan);
    MinorAlignments.atStepStart(japanese);
    assertThat(territory(data, "Siam").getOwner().getName()).isEqualTo("Siam");
    data.getSequence().setRoundAndStep(6, "Politics", japan);
    MinorAlignments.atStepStart(japanese);
    assertThat(territory(data, "Siam").getOwner()).isEqualTo(japan);

    assertThat(MinorAlignments.largest(data, List.of("Bulgaria", "Hungary", "Romania")))
        .map(GamePlayer::getName)
        .contains("Romania");
  }

  /**
   * Rule 5.6: Germany Annexes Austria, Bohemia or Slovakia by moving a land unit in, one a Player
   * Turn; the nation's units become German, without war or combat; Great Britain and France gain 1
   * each time.
   */
  @Test
  void germanyAnnexesAustriaAndCzechoslovakia() {
    final GameData data = treatyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer austrians = player(germany, "Austria");
    final Territory austria = territory(data, "Austria");
    final Territory bohemia = territory(data, "Bohemia");
    final List<Unit> theirs = austria.getMatches(Matches.unitIsOwnedBy(austrians));
    assertThat(theirs).isNotEmpty();
    final Territory from = germanNeighbor(data, austria);
    final Territory fromB = germanNeighbor(data, bohemia);
    final List<Unit> infantry = create(data, from, germany, "infantry", 1);
    final List<Unit> others = create(data, fromB, germany, "infantry", 1);
    setShortfall(data, "Great_Britain", 10);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, germany);
    final MoveDescription toAustria = new MoveDescription(infantry, new Route(from, austria));
    assertThat(moves.performMove(toAustria)).isEmpty();
    assertThat(austria.getOwner()).isEqualTo(germany);
    assertThat(theirs).allMatch(u -> u.isOwnedBy(germany));
    assertThat(austria.getUnits()).containsAll(theirs);
    assertThat(germany.isAtWar(austrians)).isFalse();
    assertThat(PlayerAttachment.get(germany).getDeclaredWarOn()).doesNotContain(austrians);
    assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(austria)).isEmpty();
    assertThat(PlayerAttachment.getAnnexedZones(germany)).containsExactly("Austria");
    // one of the three a Player Turn: moving into Bohemia now would declare war
    assertThat(WarByMove.into(data, germany, bohemia).orElseThrow().action().getAnnexes())
        .isEmpty();
    // so the AI makes no such war: it may still Annex Bohemia and Slovakia in a later turn
    assertThat(WarByMove.annexable(data, germany, player(germany, "Czechoslovakia"))).isTrue();
    assertThat(WarByMove.annexable(data, germany, player(germany, "Poland"))).isFalse();
    // undone, and Bohemia instead
    assertThat(moves.undoMove(0)).isNull();
    assertThat(austria.getOwner()).isEqualTo(austrians);
    assertThat(theirs).allMatch(u -> u.isOwnedBy(austrians));
    assertThat(PlayerAttachment.getAnnexedZones(germany)).isEmpty();
    assertThat(moves.performMove(new MoveDescription(others, new Route(fromB, bohemia)))).isEmpty();
    assertThat(bohemia.getOwner()).isEqualTo(germany);
    assertThat(bohemia.getUnits())
        .noneMatch(Matches.unitIsOwnedBy(player(germany, "Czechoslovakia")));
    moves.end();
    assertThat(PlayerAttachment.getIncomeShortfall(player(germany, "Great_Britain"))).isEqualTo(9);
  }

  /**
   * Rule 5.6: Italy Annexes Albania; its units are removed, its port becomes Italian. Without the
   * Annexation left, the move declares war instead.
   */
  @Test
  void italyAnnexesAlbania() {
    final GameData data = treatyData();
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    final Territory albania = territory(data, "Albania");
    final GamePlayer albanians = albania.getOwner();
    final List<Unit> army = create(data, albania, albanians, "infantry", 1);
    final Territory m5 = emptySea(data, "M5");
    final Unit transport = create(data, m5, italy, "naval_transport", 1).get(0);
    final List<Unit> infantry = create(data, m5, italy, "infantry", 1);
    data.performChange(
        ChangeFactory.unitPropertyChange(
            infantry.get(0), transport, Unit.PropertyName.TRANSPORTED_BY));
    final IDelegateBridge bridge = bridge(data, italy, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, italy);
    final MoveDescription landing = new MoveDescription(infantry, new Route(m5, albania));
    assertThat(moves.performMove(landing)).isEmpty();
    assertThat(albania.getOwner()).isEqualTo(italy);
    assertThat(albania.getUnits()).doesNotContainAnyElementsOf(army);
    assertThat(albania.getMatches(Matches.unitIsInfrastructure()))
        .allMatch(u -> u.isOwnedBy(italy));
    assertThat(italy.isAtWar(albanians)).isFalse();
    assertThat(moves.undoMove(0)).isNull();
    assertThat(albania.getUnits()).containsAll(army);
    final PoliticalActionAttachment annex =
        (PoliticalActionAttachment)
            italy.getAttachments().get("politicalActionAttachment_Italy_Annex1_Albania");
    data.performChange(ChangeFactory.attachmentPropertyChange(annex, 0, "attemptsLeftThisTurn"));
    assertThat(moves.performMove(landing)).isEmpty();
    assertThat(italy.isAtWar(albanians)).isTrue();
    assertThat(albania.getOwner()).isEqualTo(albanians);
  }

  /**
   * Rules 6.1, 6.2, 6.4: a treaty is proposed and accepted, keeps the two from declaring war while
   * in force, may be ended, and is never signed again.
   */
  @Test
  void treatiesAreSignedAndEnded() {
    final GameData data = treatyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    final PoliticalActionAttachment sign = treaty(germany, "Sign_MolotovRibbentropPact");
    data.getSequence().setRoundAndStep(5, "Politics", germany);
    assertThat(Treaties.available(data, germany)).as("before 1939").doesNotContain(sign);
    data.getSequence().setRoundAndStep(6, "Politics", germany);
    assertThat(Treaties.available(data, germany)).contains(sign);
    assertThat(Treaties.label(sign, germany))
        .isEqualTo("Germany: sign the Molotov-Ribbentrop Pact with USSR");
    // the USSR declines, then accepts
    assertThat(Treaties.make(bridge, germany, sign)).isFalse();
    assertThat(germany.isAtWar(ussr)).isFalse();
    assertThat(Treaties.between(data, germany, ussr)).isEmpty();
    when(remote.acceptAction(any(), anyString(), anyBoolean())).thenReturn(true);
    data.performChange(ChangeFactory.attachmentPropertyChange(sign, 1, "attemptsLeftThisTurn"));
    assertThat(Treaties.make(bridge, germany, sign)).isTrue();
    assertThat(Treaties.between(data, germany, ussr).map(RelationshipType::getName))
        .contains("Molotov-Ribbentrop Pact");
    assertThat(PlayerAttachment.getTreaties(ussr)).containsExactly("Molotov-Ribbentrop Pact");
    assertThat(mayDeclareWar(data, "Germany", "USSR")).isFalse();
    assertThat(mayDeclareWar(data, "USSR", "Germany")).isFalse();
    // ended free by either
    final PoliticalActionAttachment end = treaty(ussr, "End_MolotovRibbentropPact");
    assertThat(Treaties.available(data, ussr)).contains(end);
    assertThat(Treaties.make(bridge, ussr, end)).isTrue();
    assertThat(Treaties.between(data, germany, ussr)).isEmpty();
    assertThat(mayDeclareWar(data, "Germany", "USSR")).isTrue();
    data.getSequence().setRoundAndStep(7, "Politics", germany);
    data.performChange(ChangeFactory.attachmentPropertyChange(sign, 1, "attemptsLeftThisTurn"));
    assertThat(Treaties.available(data, germany)).as("never again").doesNotContain(sign);
    // the Non-Aggression Pact costs 5 IPP to end
    final GamePlayer japan = player(germany, "Japan");
    assertThat(Treaties.make(bridge, japan, treaty(japan, "Sign_JapaneseSovietNonAggressionPact")))
        .isTrue();
    final PoliticalActionAttachment endNap = treaty(japan, "End_JapaneseSovietNonAggressionPact");
    setPus(data, japan, 4);
    assertThat(Treaties.available(data, japan)).doesNotContain(endNap);
    setPus(data, japan, 7);
    assertThat(Treaties.make(bridge, japan, endNap)).isTrue();
    assertThat(japan.getResources().getQuantity("PUs")).isEqualTo(2);
  }

  /**
   * Rule 6.4: under the Molotov-Ribbentrop Pact the USSR attacks the eastern Polish zones without a
   * declaration of war but no further into Poland; Germany those zones only from its turn after it
   * possesses Warsaw; Germany's war on Poland brings the Allies 1D12 instead of 2D12.
   */
  @Test
  void theMolotovRibbentropPactSharesPoland() {
    final GameData data = treatyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final GamePlayer poland = player(germany, "Poland");
    sign(data, germany, ussr, "Molotov-Ribbentrop Pact");
    assertThat(Treaties.forbids(data, ussr, territory(data, "Warsaw"))).isNotNull();
    assertThat(Treaties.forbids(data, ussr, territory(data, "Hungary"))).isNotNull();
    assertThat(Treaties.forbids(data, ussr, territory(data, "East Poland"))).isNull();
    assertThat(Treaties.forbids(data, germany, territory(data, "Podlachia"))).isNotNull();
    assertThat(Treaties.forbids(data, germany, territory(data, "Warsaw"))).isNull();
    data.performChange(ChangeFactory.changeOwner(territory(data, "Warsaw"), germany));
    assertThat(Treaties.forbids(data, germany, territory(data, "Podlachia"))).isNull();

    final Territory eastPoland = territory(data, "East Poland");
    final Territory from =
        data.getMap().getNeighbors(eastPoland, Matches.territoryIsLand()).stream()
            .filter(t -> t.isOwnedBy(ussr))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final List<Unit> infantry = create(data, from, ussr, "infantry", 6);
    final IDelegateBridge bridge = bridge(data, ussr, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, ussr);
    assertThat(moves.performMove(new MoveDescription(infantry, new Route(from, eastPoland))))
        .isEmpty();
    assertThat(ussr.isAtWar(poland)).isTrue();
    assertThat(PlayerAttachment.get(ussr).getDeclaredWarOn()).doesNotContain(poland);
    assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(eastPoland))
        .hasSize(1);

    final List<String> conditions =
        List.of(
            "conditionAttachment_Income17_MolotovRibbentropPactSigned",
            "conditionAttachment_Income16_Germany_Poland_MolotovRibbentropPactNotSigned");
    final Map<ICondition, Boolean> tested =
        RulesAttachment.testAllConditionsRecursive(
            new HashSet<>(
                conditions.stream()
                    .map(c -> (ICondition) germany.getAttachments().get(c))
                    .toList()),
            null,
            bridge);
    assertThat(
            conditions.stream().map(c -> tested.get((ICondition) germany.getAttachments().get(c))))
        .containsExactly(true, false);
  }

  /**
   * Rule 6.4: the trade comes at the end of the Calendar Turn once Germany and the USSR possess
   * every Originally Polish zone between them; the USSR's extra technology roll waits for its
   * Production Phase.
   */
  @Test
  void theMolotovRibbentropTradeIsPaidAtTheEndOfTheCalendarTurn() {
    final GameData data = treatyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    sign(data, germany, ussr, "Molotov-Ribbentrop Pact");
    setPus(data, germany, 0);
    setPus(data, ussr, 0);
    Treaties.endOfRound(bridge);
    assertThat(germany.getResources().getQuantity("PUs")).as("Poland not shared yet").isZero();
    for (final Territory t : data.getMap().getTerritories()) {
      if (OriginalOwnerTracker.getOriginalOwner(t)
          .map(GamePlayer::getName)
          .orElse("")
          .equals("Poland")) {
        data.performChange(
            ChangeFactory.changeOwner(
                t,
                List.of("East Poland", "Lubelskie", "Podlachia").contains(t.getName())
                    ? ussr
                    : germany));
      }
    }
    Treaties.endOfRound(bridge);
    assertThat(germany.getResources().getQuantity("PUs")).isEqualTo(5);
    assertThat(ussr.getResources().getQuantity("PUs")).isEqualTo(3);
    assertThat(PlayerAttachment.get(ussr).getExtraTechRolls()).isEqualTo(1);
    data.performChange(Treaties.spendExtraTechRolls(ussr));
    assertThat(PlayerAttachment.get(ussr).getExtraTechRolls()).isZero();
  }

  /**
   * Rule 4.8: the USSR's income rises 1D12 each time the Axis takes a zone of its sphere of
   * influence, but not for Germany's Polish zones under the Molotov-Ribbentrop Pact; rule 6.3: no
   * Lend-lease to a nation the other side of the Non-Aggression Pact is at war with.
   */
  @Test
  void theSovietSphereOfInfluenceRaisesItsIncome() {
    final GameData data = treatyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    setShortfall(data, "USSR", 20);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    remote(bridge);
    data.performChange(ChangeFactory.changeOwner(territory(data, "Estonia"), germany));
    SphereOfInfluence.update(bridge);
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).isEqualTo(19);
    SphereOfInfluence.update(bridge);
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).as("once").isEqualTo(19);
    sign(data, germany, ussr, "Molotov-Ribbentrop Pact");
    data.performChange(ChangeFactory.changeOwner(territory(data, "Podlachia"), germany));
    SphereOfInfluence.update(bridge);
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).isEqualTo(19);
    assertThat(PlayerAttachment.get(ussr).getSphereZonesTaken())
        .containsExactlyInAnyOrder("Estonia", "Podlachia");

    final GamePlayer japan = player(germany, "Japan");
    final GamePlayer kmt = player(germany, "KMT");
    relate(data, japan, kmt, "War");
    assertThat(Treaties.barsLendLease(data, ussr, kmt)).isEmpty();
    sign(data, japan, ussr, "Japanese-Soviet Non-Aggression Pact");
    assertThat(Treaties.barsLendLease(data, ussr, kmt)).isPresent();
  }

  /**
   * The AI accepts a treaty while the other player is at peace with its Alliance, signs those open
   * to it, and Annexes what it may.
   */
  @Test
  void aiSignsTreatiesAndAnnexes() {
    final GameData data = treatyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final String question = "Germany proposes the Molotov-Ribbentrop Pact. Does USSR sign it?";
    assertThat(ProTreaties.accepts(data, ussr, germany, question)).contains(true);
    assertThat(ProTreaties.accepts(data, ussr, germany, "Something else?")).isEmpty();
    // not while Germany is at war with one of the USSR's Alliance
    final GamePlayer comrade =
        data.getAllianceTracker().getAllies(ussr).stream()
            .filter(p -> !p.equals(ussr))
            .min(Comparator.comparing(GamePlayer::getName))
            .orElseThrow();
    relate(data, germany, comrade, "War");
    assertThat(ProTreaties.accepts(data, ussr, germany, question)).contains(false);

    final GameData other = treatyData();
    final GamePlayer germany2 = other.getPlayerList().getPlayerId("Germany");
    final Territory austria = territory(other, "Austria");
    create(other, germanNeighbor(other, austria), germany2, "infantry", 1);
    final IDelegateBridge bridge = bridge(other, germany2, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(other, bridge, germany2);
    AiRandom.setSource(
        () ->
            new Random() {
              @Override
              public double nextDouble() {
                return .99;
              }
            });
    try {
      assertThat(ProWarByMove.attack(other, germany2, moves)).isTrue();
    } finally {
      AiRandom.setSource(null);
    }
    assertThat(PlayerAttachment.getAnnexedZones(germany2)).hasSize(1);
    assertThat(other.getPlayerList().getPlayers()).noneMatch(germany2::isAtWar);
  }

  /**
   * Rule 5.6: Albania lies over the sea from Italy, so the AI Annexes it by a landing: a unit loads
   * onto an empty transport beside it and goes ashore.
   */
  @Test
  void aiAnnexesAlbaniaByALanding() {
    final GameData data = treatyData();
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    final Territory albania = territory(data, "Albania");
    final Territory southernItaly = territory(data, "Southern Italy");
    assertThat(southernItaly.getOwner()).isEqualTo(italy);
    final Unit transport = create(data, territory(data, "M5"), italy, "naval_transport", 1).get(0);
    create(data, southernItaly, italy, "infantry", 1);
    final IDelegateBridge bridge = bridge(data, italy, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, italy);
    AiRandom.setSource(
        () ->
            new Random() {
              @Override
              public double nextDouble() {
                return .99;
              }
            });
    try {
      assertThat(ProWarByMove.attack(data, italy, moves)).isTrue();
    } finally {
      AiRandom.setSource(null);
    }
    assertThat(albania.getOwner()).isEqualTo(italy);
    assertThat(PlayerAttachment.getAnnexedZones(italy)).containsExactly("Albania");
    assertThat(albania.getUnits()).anyMatch(Matches.unitIsOwnedBy(italy).and(Matches.unitIsLand()));
    assertThat(transport.getTransporting()).isEmpty();
    assertThat(italy.isAtWar(player(italy, "Albania"))).isFalse();
  }

  /** The land zones {@code nation} possesses, by name. */
  private static List<Territory> owned(final GameData data, final GamePlayer nation) {
    return data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && t.isOwnedBy(nation))
        .sorted(Comparator.comparing(Territory::getName))
        .toList();
  }

  /**
   * Rule 4.9: a warlord attacked by CCP Aligns with KMT at the end of CCP's Combat Phase, all its
   * land zones and units; one attacked by KMT Aligns with CCP. The AI knows a warlord would join
   * its enemy.
   */
  @Test
  void warlordsAlignWhenKmtOrCcpAttacks() {
    final GameData data = alignData();
    final GamePlayer ccp = data.getPlayerList().getPlayerId("CCP");
    final GamePlayer kmt = player(ccp, "KMT");
    final GamePlayer hopeh = player(ccp, "Warlord_Hopeh");
    final List<Territory> zones = owned(data, hopeh);
    assertThat(zones).hasSizeGreaterThan(1);
    final List<Unit> units =
        zones.stream().flatMap(t -> t.getMatches(Matches.unitIsOwnedBy(hopeh)).stream()).toList();
    assertThat(MinorAlignments.alignsAgainst(data, hopeh, ccp)).isTrue();
    assertThat(MinorAlignments.alignsAgainst(data, hopeh, player(ccp, "Japan"))).isFalse();
    final IDelegateBridge bridge = bridge(data, ccp, 0);
    remote(bridge);
    relate(data, ccp, hopeh, "War");
    data.getSequence().setRoundAndStep(1, "Combat", ccp);
    MinorAlignments.afterCombat(bridge);
    assertThat(zones).allMatch(t -> t.isOwnedBy(kmt));
    assertThat(units).allMatch(u -> u.isOwnedBy(kmt));
    assertThat(MinorAlignments.incorporated(data, hopeh)).isTrue();
    // KMT attacking a warlord revives CCP
    final GamePlayer tibet = player(ccp, "Warlord_Tibet");
    final List<Territory> tibetZones = owned(data, tibet);
    final IDelegateBridge kmtBridge = bridge(data, kmt, 0);
    remote(kmtBridge);
    relate(data, kmt, tibet, "War");
    data.getSequence().setRoundAndStep(1, "Combat", kmt);
    MinorAlignments.afterCombat(kmtBridge);
    assertThat(tibetZones).isNotEmpty().allMatch(t -> t.isOwnedBy(ccp));
  }

  /**
   * Rule 4.9: KMT may attack the warlords only once CCP has been eliminated, and from then on (the
   * user's reading, 2026-12-09); CCP at any time; each by combat movement and alone.
   */
  @Test
  void kmtMayAttackWarlordsOnceCcpHasBeenEliminated() {
    final GameData data = treatyData();
    final GamePlayer kmt = data.getPlayerList().getPlayerId("KMT");
    final GamePlayer ccp = player(kmt, "CCP");
    final PoliticalActionAttachment war =
        (PoliticalActionAttachment)
            kmt.getAttachments().get("politicalActionAttachment_KMT_DeclareWar_Warlord_Yunnan");
    final PoliticalActionAttachment ccpWar =
        (PoliticalActionAttachment)
            ccp.getAttachments().get("politicalActionAttachment_CCP_DeclareWar_Warlord_Yunnan");
    assertThat(war.isByCombatMove()).isTrue();
    assertThat(war.getRelationshipChanges()).hasSize(1);
    assertThat(WarByMove.available(data, kmt)).doesNotContain(war);
    assertThat(WarByMove.available(data, ccp)).contains(ccpWar);
    final List<Territory> ccpZones = owned(data, ccp);
    assertThat(ccpZones).isNotEmpty();
    for (final Territory t : data.getMap().getTerritories()) {
      final List<Unit> theirs = t.getMatches(Matches.unitIsOwnedBy(ccp));
      if (!theirs.isEmpty()) {
        data.performChange(ChangeFactory.removeUnits(t, theirs));
      }
    }
    ccpZones.forEach(t -> data.performChange(ChangeFactory.changeOwner(t, kmt)));
    assertThat(WarByMove.available(data, kmt)).contains(war);
    Eliminations.record(bridge(data, kmt, 0));
    assertThat(PlayerAttachment.get(ccp).isEliminated()).isTrue();
    // back again (a warlord Aligned with it): KMT still may
    data.performChange(ChangeFactory.changeOwner(ccpZones.get(0), ccp));
    assertThat(WarByMove.available(data, kmt)).contains(war);
  }

  /**
   * Rule 4.9: a foreign attack on a Chinese land zone, not a declaration alone (the user's reading,
   * 2026-12-09), makes every warlord Align at the end of the Attacker's Combat Phase: each land
   * zone bordering no CCP land zone to KMT, the others by a D12 (here a 1: to CCP).
   */
  @Test
  void aForeignAttackOnChinaMakesEveryWarlordAlign() {
    final GameData data = alignData();
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer kmt = player(japan, "KMT");
    final GamePlayer ccp = player(japan, "CCP");
    final List<GamePlayer> warlords =
        data.getPlayerList().getPlayers().stream()
            .filter(p -> p.getName().startsWith("Warlord_"))
            .toList();
    assertThat(warlords).hasSize(8);
    final List<GamePlayer> china = new ArrayList<>(warlords);
    china.add(kmt);
    china.add(ccp);
    china.forEach(p -> relate(data, japan, p, "War"));
    final IDelegateBridge bridge = bridge(data, japan, 0);
    remote(bridge);
    data.getSequence().setRoundAndStep(1, "Combat", japan);
    ChineseWarlords.afterCombat(bridge);
    assertThat(owned(data, player(japan, "Warlord_Yunnan"))).as("no attack yet").isNotEmpty();
    // the expected owner of each warlord land zone, before any Aligns
    final Map<Territory, GamePlayer> expected = new LinkedHashMap<>();
    for (final GamePlayer w : warlords) {
      for (final Territory t : owned(data, w)) {
        final boolean bordersCcp =
            data.getMap().getNeighbors(t, Matches.territoryIsLand()).stream()
                .anyMatch(n -> n.isOwnedBy(ccp));
        expected.put(t, bordersCcp ? ccp : kmt);
      }
    }
    assertThat(expected.values()).contains(kmt);
    final Territory attacked = owned(data, kmt).get(0);
    data.getBattleDelegate().getBattleTracker().addToConquered(attacked);
    ChineseWarlords.afterCombat(bridge);
    expected.forEach((t, owner) -> assertThat(t.getOwner()).as(t.getName()).isEqualTo(owner));
    assertThat(warlords).allMatch(w -> MinorAlignments.incorporated(data, w));
    assertThat(warlords).allMatch(w -> Eliminations.isEliminated(data, w));
  }

  /**
   * Rule 6.6: the Chinese Truce is offered once a game, at the end of the Combat Phase of the first
   * foreign Major Power to declare war on China (the user's reading, 2026-12-09); KMT proposes, CCP
   * accepts. It is broken only in one's own combat movement, and the land zones shared become
   * battles.
   */
  @Test
  void theChineseTruceIsOfferedOnceAndBrokenInCombatMovement() {
    final GameData data = treatyData();
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer kmt = player(japan, "KMT");
    final GamePlayer ccp = player(japan, "CCP");
    final IDelegateBridge bridge = bridge(data, japan, 0);
    final Player remote = remote(bridge);
    when(remote.acceptAction(any(), anyString(), anyBoolean())).thenReturn(true);
    data.getSequence().setRoundAndStep(1, "Combat", japan);
    Treaties.afterCombat(bridge);
    assertThat(Treaties.between(data, kmt, ccp)).as("no declaration yet").isEmpty();
    final List<GamePlayer> china =
        data.getPlayerList().getPlayers().stream()
            .filter(
                p -> ChineseWarlords.china(player(japan, "Warlord_Tibet")).contains(p.getName()))
            .toList();
    china.forEach(p -> relate(data, japan, p, "War"));
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(japan), new ArrayList<>(china), "declaredWarOn"));
    assertThat(Treaties.available(data, kmt))
        .as("only offered")
        .doesNotContain(treaty(kmt, "Sign_ChineseTruce"));
    Treaties.afterCombat(bridge);
    assertThat(Treaties.between(data, kmt, ccp).map(RelationshipType::getName))
        .contains("Chinese Truce");
    assertThat(kmt.isAllied(ccp)).isTrue();
    assertThat(kmt.isAtWar(ccp)).isFalse();
    assertThat(PlayerAttachment.get(kmt).getTreatiesOffered()).containsExactly("Chinese Truce");
    verify(remote, times(2)).acceptAction(any(), anyString(), anyBoolean());
    // broken only in one's own combat movement
    final PoliticalActionAttachment end = treaty(ccp, "End_ChineseTruce");
    data.getSequence().setRoundAndStep(1, "Politics", ccp);
    assertThat(Treaties.available(data, ccp)).doesNotContain(end);
    final Territory shared = owned(data, ccp).get(0);
    final List<Unit> guests = create(data, shared, kmt, "infantry", 1);
    final IDelegateBridge ccpBridge = bridge(data, ccp, 0);
    remote(ccpBridge);
    combatMove(data, ccpBridge, ccp);
    assertThat(Treaties.available(data, ccp)).contains(end);
    assertThat(Treaties.make(ccpBridge, ccp, end)).isTrue();
    assertThat(ccp.isAtWar(kmt)).isTrue();
    Treaties.sharedZoneBattles(ccpBridge);
    assertThat(data.getBattleDelegate().getBattleTracker().getPendingBattles(shared)).isNotEmpty();
    assertThat(shared.getUnits()).containsAll(guests);
    // never offered again
    final IDelegateBridge usa = bridge(data, player(japan, "USA"), 0);
    final Player usaRemote = remote(usa);
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(player(japan, "USA")),
            new ArrayList<>(List.of(ccp)),
            "declaredWarOn"));
    data.getSequence().setRoundAndStep(1, "Combat", player(japan, "USA"));
    Treaties.afterCombat(usa);
    verify(usaRemote, never()).acceptAction(any(), anyString(), anyBoolean());
  }

  /**
   * Rule 10.10.1: a Major Power that conquers a land zone in Chinese Home Country may give it to a
   * Chinese faction at peace with it, if its units there could leave; they leave by the end of its
   * Non-combat Movement. The AI keeps it.
   */
  @Test
  void aConqueredChineseLandZoneMayBeGivenToAFaction() {
    final GameData data = alignData();
    final GamePlayer fec = data.getPlayerList().getPlayerId("FEC");
    final GamePlayer kmt = player(fec, "KMT");
    final Territory hongKong = territory(data, "Hong Kong");
    assertThat(hongKong.getOwner()).isEqualTo(fec);
    final Territory zone =
        data.getMap().getNeighbors(hongKong, Matches.territoryIsLand()).stream()
            .filter(t -> !t.isOwnedBy(fec))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    assertThat(PlayerAttachment.isHomeCountry(kmt, zone)).isTrue();
    data.performChange(ChangeFactory.removeUnits(zone, List.copyOf(zone.getUnits())));
    data.performChange(ChangeFactory.changeOwner(zone, fec));
    final List<Unit> infantry = create(data, zone, fec, "infantry", 1);
    data.getBattleDelegate().getBattleTracker().addToConquered(zone);
    final IDelegateBridge bridge = bridge(data, fec, 0);
    final Player remote = remote(bridge);
    when(remote.chooseGift(any(), any()))
        .thenAnswer(i -> i.getArgument(1, List.class).indexOf("KMT"));
    data.getSequence().setRoundAndStep(1, "Combat", fec);
    // units that cannot move again: not asked
    data.performChange(
        ChangeFactory.unitPropertyChange(infantry.get(0), BigDecimal.ONE, "alreadyMoved"));
    ChineseConquests.afterCombat(bridge);
    verify(remote, never()).chooseGift(any(), any());
    data.performChange(
        ChangeFactory.unitPropertyChange(infantry.get(0), BigDecimal.ZERO, "alreadyMoved"));
    ChineseConquests.afterCombat(bridge);
    assertThat(zone.getOwner()).isEqualTo(kmt);
    assertThat(PlayerAttachment.get(fec).getMustLeave()).containsExactly(zone.getName());
    ChineseConquests.afterNonCombat(bridge);
    assertThat(zone.getUnits()).doesNotContainAnyElementsOf(infantry);
    assertThat(hongKong.getUnits()).containsAll(infantry);
    assertThat(PlayerAttachment.get(fec).getMustLeave()).isEmpty();
  }

  /**
   * Rules 4.7, 6.4: under the Molotov-Ribbentrop Pact the USSR Annexes Bessarabia and the rest of
   * Romania comes under German Control, Aligning once Germany and the USSR are at war; Finland,
   * attacked at Viipuri Province, comes under German Control; the Moscow Peace Treaty is only
   * offered after that capture.
   */
  @Test
  void theMolotovRibbentropPactGivesRomaniaAndFinlandToGermany() {
    final GameData data = treatyData();
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer germany = player(ussr, "Germany");
    final GamePlayer romania = player(ussr, "Romania");
    final GamePlayer finland = player(ussr, "Finland");
    sign(data, germany, ussr, "Molotov-Ribbentrop Pact");
    final IDelegateBridge bridge = bridge(data, ussr, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, ussr);
    final Function<String, Optional<String>> moveInto =
        name -> {
          final Territory to = territory(data, name);
          final Territory from =
              data.getMap().getNeighbors(to, Matches.territoryIsLand()).stream()
                  .filter(t -> t.isOwnedBy(ussr))
                  .min(Comparator.comparing(Territory::getName))
                  .orElseThrow();
          return moves.performMove(
              new MoveDescription(create(data, from, ussr, "infantry", 6), new Route(from, to)));
        };
    assertThat(moveInto.apply("Bessarabia")).isEmpty();
    assertThat(territory(data, "Bessarabia").getOwner()).isEqualTo(ussr);
    assertThat(ussr.isAtWar(romania)).isFalse();
    assertThat(Control.controller(data, romania)).contains(germany);
    assertThat(moveInto.apply("Viipuri Province")).isEmpty();
    assertThat(ussr.isAtWar(finland)).isTrue();
    assertThat(PlayerAttachment.get(ussr).getDeclaredWarOn()).doesNotContain(finland);
    moves.end();
    data.getSequence().setRoundAndStep(1, "Combat", ussr);
    MinorAlignments.afterCombat(bridge);
    Control.assign(bridge);
    assertThat(Control.controller(data, finland)).contains(germany);
    assertThat(Treaties.available(data, ussr))
        .as("offered only after the capture")
        .doesNotContain(treaty(ussr, "Sign_MoscowPeaceTreaty"));

    final IDelegateBridge german = bridge(data, germany, 0);
    remote(german);
    relate(data, germany, ussr, "War");
    Alignment.update(german);
    assertThat(territory(data, "Central Romania").getOwner()).isEqualTo(germany);
  }

  /**
   * Rule 10.5.2: once Germany has attacked Poland, Germany may clash with France at the border of
   * Alsace-Lorraine: one round, from its land zones beside it, without Militia; nothing is
   * conquered, the survivors go back and may not move again, and they stay at peace. A
   * non-aggression pact forbids border clashes (rule 6.3).
   */
  @Test
  void borderClashesAreOneRoundAtPeace() {
    final GameData data = declarationsData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final Territory alsace = territory(data, "Alsace-Lorraine");
    final Territory bavaria = territory(data, "Bavaria");
    data.performChange(
        ChangeFactory.removeUnits(bavaria, bavaria.getMatches(Matches.unitIsNotInfrastructure())));
    final List<Unit> army = create(data, bavaria, germany, "infantry", 3);
    final List<Unit> militia = create(data, bavaria, germany, "militia", 1);
    final List<Unit> french = alsace.getMatches(Matches.unitIsOwnedBy(france));
    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    diceByPlayer(bridge, germany, 0, 11);
    final List<Collection<Unit>> offered = new ArrayList<>();
    when(remote.selectUnitsQuery(any(), any(), anyString()))
        .thenAnswer(
            i -> {
              offered.add(new ArrayList<>(i.getArgument(1, Collection.class)));
              return army;
            });
    data.getSequence().setRoundAndStep(1, "Combat Move", germany);
    PeaceAttacks.afterCombatMove(bridge);
    assertThat(offered).as("not before Germany attacks Poland").isEmpty();
    relate(data, germany, player(germany, "Poland"), "War");
    PeaceAttacks.afterCombatMove(bridge);
    assertThat(offered).hasSize(1);
    assertThat(offered.get(0)).containsAll(army).doesNotContainAnyElementsOf(militia);
    assertThat(alsace.getOwner()).isEqualTo(france);
    assertThat(germany.isAtWar(france)).isFalse();
    assertThat(alsace.getUnits()).doesNotContainAnyElementsOf(army);
    assertThat(bavaria.getUnits()).containsAll(army);
    assertThat(army).allMatch(u -> u.getMovementLeft().signum() <= 0);
    assertThat(alsace.getMatches(Matches.unitIsOwnedBy(france)).size())
        .as("France lost units")
        .isLessThan(french.size());

    // Japan and the USSR, under the Japanese-Soviet Non-Aggression Pact
    final GamePlayer japan = player(germany, "Japan");
    final GamePlayer ussr = player(germany, "USSR");
    final Territory chita = territory(data, "Chita");
    final Territory manchuria = territory(data, "Northern Manchuria");
    create(data, chita, ussr, "infantry", 1);
    final List<Unit> japanese = create(data, manchuria, japan, "infantry", 2);
    final IDelegateBridge japanBridge = bridge(data, japan, 0);
    final Player japanRemote = remote(japanBridge);
    when(japanRemote.selectUnitsQuery(any(), any(), anyString())).thenReturn(List.of());
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    relate(data, japan, ussr, "Japanese-Soviet Non-Aggression Pact");
    PeaceAttacks.afterCombatMove(japanBridge);
    verify(japanRemote, never()).selectUnitsQuery(any(), any(), anyString());
    relate(data, japan, ussr, "Peace");
    PeaceAttacks.afterCombatMove(japanBridge);
    verify(japanRemote).selectUnitsQuery(eq(chita), any(), anyString());
    assertThat(manchuria.getUnits()).containsAll(japanese);
  }

  /**
   * Rule 5.5: the USA attacks Comintern units beside the Americas without declaring war, whatever
   * its income; a whole battle, after which they are still at peace (the user's choice,
   * 2026-12-10). The AI attacks where it is clearly the stronger.
   */
  @Test
  void theUsaAttacksCominternUnitsNearTheAmericasAtPeace() {
    final GameData data = declarationsData();
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    final GamePlayer ussr = player(usa, "USSR");
    final Territory a24 = territory(data, "A24");
    final Territory a18 = territory(data, "A18");
    assertThat(ShipLimits.mayNotMove(data, usa)).as("below 35 IPP").isTrue();
    final List<Unit> soviet = create(data, a24, ussr, "destroyer", 1);
    final List<Unit> fleet = create(data, a18, usa, "destroyer", 2);
    final IDelegateBridge bridge = bridge(data, usa, 0);
    final Player remote = remote(bridge);
    diceByPlayer(bridge, usa, 0, 11);
    when(remote.selectUnitsQuery(any(), any(), anyString()))
        .thenAnswer(i -> a24.equals(i.getArgument(0)) ? fleet : List.of());
    data.getSequence().setRoundAndStep(1, "Combat Move", usa);
    PeaceAttacks.afterCombatMove(bridge);
    verify(remote).selectUnitsQuery(eq(a24), any(), anyString());
    assertThat(a24.getUnits()).doesNotContainAnyElementsOf(soviet).containsAll(fleet);
    assertThat(usa.isAtWar(ussr)).isFalse();

    // the AI
    usa.setWhoAmI("AI:Hard (AI)");
    final List<Unit> more = create(data, a24, ussr, "destroyer", 1);
    final List<Unit> second = create(data, a18, usa, "destroyer", 4);
    PeaceAttacks.afterCombatMove(bridge);
    assertThat(a24.getUnits()).doesNotContainAnyElementsOf(more).containsAll(second);
    verify(remote, times(1)).selectUnitsQuery(eq(a24), any(), anyString());
  }

  /**
   * Rule 5.5: an Axis Major Power at peace with the USA that ends a Surface Ship's move within 3
   * sea zones of USA Home Country declares war on it. The AI does not make such moves.
   */
  @Test
  void anAxisShipNearTheUsaDeclaresWarOnIt() {
    final GameData data = declarationsData();
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = player(japan, "USA");
    final Territory a25 = territory(data, "A25");
    final Territory a26 = territory(data, "A26");
    assertThat(MonroeDoctrine.isMonroeSea(a25)).isTrue();
    assertThat(MonroeDoctrine.isMonroeSea(territory(data, "A9"))).isFalse();
    assertThat(MonroeDoctrine.isAmericas(territory(data, "Panama"))).isTrue();
    assertThat(MonroeDoctrine.isAmericas(territory(data, "Hawaii"))).isFalse();
    final List<Unit> cruiser = create(data, a25, japan, "light_cruiser", 1);
    final IDelegateBridge bridge = bridge(data, japan, 0);
    remote(bridge);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", japan);
    MonroeDoctrine.afterMovement(bridge, false);
    assertThat(japan.isAtWar(usa)).as("it has not moved").isFalse();
    data.performChange(
        ChangeFactory.unitPropertyChange(cruiser.get(0), BigDecimal.ONE, "alreadyMoved"));
    MonroeDoctrine.afterMovement(bridge, false);
    assertThat(japan.isAtWar(usa)).isTrue();

    final GamePlayer germany = player(japan, "Germany");
    final List<Unit> destroyer = create(data, a26, germany, "destroyer", 1);
    final Route route = new Route(a26, a25);
    assertThat(MonroeDoctrine.aiMoveError(data, germany, destroyer, route, true)).isNull();
    germany.setWhoAmI("AI:Hard (AI)");
    assertThat(MonroeDoctrine.aiMoveError(data, germany, destroyer, route, true))
        .contains("declare war on USA");
  }

  /**
   * The USA sheet: below 35 IPP the USA's ships do not move; below 63 they end their moves beside
   * its land zones, keep out of the Panama Canal and escort only in the Atlantic near its Home
   * Country; from 63 they are free.
   */
  @Test
  void theUsasShipsMoveByItsIncome() {
    final GameData data = declarationsData();
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    final Predicate<Territory> besideUsa =
        t ->
            data.getMap().getNeighbors(t, Matches.territoryIsLand()).stream()
                .anyMatch(n -> n.isOwnedBy(usa));
    Territory from = null;
    Territory near = null;
    Territory far = null;
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isWater() || !besideUsa.test(t)) {
        continue;
      }
      final List<Territory> seas =
          new ArrayList<>(data.getMap().getNeighbors(t, Matches.territoryIsWater()));
      seas.sort(Comparator.comparing(Territory::getName));
      final Optional<Territory> n = seas.stream().filter(besideUsa).findFirst();
      final Optional<Territory> f = seas.stream().filter(besideUsa.negate()).findFirst();
      if (n.isPresent() && f.isPresent()) {
        from = t;
        near = n.get();
        far = f.get();
        break;
      }
    }
    assertThat(from).isNotNull();
    final List<Unit> ships = create(data, from, usa, "destroyer", 1);
    final Territory a40 = territory(data, "A40");
    final Territory p76 = territory(data, "P76");
    final List<Unit> panama = create(data, a40, usa, "destroyer", 1);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", usa);
    final MoveValidator validator = new MoveValidator(data, true);
    setIncome(data, usa, 20);
    assertThat(ProMatches.unitCanBeMovedAndIsOwned(usa).test(ships.get(0))).isFalse();
    assertThat(
            validator
                .validateMove(new MoveDescription(ships, new Route(from, near)), usa, List.of())
                .getError())
        .contains("may not move until its income reaches 35");
    setIncome(data, usa, 40);
    assertThat(ProMatches.unitCanBeMovedAndIsOwned(usa).test(ships.get(0))).isTrue();
    assertThat(
            validator
                .validateMove(new MoveDescription(ships, new Route(from, near)), usa, List.of())
                .isMoveValid())
        .isTrue();
    assertThat(
            validator
                .validateMove(new MoveDescription(ships, new Route(from, far)), usa, List.of())
                .getError())
        .contains("beside its land zones");
    assertThat(
            validator
                .validateMove(new MoveDescription(panama, new Route(a40, p76)), usa, List.of())
                .getError())
        .contains("Panama Canal");
    assertThat(ShipLimits.mayEscortIn(data, usa, territory(data, "A25"))).isTrue();
    assertThat(ShipLimits.mayEscortIn(data, usa, p76)).isFalse();
    setIncome(data, usa, 63);
    assertThat(
            validator
                .validateMove(new MoveDescription(ships, new Route(from, far)), usa, List.of())
                .isMoveValid())
        .isTrue();
    assertThat(
            validator
                .validateMove(new MoveDescription(panama, new Route(a40, p76)), usa, List.of())
                .isMoveValid())
        .isTrue();
    assertThat(ShipLimits.mayEscortIn(data, usa, p76)).isTrue();
  }

  /**
   * Rule 5.7: Italy surrenders at the end of its turn once its enemies possess Rome: its units go,
   * its land zones are no longer possessed, a ship on its build queue is captured on 8 or more, and
   * it keeps no IPP. FEC surrenders with Great Britain; KMT when it possesses no land zones.
   */
  @Test
  void nationsSurrender() {
    final GameData data = alignmentData();
    final GamePlayer italy = data.getPlayerList().getPlayerId("Italy");
    final GamePlayer france = player(italy, "France");
    final Territory rome = territory(data, "Rome");
    relate(data, italy, france, "War");
    final IDelegateBridge bridge = bridge(data, italy, 7);
    remote(bridge);
    Surrender.atEndOfTurn(bridge, italy);
    assertThat(Surrender.hasSurrendered(italy)).isFalse();
    data.performChange(ChangeFactory.changeOwner(rome, france));
    final UnitType hull =
        data.getUnitTypeList().stream()
            .filter(
                t ->
                    t.getUnitAttachment().getNextBuildStage() != null
                        && t.getUnitAttachment().isSea())
            .findFirst()
            .orElseThrow();
    data.performChange(ChangeFactory.addUnits(italy, hull.create(1, italy)));
    setPus(data, italy, 10);
    Surrender.atEndOfTurn(bridge, italy);
    assertThat(Surrender.hasSurrendered(italy)).isTrue();
    assertThat(owned(data, italy)).isEmpty();
    assertThat(rome.getOwner()).isEqualTo(france);
    assertThat(
            data.getMap().getTerritories().stream()
                .flatMap(t -> t.getUnits().stream())
                .filter(Matches.unitIsOwnedBy(italy))
                .filter(Matches.unitIsNotInfrastructure()))
        .isEmpty();
    assertThat(italy.getUnits()).isEmpty();
    assertThat(france.getUnits()).anyMatch(u -> u.getType().equals(hull));
    assertThat(italy.getResources().getQuantity("PUs")).isZero();

    final GamePlayer britain = player(italy, "Great_Britain");
    Surrender.surrender(bridge, britain, player(italy, "Germany"), "a test");
    assertThat(Surrender.hasSurrendered(player(italy, "FEC"))).isTrue();
    assertThat(Surrender.hasSurrendered(player(italy, "ANZAC"))).isFalse();

    final GamePlayer japan = player(italy, "Japan");
    final GamePlayer kmt = player(italy, "KMT");
    final IDelegateBridge japanBridge = bridge(data, japan, 0);
    remote(japanBridge);
    owned(data, kmt).stream()
        .skip(1)
        .forEach(t -> data.performChange(ChangeFactory.changeOwner(t, japan)));
    Surrender.afterCombat(japanBridge);
    assertThat(Surrender.hasSurrendered(kmt)).isFalse();
    owned(data, kmt).forEach(t -> data.performChange(ChangeFactory.changeOwner(t, japan)));
    Surrender.afterCombat(japanBridge);
    assertThat(Surrender.hasSurrendered(kmt)).isTrue();
  }

  /**
   * Rules 1.8, 1.13: the USSR takes one submarine a turn through the Baltic-White Sea Canal in
   * non-combat movement, and one naval unit a turn along the Northern Sea Route with all its
   * movement; others only with its permission or a treaty's right of passage, never at war with it.
   */
  @Test
  void passagesAreForTheirControllersAndThoseTheyPermit() {
    final GameData data = declarationsData();
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer germany = player(ussr, "Germany");
    final Territory a14 = territory(data, "A14");
    final Territory a9 = territory(data, "A9");
    final Territory p1 = territory(data, "P1");
    final Passages.Passage canal = Passages.named(data, "Baltic-White Sea Canal").orElseThrow();
    assertThat(Passages.controllers(canal)).containsExactly(ussr);
    final Route around = data.getMap().getRoute(a14, a9, Matches.territoryIsWater()).orElseThrow();
    final List<Unit> subs =
        a14.getMatches(Matches.unitIsOwnedBy(ussr).and(u -> isType(u, "submarine")));
    assertThat(subs).hasSize(2);
    final IDelegateBridge bridge = bridge(data, ussr, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, ussr);
    assertThat(moves.performMove(new MoveDescription(subs.subList(0, 1), around)))
        .hasValueSatisfying(e -> assertThat(e).contains("only in non-combat movement"));
    data.getSequence().setRoundAndStep(1, "Non Combat Move", ussr);
    moves.setDelegateBridgeAndPlayer(bridge);
    assertThat(moves.performMove(new MoveDescription(subs.subList(0, 1), around))).isEmpty();
    assertThat(a9.getUnits()).contains(subs.get(0));
    assertThat(moves.getMovesMade().get(moves.getMovesMade().size() - 1).getPassage())
        .isEqualTo(canal.name());
    assertThat(moves.performMove(new MoveDescription(subs.subList(1, 2), around)))
        .hasValueSatisfying(e -> assertThat(e).contains("1 unit a turn"));
    final List<Unit> destroyer =
        a14.getMatches(Matches.unitIsOwnedBy(ussr).and(u -> isType(u, "destroyer")));
    assertThat(moves.performMove(new MoveDescription(destroyer, around)))
        .hasValueSatisfying(e -> assertThat(e).contains("submarines"));
    assertThat(moves.performMove(new MoveDescription(subs.subList(1, 2), new Route(a14, a9))))
        .as("straight across, still counted")
        .hasValueSatisfying(e -> assertThat(e).contains("1 unit a turn"));

    // the Northern Sea Route
    final Passages.Passage route = Passages.named(data, "Northern Sea Route").orElseThrow();
    final Unit cruiser = create(data, a9, ussr, "light_cruiser", 1).get(0);
    final Route longWay = data.getMap().getRoute(a9, p1, Matches.territoryIsWater()).orElseThrow();
    assertThat(moves.performMove(new MoveDescription(List.of(cruiser), longWay))).isEmpty();
    assertThat(p1.getUnits()).contains(cruiser);
    assertThat(cruiser.getMovementLeft()).isNotPositive();

    // Germany
    assertThat(Passages.mayUse(data, germany, canal)).isFalse();
    relate(data, germany, ussr, "Molotov-Ribbentrop Pact");
    assertThat(Passages.mayUse(data, germany, canal)).isTrue();
    assertThat(Passages.mayUse(data, germany, route)).isTrue();
    relate(data, germany, ussr, "Peace");
    assertThat(Passages.mayUse(data, germany, canal)).isFalse();
    Passages.grant(bridge, ussr, canal.name(), germany, true);
    assertThat(Passages.mayUse(data, germany, canal)).isTrue();
    assertThat(Passages.mayUse(data, germany, route)).isFalse();
    final Unit uboat = create(data, a14, germany, "submarine", 1).get(0);
    final IDelegateBridge germanBridge = bridge(data, germany, 0);
    remote(germanBridge);
    data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
    moves.setDelegateBridgeAndPlayer(germanBridge);
    assertThat(moves.performMove(new MoveDescription(List.of(uboat), around))).isEmpty();
    assertThat(a9.getUnits()).contains(uboat);
    relate(data, germany, ussr, "War");
    assertThat(Passages.mayUse(data, germany, canal)).isFalse();
    Passages.grant(bridge, ussr, canal.name(), germany, false);
    assertThat(Passages.grants(ussr, canal, germany)).isFalse();
  }

  private static void setIncome(final GameData data, final GamePlayer player, final int income) {
    setShortfall(data, player.getName(), 0);
    setShortfall(data, player.getName(), StagedTechnology.income(data, player) - income);
  }

  private static List<String> objectivesMet(final GamePlayer nation) {
    return PlayerAttachment.get(nation).getObjectivesMet();
  }

  private static Objectives.Objective objective(final GamePlayer nation, final String name) {
    return Objectives.of(nation).stream()
        .filter(o -> o.name().equals(name))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Rule 3.3: strategic objectives score while completed, at war or not; the points that cannot be
   * taken away; Rapid Industrialization at the start of the Soviet turn; Festung Europa at the end
   * of German non-combat movement; Pacific Expansion lost only when an Enemy Alliance holds all of
   * Manchukuo; the extra Strategic Naval and Rail Movements.
   */
  @Test
  void strategicObjectivesScoreVictoryPoints() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Objectives.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer usa = player(germany, "USA");
    final GamePlayer ussr = player(germany, "USSR");
    final GamePlayer japan = player(germany, "Japan");
    final int britishNaval = StrategicNaval.capacity(data, britain);
    final int usaNaval = StrategicNaval.capacity(data, usa);
    final int sovietNaval = StrategicNaval.capacity(data, ussr);
    final int asiaRail = StrategicRail.capacity(data, ussr, "Asia");
    data.getSequence().setRoundAndStep(1, "Combat Move", germany);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    Objectives.update(bridge, false);

    // Great Britain and the USA begin with a completed objective, at peace
    assertThat(objectivesMet(britain)).containsExactly("The Sun Never Sets");
    assertThat(objectivesMet(usa)).contains("Sphere of Influence");
    assertThat(VictoryPoints.of(data, britain)).isEqualTo(2);
    assertThat(StrategicNaval.capacity(data, britain)).isEqualTo(britishNaval + 1);
    assertThat(StrategicNaval.capacity(data, usa)).isEqualTo(usaNaval + 1);
    assertThat(VictoryPoints.of(data, germany)).isZero();

    // Rapid Industrialization counts as at the start of the Soviet Player Turn
    assertThat(objectivesMet(ussr)).doesNotContain("Rapid Industrialization");
    data.getSequence().setRoundAndStep(1, "Politics", ussr);
    Objectives.update(bridge(data, ussr, 0), false);
    assertThat(objectivesMet(ussr)).contains("Rapid Industrialization");

    // Lebensraum: 3 Soviet cities; one of its 2 points cannot be taken away
    data.getSequence().setRoundAndStep(1, "Combat", germany);
    seize(data, germany, "Kiev", "Leningrad", "Moscow");
    Objectives.update(bridge, true);
    final Objectives.Objective lebensraum = objective(germany, "Lebensraum");
    assertThat(Objectives.points(lebensraum)).isEqualTo(2);
    seize(data, ussr, "Moscow");
    Objectives.update(bridge, true);
    assertThat(Objectives.isMet(lebensraum)).isFalse();
    assertThat(Objectives.points(lebensraum)).isEqualTo(1);
    assertThat(objectivesMet(ussr))
        .as("still as at the start of the Soviet turn")
        .contains("Rapid Industrialization");

    // Festung Europa: checked at the end of German non-combat movement
    for (final String z :
        List.of(
            "Denmark",
            "Western Germany",
            "Netherlands",
            "Belgium",
            "Picardy",
            "Normandy",
            "Aquitaine")) {
      create(data, territory(data, z), germany, "infantry", 1);
    }
    Objectives.update(bridge, true);
    assertThat(objectivesMet(germany)).doesNotContain("Festung Europa");
    data.getSequence().setRoundAndStep(1, "Non Combat Move", germany);
    Objectives.update(bridge, true);
    assertThat(objectivesMet(germany)).contains("Festung Europa");
    assertThat(VictoryPoints.of(data, germany)).isEqualTo(2);

    // Pacific Expansion: its bonuses; lost only when an Enemy Alliance holds all of Manchukuo
    seize(
        data,
        ussr,
        "South Sakhalin",
        "Northern Manchuria",
        "Western Manchuria",
        "Eastern Manchuria",
        "Rehe");
    Objectives.update(bridge, true);
    assertThat(objectivesMet(ussr)).contains("Pacific Expansion");
    assertThat(StrategicRail.capacity(data, ussr, "Asia")).isEqualTo(asiaRail + 1);
    assertThat(StrategicNaval.capacity(data, ussr)).isEqualTo(sovietNaval + 1);
    seize(data, japan, "South Sakhalin", "Rehe");
    Objectives.update(bridge, true);
    assertThat(objectivesMet(ussr)).contains("Pacific Expansion");
    seize(data, japan, "Northern Manchuria", "Western Manchuria", "Eastern Manchuria");
    Objectives.update(bridge, true);
    assertThat(objectivesMet(ussr)).doesNotContain("Pacific Expansion");
    assertThat(StrategicRail.capacity(data, ussr, "Asia")).isEqualTo(asiaRail);
  }

  /**
   * Rule 3.3: what strategic objectives place, at the end of the nation's Place Units step: Festung
   * Europa a Fortification or Coastal Artillery each turn, facing a border; Lebensraum two Minor
   * Factories once, in two cities; European Buffer Zone's Fortification waiting while Warsaw has
   * one; A World Power's Foreign Legion where France has held a land zone with an IPP value since
   * the turn began; One China's units; Soviet Technological Supremacy's units given to place at a
   * factory, one left unplaced waiting.
   */
  @Test
  void strategicObjectivesPlaceUnitsAndFacilities() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(ObjectivePlacements.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final GamePlayer ussr = player(germany, "USSR");
    final GamePlayer ccp = player(germany, "CCP");
    data.getSequence().setRoundAndStep(1, "Place Units", germany);
    final Player remote = mock(Player.class);
    final List<List<RecruitmentOption>> offered = new ArrayList<>();
    final Map<String, Function<List<RecruitmentOption>, RecruitmentOption>> answers =
        new HashMap<>();
    when(remote.chooseObjectivePlacement(any(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              final List<RecruitmentOption> options = invocation.getArgument(2);
              offered.add(options);
              final String question = invocation.getArgument(1);
              return answers.entrySet().stream()
                  .filter(e -> question.contains(e.getKey()))
                  .map(e -> e.getValue().apply(options))
                  .findFirst()
                  .orElse(null);
            });
    when(remote.selectBorderFacing(any(), any(), any()))
        .thenAnswer(invocation -> List.copyOf(invocation.getArgument(2, Collection.class)).get(0));
    final Function<GamePlayer, IDelegateBridge> bridgeOf =
        p -> {
          final IDelegateBridge b = bridge(data, p, 0);
          when(b.getRemotePlayer(any())).thenReturn(remote);
          return b;
        };
    final BiFunction<List<RecruitmentOption>, String, RecruitmentOption> pick =
        (options, type) ->
            options.stream()
                .filter(o -> o.getUnitType().getName().equals(type))
                .findFirst()
                .orElseThrow();
    final BiFunction<GamePlayer, String, Predicate<Unit>> of =
        (p, type) -> u -> u.isOwnedBy(p) && u.getType().getName().equals(type);
    final Predicate<Territory> always = t -> true;

    // Festung Europa: nothing until completed; then one of the two, each turn
    final IDelegateBridge german = bridgeOf.apply(germany);
    seize(data, germany, "Denmark", "Netherlands", "Belgium", "Picardy", "Normandy", "Aquitaine");
    ObjectivePlacements.place(german, germany, always);
    assertThat(offered).isEmpty();
    setMet(data, germany, "Festung Europa");
    final Territory normandy = territory(data, "Normandy");
    final Territory denmark = territory(data, "Denmark");
    answers.put(
        "Festung Europa",
        options -> pick.apply(options, "coastal_artillery").placing(List.of(normandy)));
    ObjectivePlacements.place(german, germany, always);
    final List<RecruitmentOption> festung = offered.get(0);
    assertThat(festung)
        .extracting(o -> o.getUnitType().getName())
        .containsExactly("fortification", "coastal_artillery");
    assertThat(pick.apply(festung, "fortification").getZones())
        .contains(normandy, denmark)
        .allMatch(t -> t.isOwnedBy(germany));
    final List<Unit> artillery =
        normandy.getUnitCollection().getMatches(of.apply(germany, "coastal_artillery"));
    assertThat(artillery).hasSize(1);
    assertThat(artillery.get(0).getBorderFacing()).isNotNull();
    assertThat(artillery.get(0).getBorderFacing().isWater()).isTrue();
    // without an answer, the first: a Fortification in Denmark
    answers.clear();
    ObjectivePlacements.place(german, germany, always);
    assertThat(denmark.getUnitCollection().countMatches(of.apply(germany, "fortification")))
        .isEqualTo(1);
    // the AI: Coastal Artillery when no enemy land units threaten any of them
    final RecruitmentOption ai = ProObjectivePlacement.choose(data, germany, festung);
    assertThat(ai.getUnitType().getName()).isEqualTo("coastal_artillery");
    assertThat(pick.apply(festung, "coastal_artillery").getZones()).containsAll(ai.getZones());

    // Lebensraum: a Minor Factory in two of the three Soviet cities, once
    setMet(data, germany, "Lebensraum");
    seize(data, germany, "Kiev", "Leningrad", "Moscow");
    offered.clear();
    ObjectivePlacements.place(german, germany, always);
    assertThat(offered.get(0).get(0).getZones())
        .containsExactly(
            territory(data, "Kiev"), territory(data, "Leningrad"), territory(data, "Moscow"));
    final Predicate<Unit> germanFactory = of.apply(germany, "factory_minor");
    assertThat(territory(data, "Kiev").getUnitCollection().countMatches(germanFactory))
        .isEqualTo(1);
    assertThat(territory(data, "Leningrad").getUnitCollection().countMatches(germanFactory))
        .isEqualTo(1);
    ObjectivePlacements.place(german, germany, always);
    assertThat(territory(data, "Moscow").getUnitCollection().countMatches(germanFactory)).isZero();
    assertThat(PlayerAttachment.get(germany).getObjectivesPlaced())
        .containsExactly("Lebensraum#place1");

    // European Buffer Zone: its Fortification waits while Warsaw has one
    final IDelegateBridge soviet = bridgeOf.apply(ussr);
    final Territory warsaw = territory(data, "Warsaw");
    final Territory romania = territory(data, "Central Romania");
    seize(data, ussr, "Warsaw", "Central Romania");
    create(data, warsaw, ussr, "fortification", 1);
    setMet(data, ussr, "European Buffer Zone");
    final int infantry = romania.getUnitCollection().countMatches(of.apply(ussr, "infantry"));
    ObjectivePlacements.place(soviet, ussr, always);
    assertThat(romania.getUnitCollection().countMatches(of.apply(ussr, "infantry")))
        .isEqualTo(infantry + 2);
    assertThat(warsaw.getUnitCollection().countMatches(of.apply(ussr, "fortification")))
        .isEqualTo(1);
    assertThat(PlayerAttachment.get(ussr).getObjectivesPlaced())
        .containsExactly("European Buffer Zone#place2");
    data.performChange(
        ChangeFactory.removeUnits(
            warsaw, warsaw.getUnitCollection().getMatches(of.apply(ussr, "fortification"))));
    ObjectivePlacements.place(soviet, ussr, always);
    assertThat(warsaw.getUnitCollection().countMatches(of.apply(ussr, "fortification")))
        .isEqualTo(1);
    assertThat(romania.getUnitCollection().countMatches(of.apply(ussr, "infantry")))
        .isEqualTo(infantry + 2);
    assertThat(PlayerAttachment.get(ussr).getObjectivesPlaced())
        .containsExactlyInAnyOrder("European Buffer Zone#place1", "European Buffer Zone#place2");

    // A World Power: a Foreign Legion in a land zone with an IPP value held since the turn began
    final Territory paris = territory(data, "Paris");
    setMet(data, france, "A World Power");
    offered.clear();
    ObjectivePlacements.place(bridgeOf.apply(france), france, t -> !t.equals(paris));
    final List<Territory> legion = offered.get(0).get(0).getZones();
    assertThat(legion)
        .isNotEmpty()
        .doesNotContain(paris)
        .allMatch(t -> t.isOwnedBy(france) && TerritoryAttachment.getProduction(t) > 0);
    assertThat(legion.get(0).getUnitCollection().countMatches(of.apply(france, "foreign_legion")))
        .isPositive();

    // One China: 3 Cavalry and 2 Infantry in Chinese land zones CCP holds, once
    setMet(data, ccp, "One China");
    offered.clear();
    final IDelegateBridge chinese = bridgeOf.apply(ccp);
    ObjectivePlacements.place(chinese, ccp, always);
    assertThat(offered).hasSize(2);
    assertThat(offered.get(0).get(0).getCount()).isEqualTo(3);
    assertThat(offered.get(0).get(0).getZones()).isNotEmpty().allMatch(t -> t.isOwnedBy(ccp));
    final Territory first = offered.get(0).get(0).getZones().get(0);
    final int cavalry = first.getUnitCollection().countMatches(of.apply(ccp, "cavalry"));
    ObjectivePlacements.place(chinese, ccp, always);
    assertThat(first.getUnitCollection().countMatches(of.apply(ccp, "cavalry"))).isEqualTo(cavalry);

    // Soviet Technological Supremacy: given to place at a factory; one left unplaced waits
    setMet(data, ussr, "Soviet Technological Supremacy");
    ObjectivePlacements.hand(soviet, ussr);
    ObjectivePlacements.hand(soviet, ussr);
    assertThat(ussr.getUnitCollection().countMatches(of.apply(ussr, "jet_fighter"))).isEqualTo(1);
    assertThat(ussr.getUnitCollection().countMatches(of.apply(ussr, "strategic_rocket")))
        .isEqualTo(1);
    data.performChange(
        ChangeFactory.removeUnits(
            ussr, ussr.getUnitCollection().getMatches(of.apply(ussr, "jet_fighter"))));
    ObjectivePlacements.place(soviet, ussr, always);
    assertThat(ussr.getUnitCollection().countMatches(of.apply(ussr, "strategic_rocket"))).isZero();
    assertThat(PlayerAttachment.get(ussr).getObjectivesPlaced())
        .contains("Soviet Technological Supremacy#place1")
        .doesNotContain("Soviet Technological Supremacy#place2");
    assertThat(PlayerAttachment.get(ussr).getObjectivesHanded()).isEmpty();
    ObjectivePlacements.hand(soviet, ussr);
    assertThat(ussr.getUnitCollection().countMatches(of.apply(ussr, "jet_fighter"))).isZero();
    assertThat(ussr.getUnitCollection().countMatches(of.apply(ussr, "strategic_rocket")))
        .isEqualTo(1);
  }

  /**
   * Rule 3.3's other bonuses: Kido Butai's cheaper Capital Ships, Rapid Industrialization's roll,
   * Winter War's technology stages (and Stage III waiting for its date), Triumph of Capitalism's
   * unit placed at a British factory, and Impero Italiano's permanent air Supply Path.
   */
  /**
   * Milestone 7 step 8a: Operation Barbarossa (rule 15.1), For the Motherland (15.3) and Slow
   * Mobilization (15.6).
   */
  @Test
  void combatAbilitiesOfGermanyTheUssrAndFrance() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Abilities.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final GamePlayer mongolia = player(germany, "Mongolia");
    final IDelegateBridge bridge = bridge(data, germany, 0);

    // Operation Barbarossa: +1 for German land and air units against Soviet defenders, -1 for
    // the Soviet defenders, in the German Combat Phase after Germany declares war on the USSR
    final Territory site =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(ussr))
            .findFirst()
            .orElseThrow();
    final List<Unit> german = new ArrayList<>();
    german.addAll(data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, germany));
    german.addAll(data.getUnitTypeList().getUnitTypeOrThrow("fighter").createTemp(1, germany));
    final List<Unit> soviet =
        new ArrayList<>(data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, ussr));
    final List<Unit> mongol =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, mongolia);
    final List<Unit> ships =
        data.getUnitTypeList().getUnitTypeOrThrow("destroyer").createTemp(1, germany);
    data.getSequence().setRoundAndStep(1, "Combat", germany);
    final List<Integer> before =
        List.of(
            strengthAgainst(data, german, soviet, site, true, german.get(0)),
            strengthAgainst(data, german, soviet, site, true, german.get(1)),
            strengthAgainst(data, soviet, german, site, false, soviet.get(0)),
            strengthAgainst(data, ships, soviet, site, true, ships.get(0)));
    declareWar(data, germany, ussr);
    assertThat(strengthAgainst(data, german, soviet, site, true, german.get(0)))
        .as("war without Germany's declaration")
        .isEqualTo(before.get(0));
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(germany), List.of(ussr), "declaredWarOn"));
    assertThat(strengthAgainst(data, german, soviet, site, true, german.get(0)))
        .isEqualTo(before.get(0) + 1);
    assertThat(strengthAgainst(data, german, soviet, site, true, german.get(1)))
        .isEqualTo(before.get(1) + 1);
    assertThat(strengthAgainst(data, soviet, german, site, false, soviet.get(0)))
        .isEqualTo(before.get(2) - 1);
    assertThat(strengthAgainst(data, ships, soviet, site, true, ships.get(0)))
        .as("not naval units")
        .isEqualTo(before.get(3));
    final List<Unit> mixed = new ArrayList<>(soviet);
    mixed.addAll(mongol);
    assertThat(strengthAgainst(data, german, mixed, site, true, german.get(0)))
        .as("any Soviet defender")
        .isEqualTo(before.get(0) + 1);
    assertThat(strengthAgainst(data, mixed, german, site, false, mongol.get(0)))
        .as("only Soviet units take the -1")
        .isEqualTo(strengthAgainst(data, mongol, List.of(), site, false, mongol.get(0)));
    assertThat(strengthAgainst(data, german, mongol, site, true, german.get(0)))
        .as("no Soviet defender")
        .isEqualTo(before.get(0));
    data.getSequence().setRoundAndStep(1, "Combat", ussr);
    assertThat(strengthAgainst(data, soviet, german, site, true, soviet.get(0)))
        .as("the Soviet attack in its own turn")
        .isEqualTo(strengthAgainst(data, soviet, List.of(), site, true, soviet.get(0)));
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(ussr), List.of(germany), "declaredWarOn"));
    data.getSequence().setRoundAndStep(1, "Combat", germany);
    assertThat(strengthAgainst(data, german, soviet, site, true, german.get(0)))
        .as("the USSR declared war first")
        .isEqualTo(before.get(0));
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(ussr), List.of(), "declaredWarOn"));
    Abilities.atStepStart(bridge);
    assertThat(Abilities.recorded(germany, "Operation Barbarossa")).contains("1");
    data.getSequence().setRoundAndStep(2, "Combat", germany);
    assertThat(strengthAgainst(data, german, soviet, site, true, german.get(0)))
        .as("once per game")
        .isEqualTo(before.get(0));

    // the USSR's next Player Turn: at most one German-possessed land zone attacked
    final List<Territory[]> fronts = new ArrayList<>();
    final Set<Territory> taken = new HashSet<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater()
          || !Set.of("Poland", "Estonia", "Latvia", "Lithuania", "Romania", "Finland")
              .contains(t.getOwner().getName())
          || taken.contains(t)) {
        continue;
      }
      final Optional<Territory> next =
          data.getMap().getNeighbors(t).stream()
              .filter(n -> !n.isWater() && n.isOwnedBy(ussr) && !taken.contains(n))
              .findFirst();
      if (next.isPresent() && fronts.size() < 2) {
        fronts.add(new Territory[] {t, next.get()});
        taken.add(t);
        taken.add(next.get());
      }
    }
    assertThat(fronts).hasSize(2);
    for (final Territory[] f : fronts) {
      data.performChange(ChangeFactory.changeOwner(f[0], germany));
      data.performChange(
          ChangeFactory.removeUnits(
              f[0], f[0].getMatches(Matches.unitIsInfrastructure().negate())));
    }
    final List<Unit> first = create(data, fronts.get(0)[1], ussr, "infantry", 1);
    final List<Unit> second = create(data, fronts.get(1)[1], ussr, "infantry", 1);
    final MoveDescription intoFirst =
        new MoveDescription(first, new Route(fronts.get(0)[1], fronts.get(0)[0]));
    final MoveDescription intoSecond =
        new MoveDescription(second, new Route(fronts.get(1)[1], fronts.get(1)[0]));
    data.getSequence().setRoundAndStep(1, "Combat Move", ussr);
    Abilities.atStepStart(bridge(data, ussr, 0));
    assertThat(Abilities.recorded(germany, "Operation Barbarossa#zones").orElse(""))
        .startsWith("1|")
        .contains(fronts.get(0)[0].getName())
        .contains(fronts.get(1)[0].getName());
    final MoveValidator combat = new MoveValidator(data, false);
    assertThat(Barbarossa.moveError(data, ussr, first, intoFirst.getRoute())).isNull();
    data.performChange(ChangeFactory.changeOwner(fronts.get(0)[0], ussr));
    assertThat(combat.validateMove(intoSecond, ussr, List.of()).getError())
        .contains("Operation Barbarossa");
    data.getSequence().setRoundAndStep(2, "Combat Move", ussr);
    assertThat(Barbarossa.moveError(data, ussr, second, intoSecond.getRoute()))
        .as("only its next Player Turn")
        .isNull();

    // For the Motherland: units 1 IPP less in the first Production Phase at war with a Major Power
    final GameData fresh = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer soviets = player(fresh.getPlayerList().getPlayerId("Germany"), "USSR");
    final GamePlayer germans = fresh.getPlayerList().getPlayerId("Germany");
    final Resource pus = fresh.getResourceList().getResourceOrThrow("PUs");
    final Function<GamePlayer, Map<String, Integer>> prices =
        p -> {
          final Map<String, Integer> out = new HashMap<>();
          p.getProductionFrontier()
              .getRules()
              .forEach(r -> out.put(r.getAnyResultKey().getName(), r.getCosts().getInt(pus)));
          return out;
        };
    final IDelegateBridge sovietBridge = bridge(fresh, soviets, 0);
    fresh.getSequence().setRoundAndStep(1, "Production", soviets);
    final Map<String, Integer> full = prices.apply(soviets);
    WarDiscount.purchaseStart(sovietBridge, soviets);
    assertThat(prices.apply(soviets)).as("at peace").isEqualTo(full);
    declareWar(fresh, germans, soviets);
    WarDiscount.purchaseStart(sovietBridge, soviets);
    final Map<String, Integer> cheaper = prices.apply(soviets);
    assertThat(cheaper.keySet()).isEqualTo(full.keySet());
    if (full.containsKey("militia")) {
      assertThat(cheaper.get("militia")).isEqualTo(full.get("militia") - 1);
    }
    assertThat(cheaper.get("infantry")).isEqualTo(full.get("infantry") - 1);
    assertThat(cheaper.get("fighter")).isEqualTo(full.get("fighter") - 1);
    for (final String facility : List.of("factory_minor", "airbase")) {
      if (full.containsKey(facility)) {
        assertThat(cheaper.get(facility)).as(facility).isEqualTo(full.get(facility));
      }
    }
    WarDiscount.purchaseEnd(sovietBridge, soviets);
    assertThat(prices.apply(soviets)).isEqualTo(full);
    fresh.getSequence().setRoundAndStep(2, "Production", soviets);
    WarDiscount.purchaseStart(sovietBridge, soviets);
    assertThat(prices.apply(soviets)).as("only the first").isEqualTo(full);

    // For the Motherland: Soviet Militia attack at 1, in Soviet Home Country, paired 1:1
    final UnitType militia = fresh.getUnitTypeList().getUnitTypeOrThrow("militia");
    assertThat(militia.getUnitAttachment().getAttack(soviets)).isEqualTo(1);
    assertThat(militia.getUnitAttachment().getAttack(germans)).isZero();
    final Unit sovietMilitia = militia.createTemp(1, soviets).get(0);
    assertThat(Matches.unitCanNotMoveDuringCombatMove().test(sovietMilitia)).isFalse();
    assertThat(Matches.unitCanNotMoveDuringCombatMove().test(militia.createTemp(1, germans).get(0)))
        .isTrue();
    Territory home = null;
    Territory from = null;
    for (final Territory t : fresh.getMap().getTerritories()) {
      if (t.isWater() || !t.isOwnedBy(soviets) || !PlayerAttachment.isHomeCountry(soviets, t)) {
        continue;
      }
      final Optional<Territory> n =
          fresh.getMap().getNeighbors(t).stream()
              .filter(x -> !x.isWater() && x.isOwnedBy(soviets))
              .filter(x -> PlayerAttachment.isHomeCountry(soviets, x))
              .findFirst();
      if (n.isPresent()) {
        home = t;
        from = n.get();
        break;
      }
    }
    assertThat(home).isNotNull();
    fresh.performChange(ChangeFactory.changeOwner(home, germans));
    fresh.performChange(
        ChangeFactory.removeUnits(home, home.getMatches(Matches.unitIsInfrastructure().negate())));
    final List<Unit> pair = create(fresh, from, soviets, "militia", 2);
    final List<Unit> regular = create(fresh, from, soviets, "infantry", 1);
    fresh.getSequence().setRoundAndStep(1, "Combat Move", soviets);
    assertThat(PairedAttacks.moveError(fresh, soviets, pair, new Route(from, home)))
        .contains("paired 1:1");
    final List<Unit> one = List.of(pair.get(0), regular.get(0));
    assertThat(PairedAttacks.moveError(fresh, soviets, one, new Route(from, home))).isNull();
    final MoveValidator sovietCombat = new MoveValidator(fresh, false);
    assertThat(
            sovietCombat
                .validateMove(new MoveDescription(one, new Route(from, home)), soviets, List.of())
                .getError())
        .isNull();
    create(fresh, home, soviets, "infantry", 1);
    assertThat(PairedAttacks.moveError(fresh, soviets, pair.subList(0, 1), new Route(from, home)))
        .as("paired with the infantry already there")
        .isNull();
    assertThat(PairedAttacks.moveError(fresh, soviets, pair, new Route(from, home)))
        .contains("paired 1:1");
    final UndoableMove brought = new UndoableMove(regular, new Route(from, home));
    final UndoableMove paired = new UndoableMove(pair.subList(0, 1), new Route(from, home));
    PairedAttacks.addDependencies(soviets, paired, List.of(brought));
    assertThat(brought.getCanUndo()).as("the pairing move first").isFalse();
    final Territory own = from;
    final Territory friendly =
        fresh.getMap().getNeighbors(own).stream()
            .filter(x -> !x.isWater() && x.isOwnedBy(soviets))
            .findFirst()
            .orElseThrow();
    assertThat(PairedAttacks.moveError(fresh, soviets, one, new Route(own, friendly)))
        .as("only to attack")
        .contains("only to attack");

    // Slow Mobilization: no French land attack into German or Italian Home Country until France
    // has started and ended a Player Turn at war
    final GameData french = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer france = player(french.getPlayerList().getPlayerId("Germany"), "France");
    final GamePlayer reich = french.getPlayerList().getPlayerId("Germany");
    final GamePlayer italy = player(reich, "Italy");
    Territory border = null;
    Territory base = null;
    for (final Territory t : french.getMap().getTerritories()) {
      if (t.isWater() || !t.isOwnedBy(reich) || !PlayerAttachment.isHomeCountry(reich, t)) {
        continue;
      }
      final Optional<Territory> n =
          french.getMap().getNeighbors(t).stream()
              .filter(x -> !x.isWater() && x.isOwnedBy(france))
              .findFirst();
      if (n.isPresent()) {
        border = t;
        base = n.get();
        break;
      }
    }
    assertThat(border).isNotNull();
    final List<Unit> poilus = create(french, base, france, "infantry", 1);
    final Route over = new Route(base, border);
    final IDelegateBridge frenchBridge = bridge(french, france, 0);
    final Territory italian =
        french.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(italy))
            .filter(t -> PlayerAttachment.isHomeCountry(italy, t))
            .findFirst()
            .orElseThrow();
    assertThat(SlowMobilization.closed(france, italian)).as("at peace: a border clash").isFalse();
    french.getSequence().setRoundAndStep(1, "Politics", france);
    Abilities.atStepStart(frenchBridge);
    declareWar(french, france, reich);
    declareWar(french, france, italy);
    assertThat(SlowMobilization.closed(france, italian)).isTrue();
    french.getSequence().setRoundAndStep(1, "Combat Move", france);
    assertThat(
            new MoveValidator(french, false)
                .validateMove(new MoveDescription(poilus, over), france, List.of())
                .getError())
        .contains("Slow Mobilization");
    french.getSequence().setRoundAndStep(1, "Collect Income", france);
    Abilities.atStepStart(frenchBridge);
    assertThat(SlowMobilization.closed(france, border)).as("war declared during the turn").isTrue();
    french.getSequence().setRoundAndStep(2, "Politics", france);
    Abilities.atStepStart(frenchBridge);
    french.getSequence().setRoundAndStep(2, "Collect Income", france);
    Abilities.atStepStart(frenchBridge);
    assertThat(Abilities.recorded(france, "Slow Mobilization")).contains("mobilized");
    assertThat(SlowMobilization.closed(france, border)).isFalse();
    assertThat(SlowMobilization.moveError(france, poilus, over)).isNull();
  }

  /**
   * Milestone 7 step 8b: Japan's Dug in Defense, Destroyer Transports, Kamikaze and Surprise Attack
   * (rule 15.4).
   */
  @Test
  void combatAbilitiesOfJapan() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Abilities.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = player(japan, "USA");
    final GamePlayer britain = player(japan, "Great_Britain");
    final GamePlayer ussr = player(japan, "USSR");

    // Dug in Defense: +1 for Japanese infantry-class units defending in Home Country, on top of
    // a city's +1 (outside rule 0.5)
    final Territory home =
        PlayerAttachment.get(japan).getHomeCountry().stream()
            .filter(t -> !t.isWater())
            .filter(
                t ->
                    TerritoryEffectHelper.getEffects(t).stream()
                        .anyMatch(e -> e.getName().equals("Dug in Defense")))
            .filter(
                t ->
                    TerritoryEffectHelper.getEffects(t).stream()
                        .anyMatch(e -> e.getName().equals("city")))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final List<TerritoryEffect> withDugIn = new ArrayList<>(TerritoryEffectHelper.getEffects(home));
    final List<TerritoryEffect> without =
        withDugIn.stream().filter(e -> !e.getName().equals("Dug in Defense")).toList();
    final Unit japaneseInfantry =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, japan).get(0);
    final Unit japaneseFighter =
        data.getUnitTypeList().getUnitTypeOrThrow("fighter").createTemp(1, japan).get(0);
    final Unit sovietInfantry =
        data.getUnitTypeList().getUnitTypeOrThrow("infantry").createTemp(1, ussr).get(0);
    for (final Unit u : List.of(japaneseInfantry, japaneseFighter, sovietInfantry)) {
      final int bonus =
          defenseIn(data, List.of(u), home, withDugIn, 0, u)
              - defenseIn(data, List.of(u), home, without, 0, u);
      assertThat(bonus).as(u.toString()).isEqualTo(u == japaneseInfantry ? 1 : 0);
    }
    assertThat(
            TerritoryEffectHelper.getEffects(home).size() > 1
                && defenseIn(data, List.of(japaneseInfantry), home, without, 0, japaneseInfantry)
                    > defenseIn(
                        data, List.of(japaneseInfantry), home, List.of(), 0, japaneseInfantry))
        .as("the city gives its own bonus too (" + home.getName() + ")")
        .isTrue();

    // Destroyer Transports: a Japanese Destroyer carries one Marine, with 1 movement less
    final UnitType destroyerType = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    final UnitType marinesType = data.getUnitTypeList().getUnitTypeOrThrow("marines");
    assertThat(destroyerType.getUnitAttachment().getTransportCapacity(japan))
        .isEqualTo(marinesType.getUnitAttachment().getTransportCost());
    assertThat(destroyerType.getUnitAttachment().getTransportCapacity(britain)).isLessThan(1);
    final Territory sea =
        data.getMap().getNeighbors(home).stream()
            .filter(Territory::isWater)
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final Unit destroyer = create(data, sea, japan, "destroyer", 1).get(0);
    final Unit marine = create(data, sea, japan, "marines", 1).get(0);
    final Unit infantry = create(data, sea, japan, "infantry", 1).get(0);
    final Unit britishDestroyer = create(data, sea, britain, "destroyer", 1).get(0);
    assertThat(DestroyerTransports.mayCarry(destroyer, marine)).isTrue();
    assertThat(DestroyerTransports.mayCarry(destroyer, infantry)).isFalse();
    assertThat(DestroyerTransports.isTransport(destroyer)).isTrue();
    assertThat(DestroyerTransports.isTransport(britishDestroyer)).isFalse();
    assertThat(Matches.unitIsSeaTransport().test(destroyer)).isTrue();
    assertThat(Matches.unitIsSeaTransport().test(britishDestroyer)).isFalse();
    final int movement = destroyerType.getUnitAttachment().getMovement(japan);
    final Function<Integer, Route> seaRoute =
        length ->
            data.getMap().getTerritories().stream()
                .filter(Territory::isWater)
                .filter(
                    t -> data.getMap().getDistance(sea, t, Matches.territoryIsWater()) == length)
                .min(Comparator.comparing(Territory::getName))
                .flatMap(t -> data.getMap().getRoute(sea, t, Matches.territoryIsWater()))
                .orElseThrow();
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    assertThat(DestroyerTransports.moveError(japan, List.of(destroyer), seaRoute.apply(movement)))
        .as("empty")
        .isNull();
    data.performChange(
        ChangeFactory.unitPropertyChange(marine, destroyer, Unit.PropertyName.TRANSPORTED_BY));
    assertThat(DestroyerTransports.movementPenalty(destroyer)).isOne();
    assertThat(
            DestroyerTransports.moveError(
                japan, List.of(destroyer, marine), seaRoute.apply(movement)))
        .contains("Destroyer Transports");
    assertThat(
            DestroyerTransports.moveError(
                japan, List.of(destroyer, marine), seaRoute.apply(movement - 1)))
        .isNull();
    data.performChange(
        ChangeFactory.unitPropertyChange(marine, null, Unit.PropertyName.TRANSPORTED_BY));
    data.performChange(
        ChangeFactory.unitPropertyChange(
            destroyer, new ArrayList<>(List.of(marine)), Unit.PropertyName.UNLOADED));
    assertThat(DestroyerTransports.moveError(japan, List.of(destroyer), seaRoute.apply(1)))
        .contains("after unloading");

    kamikazes(GameParser.parse(xml, false).orElseThrow());
    surpriseAttacks();
  }

  /** Rule 15.4 Kamikaze: availability, targets, hits, both sides and the AI. */
  private void kamikazes(final GameData data) {
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = player(japan, "USA");
    final GamePlayer britain = player(japan, "Great_Britain");
    final Resource kamikaze = data.getResourceList().getResourceOrThrow("Kamikaze");
    final Abilities.Ability ability = Abilities.of(japan, "kamikaze").get(0);
    final List<String> zones = ability.list("zones");
    assertThat(zones).hasSize(36).contains("P7", "P15", "P16");
    assertThat(ability.list("defend")).containsExactly("P7", "P15", "P16");
    final Territory p16 = territory(data, "P16");
    final Territory far =
        data.getMap().getTerritories().stream()
            .filter(Territory::isWater)
            .filter(t -> !zones.contains(t.getName()))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    declareWar(data, japan, usa);
    final List<Unit> before = new ArrayList<>(p16.getUnits());
    final Unit battleship = create(data, p16, usa, "battleship", 1).get(0);
    final Unit usDestroyer = create(data, p16, usa, "destroyer", 1).get(0);
    final Unit submarine = create(data, p16, usa, "submarine", 1).get(0);
    final Unit farShip = create(data, far, usa, "battleship", 1).get(0);
    final IDelegateBridge bridge = bridge(data, japan, 0);
    final Player remote = remote(bridge);
    final List<Map<Territory, Collection<Unit>>> offered = new ArrayList<>();
    final List<Unit> chosen = new ArrayList<>(List.of(battleship));
    when(remote.selectKamikazeSuicideAttacks(any()))
        .thenAnswer(
            i -> {
              offered.add(i.getArgument(0));
              final IntegerMap<Resource> one = new IntegerMap<>();
              one.put(kamikaze, 1);
              final Map<Territory, Map<Unit, IntegerMap<Resource>>> out = new HashMap<>();
              out.put(p16, Map.of(chosen.get(0), one));
              return out;
            });
    data.getSequence().setRoundAndStep(1, "Combat", japan);
    Abilities.atStepStart(bridge);
    assertThat(japan.getResources().getQuantity(kamikaze))
        .as("not before the USA has reached Wartime Income")
        .isZero();
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(usa), true, "wartimeIncomeReached"));
    Abilities.atStepStart(bridge);
    assertThat(japan.getResources().getQuantity(kamikaze)).isEqualTo(2);

    // Japan's turn, a roll of 1: the ship Japan chose is hit (a Capital Ship is damaged)
    Kamikaze.atBattleStart(bridge, new BattleTracker());
    assertThat(offered).hasSize(1);
    assertThat(offered.get(0)).containsKey(p16).doesNotContainKey(far);
    assertThat(offered.get(0).get(p16))
        .contains(battleship, usDestroyer)
        .doesNotContain(submarine, farShip);
    assertThat(
            p16.getUnits().stream()
                .filter(Matches.unitIsOwnedBy(usa))
                .anyMatch(
                    u -> u.getHits() == 1 || u.getType().getName().equals("battleship_damaged")))
        .isTrue();
    assertThat(japan.getResources().getQuantity(kamikaze)).isOne();
    assertThat(Abilities.recorded(japan, "Kamikaze")).contains("1");
    assertThat(Abilities.recorded(japan, "Kamikaze#round")).contains("1:1");

    // a roll of 10 misses (the damaged battleship is a new unit)
    assertThat(p16.getUnitCollection().contains(battleship)).isFalse();
    chosen.set(0, usDestroyer);
    final List<String> fleet = fleet(p16, usa);
    final IDelegateBridge ten = bridge(data, japan, 9);
    final Player tenRemote = remote(ten);
    when(tenRemote.selectKamikazeSuicideAttacks(any()))
        .thenAnswer(i -> remote.selectKamikazeSuicideAttacks(i.getArgument(0)));
    Kamikaze.atBattleStart(ten, new BattleTracker());
    assertThat(fleet(p16, usa)).isEqualTo(fleet);
    assertThat(japan.getResources().getQuantity(kamikaze)).isZero();
    Abilities.atStepStart(bridge);
    assertThat(japan.getResources().getQuantity(kamikaze)).as("2 a Calendar Turn").isZero();

    // round 2, a roll of 5: the owner chooses the ship hit
    data.getSequence().setRoundAndStep(2, "Combat", japan);
    Abilities.atStepStart(bridge);
    assertThat(japan.getResources().getQuantity(kamikaze)).isEqualTo(2);
    final IDelegateBridge five = bridge(data, japan, 4);
    final Player fiveRemote = remote(five);
    when(fiveRemote.selectKamikazeSuicideAttacks(any()))
        .thenAnswer(i -> remote.selectKamikazeSuicideAttacks(i.getArgument(0)));
    Kamikaze.atBattleStart(five, new BattleTracker());
    assertThat(fleet(p16, usa)).isNotEqualTo(fleet);
    assertThat(Abilities.recorded(japan, "Kamikaze")).contains("3");

    // the AI: its own turn, the valuable ships
    final Map<Territory, Collection<Unit>> possible =
        Map.of(p16, p16.getMatches(Matches.unitIsOwnedBy(usa).and(Matches.unitIsSea())));
    assertThat(Kamikaze.aiChoose(japan, possible)).isPresent();
    assertThat(Kamikaze.aiChoose(britain, possible)).isEmpty();

    // the total: 6
    data.performChange(Abilities.recordChange(japan, "Kamikaze", "6"));
    data.getSequence().setRoundAndStep(3, "Combat", japan);
    Abilities.atStepStart(bridge);
    assertThat(japan.getResources().getQuantity(kamikaze)).isZero();
    data.performChange(Abilities.recordChange(japan, "Kamikaze", "3"));
    Abilities.atStepStart(bridge);
    assertThat(japan.getResources().getQuantity(kamikaze)).isEqualTo(2);

    // defending: an American attack on Japanese ships next to Japan's Home Country
    final Territory from =
        data.getMap().getNeighbors(p16).stream()
            .filter(Territory::isWater)
            .filter(t -> !t.anyUnitsMatch(Matches.unitIsOwnedBy(japan)))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final List<Unit> attackers = create(data, from, usa, "battleship", 1);
    if (before.stream().noneMatch(Matches.unitIsOwnedBy(japan))) {
      create(data, p16, japan, "destroyer", 1);
    }
    final IDelegateBridge usBridge = bridge(data, usa, 0);
    final Player usRemote = remote(usBridge);
    offered.clear();
    when(usRemote.selectKamikazeSuicideAttacks(any()))
        .thenAnswer(i -> remote.selectKamikazeSuicideAttacks(i.getArgument(0)));
    chosen.set(0, attackers.get(0));
    final MoveDelegate moves = combatMove(data, usBridge, usa);
    assertThat(moves.performMove(new MoveDescription(attackers, new Route(from, p16)))).isEmpty();
    data.getSequence().setRoundAndStep(3, "Combat", usa);
    Kamikaze.atBattleStart(usBridge, data.getBattleDelegate().getBattleTracker());
    assertThat(offered).hasSize(1);
    assertThat(offered.get(0).get(p16)).contains(attackers.get(0)).doesNotContain(battleship);
  }

  private static List<String> fleet(final Territory t, final GamePlayer owner) {
    return t.getMatches(Matches.unitIsOwnedBy(owner)).stream()
        .map(u -> u.getType().getName() + ":" + u.getHits())
        .sorted()
        .toList();
  }

  /** Japan's declaration of war on {@code on}. */
  private static PoliticalActionAttachment warOn(final GamePlayer japan, final GamePlayer on) {
    return PoliticalActionAttachment.getPoliticalActionAttachments(japan).stream()
        .filter(
            a ->
                a.getRelationshipChanges().stream()
                    .anyMatch(
                        c ->
                            Set.of(c.player1, c.player2).equals(Set.of(japan, on))
                                && Matches.relationshipTypeIsAtWar().test(c.relationshipType)))
        .min(Comparator.comparing(PoliticalActionAttachment::getName))
        .orElseThrow();
  }

  /** Rule 15.4 Surprise Attack. */
  private void surpriseAttacks() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer usa = player(japan, "USA");
    final GamePlayer britain = player(japan, "Great_Britain");
    assertThat(japan.isAtWar(usa)).isFalse();
    // a sea zone beside an American land zone, a city if there is one
    Territory land = null;
    Territory sea = null;
    for (final Territory t :
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(usa))
            .sorted(
                Comparator.comparing(
                        (Territory t) ->
                            TerritoryEffectHelper.getEffects(t).stream()
                                .noneMatch(
                                    e -> TerritoryEffectAttachment.get(e).getMaxBattleRounds() > 0))
                    .thenComparing(Territory::getName))
            .toList()) {
      final Optional<Territory> water =
          data.getMap().getNeighbors(t).stream()
              .filter(Territory::isWater)
              .min(Comparator.comparing(Territory::getName));
      if (water.isPresent()) {
        land = t;
        sea = water.get();
        break;
      }
    }
    assertThat(sea).isNotNull();
    final Territory zone = sea;
    final Territory landing = land;
    final List<Unit> american = new ArrayList<>(create(data, zone, usa, "destroyer", 1));
    american.addAll(create(data, zone, usa, "battleship", 1));
    final Unit fighter = create(data, zone, japan, "fighter", 1).get(0);
    final Territory other =
        data.getMap().getTerritories().stream()
            .filter(Territory::isWater)
            .filter(t -> !t.equals(zone))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final Unit elsewhere = create(data, other, japan, "fighter", 1).get(0);
    final IDelegateBridge bridge = bridge(data, japan, 0);
    final Player remote = remote(bridge);
    when(remote.chooseCivilWarZone(
            eq(japan), eq(CivilWarChoice.SURPRISE_ATTACK), anyString(), any()))
        .thenAnswer(
            i -> {
              assertThat(i.getArgument(3, List.class)).contains(zone, landing);
              return zone;
            });
    when(remote.chooseCivilWarZone(
            eq(japan), eq(CivilWarChoice.SURPRISE_LANDING), anyString(), any()))
        .thenReturn(landing);
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    Declarations.declare(bridge, japan, warOn(japan, usa));
    assertThat(japan.isAtWar(usa)).isTrue();
    assertThat(Abilities.recorded(japan, "Surprise Attack"))
        .contains("1|" + zone.getName() + "|" + landing.getName());

    // first strike for its aircraft there, on the first round
    assertThat(Matches.unitIsFirstStrike(1).test(fighter)).isTrue();
    assertThat(Matches.unitIsFirstStrike(2).test(fighter)).isFalse();
    assertThat(Matches.unitIsFirstStrike(1).test(elsewhere)).isFalse();
    // Enemy units -1 on the first round
    final Unit usDestroyer = american.get(0);
    final List<TerritoryEffect> effects = new ArrayList<>(TerritoryEffectHelper.getEffects(zone));
    assertThat(
            defenseIn(data, american, zone, effects, 2, usDestroyer)
                - defenseIn(data, american, zone, effects, 1, usDestroyer))
        .isOne();
    assertThat(
            defenseIn(data, american, other, effects, 2, usDestroyer)
                - defenseIn(data, american, other, effects, 1, usDestroyer))
        .isZero();
    // the AI's estimates count it too: its strength estimate and the quick battle estimate
    final List<Unit> attacking = List.of(fighter);
    final double surprised = ProBattleUtils.estimateStrength(zone, american, attacking, false);
    final int quick =
        strongest(quickEstimate(japan, usa, zone, attacking, american).defenders(), false);
    data.getSequence().setRoundAndStep(1, "Combat Move", usa);
    assertThat(ProBattleUtils.estimateStrength(zone, american, attacking, false))
        .isGreaterThan(surprised);
    assertThat(strongest(quickEstimate(japan, usa, zone, attacking, american).defenders(), false))
        .isEqualTo(quick + 1);
    data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    // no scrambling, no facility anti-aircraft fire, no round limit
    assertThat(SurpriseAttack.noScramble(data, zone)).isTrue();
    assertThat(SurpriseAttack.noScramble(data, landing)).isTrue();
    assertThat(SurpriseAttack.noScramble(data, other)).isFalse();
    assertThat(SurpriseAttack.inPortAttack(data, zone, landing)).isTrue();
    assertThat(SurpriseAttack.noRoundLimit(data, landing, japan)).isTrue();
    if (TerritoryEffectHelper.getEffects(landing).stream()
        .anyMatch(e -> TerritoryEffectAttachment.get(e).getMaxBattleRounds() > 0)) {
      assertThat(
              new MustFightBattle(landing, japan, data, new BattleTracker()).isRoundLimitRetreat())
          .isFalse();
    }
    // +1 movement for its ships (and aircraft from Carriers) to reach the zone
    final UnitType destroyerType = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    final Unit destroyer = destroyerType.createTemp(1, japan).get(0);
    final int movement = destroyerType.getUnitAttachment().getMovement(japan);
    final Optional<Route> longer =
        data.getMap().getTerritories().stream()
            .filter(Territory::isWater)
            .filter(
                t -> data.getMap().getDistance(t, zone, Matches.territoryIsWater()) == movement + 1)
            .min(Comparator.comparing(Territory::getName))
            .flatMap(t -> data.getMap().getRoute(t, zone, Matches.territoryIsWater()));
    if (longer.isPresent()) {
      assertThat(Matches.unitHasEnoughMovementForRoute(longer.get()).test(destroyer)).isTrue();
      data.getSequence().setRoundAndStep(1, "Combat Move", usa);
      assertThat(Matches.unitHasEnoughMovementForRoute(longer.get()).test(destroyer)).isFalse();
      data.getSequence().setRoundAndStep(1, "Combat Move", japan);
    }
    final Route oneStep =
        new Route(
            data.getMap().getNeighbors(zone).stream()
                .filter(Territory::isWater)
                .min(Comparator.comparing(Territory::getName))
                .orElseThrow(),
            zone);
    assertThat(SurpriseAttack.movementBonus(destroyer, oneStep, oneStep::getStart)).isOne();
    assertThat(SurpriseAttack.movementBonus(fighter, oneStep, () -> landing)).isZero();
    assertThat(SurpriseAttack.movementBonus(fighter, oneStep, oneStep::getStart)).isOne();
    // the AI: the valuable Enemy units near its ships and aircraft
    final Territory capital =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(usa) && !t.equals(landing))
            .filter(
                t ->
                    data.getMap().getNeighbors(t, 2).stream()
                        .noneMatch(n -> n.anyUnitsMatch(Matches.unitIsOwnedBy(japan))))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    assertThat(SurpriseAttack.aiZone(data, japan, List.of(capital, zone))).isEqualTo(zone);
    // that Player Turn only, and only the first declaration
    data.getSequence().setRoundAndStep(1, "Combat Move", usa);
    assertThat(SurpriseAttack.noScramble(data, zone)).isFalse();
    data.getSequence().setRoundAndStep(2, "Combat Move", japan);
    assertThat(SurpriseAttack.noScramble(data, zone)).isFalse();
    Declarations.declare(bridge, japan, warOn(japan, britain));
    verify(remote, times(1))
        .chooseCivilWarZone(eq(japan), eq(CivilWarChoice.SURPRISE_ATTACK), anyString(), any());

    // declined: none, and no other chance
    final GameData declined = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer japan2 = declined.getPlayerList().getPlayerId("Japan");
    final IDelegateBridge bridge2 = bridge(declined, japan2, 0);
    final Player remote2 = remote(bridge2);
    declined.getSequence().setRoundAndStep(1, "Combat Move", japan2);
    Declarations.declare(bridge2, japan2, warOn(japan2, player(japan2, "USA")));
    assertThat(Abilities.recorded(japan2, "Surprise Attack")).contains("none");
    Declarations.declare(bridge2, japan2, warOn(japan2, player(japan2, "Great_Britain")));
    verify(remote2, times(1))
        .chooseCivilWarZone(eq(japan2), eq(CivilWarChoice.SURPRISE_ATTACK), anyString(), any());

    // declared outside its Player Turn: none, without asking
    final GameData outside = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer japan3 = outside.getPlayerList().getPlayerId("Japan");
    final IDelegateBridge bridge3 = bridge(outside, japan3, 0);
    final Player remote3 = remote(bridge3);
    outside.getSequence().setRoundAndStep(1, "Combat Move", player(japan3, "USA"));
    Declarations.declare(bridge3, japan3, warOn(japan3, player(japan3, "USA")));
    assertThat(Abilities.recorded(japan3, "Surprise Attack")).contains("none");
    verify(remote3, never())
        .chooseCivilWarZone(eq(japan3), eq(CivilWarChoice.SURPRISE_ATTACK), anyString(), any());

    // declared in its own non-combat movement: none, without asking
    final GameData late = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer japan4 = late.getPlayerList().getPlayerId("Japan");
    final IDelegateBridge bridge4 = bridge(late, japan4, 0);
    final Player remote4 = remote(bridge4);
    late.getSequence().setRoundAndStep(1, "Non Combat Move", japan4);
    assertThat(late.getSequence().getStep().isNonCombat()).isTrue();
    Declarations.declare(bridge4, japan4, warOn(japan4, player(japan4, "USA")));
    assertThat(Abilities.recorded(japan4, "Surprise Attack")).contains("none");
    verify(remote4, never())
        .chooseCivilWarZone(eq(japan4), eq(CivilWarChoice.SURPRISE_ATTACK), anyString(), any());
  }

  /** {@code unit}'s defense in {@code site} with {@code effects}, in battle round {@code round}. */
  private static int defenseIn(
      final GameData data,
      final List<Unit> units,
      final Territory site,
      final Collection<TerritoryEffect> effects,
      final int round,
      final Unit unit) {
    return CombatValueBuilder.mainCombatValue()
        .enemyUnits(List.of())
        .friendlyUnits(units)
        .side(BattleState.Side.DEFENSE)
        .gameSequence(data.getSequence())
        .supportAttachments(data.getUnitTypeList().getSupportRules())
        .lhtrHeavyBombers(false)
        .gameDiceSides(data.getDiceSides())
        .territoryEffects(effects)
        .battleSite(round == 0 ? null : site)
        .battleRound(round)
        .build()
        .getPower()
        .getValue(unit);
  }

  /**
   * Rule 10.6.2: a city in each city land zone (Major Power capitals 60 damage, others 45), bombed
   * like a facility; every 20 damage in all lowers the zone's IPP value by 1 for good; at the
   * maximum it is destroyed (worth no victory points, a technology of the possessor one stage down,
   * chosen by the attacker). Improved Construction: cities and factories take less per Player Turn.
   */
  @Test
  void strategicBombingOfCities() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final Territory berlin = territory(data, "Berlin");
    final Predicate<Unit> isCity = CityBombing::isCity;
    // one city in each of the 34 city land zones, 9 of them Major Power capitals
    final List<Unit> cities =
        data.getMap().getTerritories().stream()
            .flatMap(t -> t.getMatches(isCity).stream())
            .toList();
    assertThat(cities).hasSize(34);
    assertThat(cities.stream().filter(u -> isType(u, "city_capital"))).hasSize(9);
    final Unit city = berlin.getMatches(isCity).get(0);
    assertThat(city.getType().getName()).isEqualTo("city_capital");
    assertThat(city.getOwner()).isEqualTo(germany);
    assertThat(city.getUnitAttachment().getMaxDamage()).isEqualTo(60);
    assertThat(territory(data, "Hong Kong").getMatches(isCity))
        .singleElement()
        .satisfies(u -> assertThat(u.getUnitAttachment().getMaxDamage()).isEqualTo(45));
    assertThat(city.getUnitAttachment().isAaForBombingThisUnitOnly()).isTrue();
    assertThat(Matches.unitIsInfrastructure().test(city)).isTrue();
    final int ipp = TerritoryAttachment.getProduction(berlin);
    assertThat(ipp).isEqualTo(8);

    // a raid of 3 Strategic Bombers (2D6 each, every die a 4; the city's anti-aircraft misses)
    declareWar(data, germany, britain);
    final IDelegateBridge bridge = bridge(data, britain, 3);
    final Player remote = remote(bridge);
    data.getSequence().setRoundAndStep(2, "Combat", britain);
    final List<Unit> bombers = create(data, berlin, britain, "strategic_bomber", 3);
    final BattleTracker tracker = new BattleTracker();
    final StrategicBombingRaidBattle raid =
        new StrategicBombingRaidBattle(berlin, data, britain, tracker);
    raid.addAttackChange(new Route(berlin), bombers, Map.of(city, new HashSet<>(bombers)));
    tracker.getBattleRecords().addBattle(britain, raid.getBattleId(), berlin, raid.getBattleType());
    raid.fight(bridge);
    assertThat(city.getUnitDamage()).isEqualTo(24);
    assertThat(TerritoryAttachment.getOrThrow(berlin).getCityDamage()).isEqualTo(24);
    assertThat(TerritoryAttachment.getProduction(berlin)).as("20 damage: -1 IPP").isEqualTo(7);

    // repaired, the city keeps its lost IPP; the damage it takes counts on from 24
    data.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(city, 0)), List.of(berlin)));
    damageCity(data, bridge, berlin, city, 16, britain);
    assertThat(TerritoryAttachment.getOrThrow(berlin).getCityDamage()).isEqualTo(40);
    assertThat(TerritoryAttachment.getProduction(berlin)).isEqualTo(6);
    // a city is no facility for recruitment's repairs
    assertThat(Recruitment.options(data, germany, t -> true))
        .noneMatch(o -> o.getKind() == RecruitmentOption.Kind.REPAIR);
    // the AI repairs a city only near its maximum damage, enough to keep 20 from it
    assertThat(ProFacilityRepairUtils.plan(data, germany, 100)).noneMatch(r -> r.unit() == city);
    data.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(city, 45)), List.of(berlin)));
    assertThat(ProFacilityRepairUtils.plan(data, germany, 100))
        .filteredOn(r -> r.unit() == city)
        .singleElement()
        .satisfies(r -> assertThat(r.points()).isEqualTo(6));

    // Improved Construction: 5 less a Player Turn for cities and Major Factories, 1 for Minor
    // Factories and for captured Major Factories (working as Minor ones)
    final UnitType factoryMinor = data.getUnitTypeList().getUnitTypeOrThrow("factory_minor");
    final UnitType capturedMajor =
        data.getUnitTypeList().getUnitTypeOrThrow("factory_major_captured");
    assertThat(CityBombing.reduce(city, 8)).isEqualTo(8);
    final TechAdvance improved =
        TechAdvance.getTechAdvances(data.getTechnologyFrontier()).stream()
            .filter(a -> a.getName().equals("Improved Construction"))
            .findFirst()
            .orElseThrow();
    TechTracker.addAdvance(germany, bridge(data, germany, 0), improved);
    data.getTechTracker().clearCache();
    assertThat(CityBombing.reduce(city, 8)).isEqualTo(3);
    assertThat(CityBombing.reduce(city, 4)).isZero();
    assertThat(CityBombing.reduce(factoryMinor.create(germany), 8)).isEqualTo(7);
    assertThat(CityBombing.reduce(capturedMajor.create(germany), 8)).isEqualTo(7);
    assertThat(
            CityBombing.reduce(
                data.getUnitTypeList().getUnitTypeOrThrow("factory_major").create(germany), 8))
        .isEqualTo(3);
    assertThat(CityBombing.reduce(city, 8)).as("not Britain's cities").isEqualTo(3);
    assertThat(CityBombing.reduce(territory(data, "London").getMatches(isCity).get(0), 8))
        .isEqualTo(8);

    // destroyed at 60: Germany's Radar (stage 2) or Jet Fighters (stage 1) goes down, Britain
    // choosing; Berlin is worth no victory points
    for (final String stage : List.of("Radar Stage I", "Radar Stage II", "Jet Fighters Stage I")) {
      TechTracker.addAdvance(
          germany,
          bridge(data, germany, 0),
          TechAdvance.getTechAdvances(data.getTechnologyFrontier()).stream()
              .filter(a -> a.getName().equals(stage))
              .findFirst()
              .orElseThrow());
    }
    final List<String> offered = new ArrayList<>();
    when(remote.chooseObjectiveTechnology(eq(germany), anyString(), any()))
        .thenAnswer(
            invocation -> {
              final List<String> names = invocation.getArgument(2);
              offered.addAll(names);
              return names.indexOf("Radar");
            });
    assertThat(TerritoryAttachment.getOrThrow(berlin).getVictoryCity()).isEqualTo(1);
    data.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(city, 60)), List.of(berlin)));
    damageCity(data, bridge, berlin, city, 15, britain);
    assertThat(berlin.getUnits()).doesNotContain(city);
    assertThat(berlin.getMatches(isCity))
        .singleElement()
        .satisfies(
            u -> {
              assertThat(u.getType().getName()).isEqualTo("city_destroyed");
              assertThat(u.getOwner()).isEqualTo(germany);
              assertThat(Matches.unitCanBeDamaged().test(u)).as("no more bombing").isFalse();
            });
    assertThat(TerritoryAttachment.getOrThrow(berlin).getVictoryCity()).isZero();
    assertThat(TerritoryAttachment.getProduction(berlin)).as("55 damage in all").isEqualTo(6);
    assertThat(offered).containsExactlyInAnyOrder("Radar", "Jet Fighters");
    assertThat(hasAdvance(germany, "Radar Stage II")).isFalse();
    assertThat(hasAdvance(germany, "Radar Stage I")).isTrue();
    assertThat(hasAdvance(germany, "Jet Fighters Stage I")).isTrue();
    assertThat(TerritoryEffectHelper.getEffects(berlin))
        .as("still a city")
        .extracting(TerritoryEffect::getName)
        .contains("city");
    // no repair rule for a destroyed city
    assertThat(germany.getRepairFrontier().getRules())
        .noneMatch(r -> r.getAnyResultKey().getName().equals("city_destroyed"));
    // the AI sets back the technology worth most to the possessor
    assertThat(ProStagedTechUtils.pickFreeStage(data, germany, List.of("Jet Fighters", "Radar")))
        .isNotNegative();
  }

  /** {@code damage} more bombing damage to {@code city} in {@code site}, as a raid does it. */
  private static void damageCity(
      final GameData data,
      final IDelegateBridge bridge,
      final Territory site,
      final Unit city,
      final int damage,
      final GamePlayer attacker) {
    data.performChange(
        ChangeFactory.bombingUnitDamage(
            IntegerMap.of(Map.of(city, city.getUnitDamage() + damage)), List.of(site)));
    CityBombing.afterDamage(bridge, site, city, damage, attacker);
  }

  private static boolean hasAdvance(final GamePlayer player, final String name) {
    return TechAdvance.getTechAdvances(player.getData().getTechnologyFrontier()).stream()
        .filter(a -> a.getName().equals(name))
        .anyMatch(a -> a.hasTech(player.getTechAttachment()));
  }

  /**
   * The AI's raid target where a city stands with a factory (rule 10.6.2): the factory while it can
   * take damage, unless the bombers may destroy the city now; the city once the factory has all the
   * damage it can take.
   */
  @Test
  void aiPicksCitiesItCanDestroyAsRaidTargets() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final Territory berlin = territory(data, "Berlin");
    final Unit city = berlin.getMatches(CityBombing::isCity).get(0);
    final Unit factory =
        berlin.getMatches(Matches.unitCanProduceUnitsAndCanBeDamaged()).stream()
            .filter(u -> !CityBombing.isCity(u))
            .findFirst()
            .orElseThrow();
    final List<Unit> targets = List.of(city, factory);
    final List<Unit> strategic = create(data, berlin, britain, "strategic_bomber", 3);
    final List<Unit> medium = create(data, berlin, britain, "medium_bomber", 1);
    final ProAi ai = new ProAi("Great_Britain", "AI", true);
    assertThat(ai.whatShouldBomberBomb(berlin, targets, strategic)).isSameAs(factory);
    // 3 Strategic Bombers may do 21 damage: a city with 15 to go is theirs; a Medium Bomber's 3 is
    // not enough
    data.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(city, 45)), List.of(berlin)));
    assertThat(ai.whatShouldBomberBomb(berlin, targets, strategic)).isSameAs(city);
    assertThat(ai.whatShouldBomberBomb(berlin, targets, medium)).isSameAs(factory);
    // a factory with all the damage it can take is not worth the raid
    data.performChange(
        ChangeFactory.bombingUnitDamage(
            IntegerMap.of(Map.of(factory, factory.getHowMuchDamageCanThisUnitTakeTotal(berlin))),
            List.of(berlin)));
    assertThat(factory.getHowMuchMoreDamageCanThisUnitTake(berlin)).isZero();
    assertThat(ai.whatShouldBomberBomb(berlin, targets, medium)).isSameAs(city);
    // a destroyed city is no target
    final List<Unit> ruins = create(data, berlin, germany, "city_destroyed", 1);
    assertThat(ai.whatShouldBomberBomb(berlin, List.of(ruins.get(0), factory), strategic))
        .isSameAs(factory);
  }

  /**
   * Blitzkrieg (rule 15.1): decided at the start of Germany's first Combat Movement, before July
   * 1941, once; a second sequence of steps after the Non-combat Movement, skipped otherwise; in it
   * no ships, no sea routes and no passing the land zones just captured; rail only in the second
   * Non-combat Movement, for units that moved in neither sequence; no city penalty that turn.
   */
  @Test
  void blitzkriegGivesGermanyASecondSequence() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Abilities.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final List<GameStep> steps = new ArrayList<>();
    data.getSequence()
        .forEach(
            s -> {
              if (germany.equals(s.getPlayerId())) {
                steps.add(s);
              }
            });
    final List<String> names = steps.stream().map(GameStep::getName).toList();
    assertThat(
            names.subList(names.indexOf("germanyNonCombatMove"), names.indexOf("germanyPlace") + 1))
        .containsExactly(
            "germanyNonCombatMove",
            "germanyBlitzkriegCombatMove",
            "germanyBlitzkriegBattle",
            "germanyBlitzkriegNonCombatMove",
            "germanyPlace");
    final GameStep second = steps.get(names.indexOf("germanyBlitzkriegCombatMove"));
    assertThat(Blitzkrieg.skips(data, second)).isTrue();
    assertThat(Blitzkrieg.skips(data, steps.get(names.indexOf("germanyCombatMove")))).isFalse();
    data.getSequence().setRoundAndStep(10, "Combat Move", germany);
    assertThat(Blitzkrieg.available(data, germany)).isTrue();
    data.getSequence().setRoundAndStep(11, "Combat Move", germany);
    assertThat(Blitzkrieg.available(data, germany)).as("not from July 1941").isFalse();

    // the AI uses it when its land units next to a Major Power at war with it are clearly stronger
    // than the defenders of the zone: not at peace, nor against France's border as it stands
    assertThat(ProAbilities.useAbility(germany, Blitzkrieg.KIND)).isFalse();
    declareWar(data, germany, france);
    assertThat(ProAbilities.useAbility(germany, Blitzkrieg.KIND))
        .as("France's border is held")
        .isFalse();
    final Territory open =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && france.equals(t.getOwner()))
            .filter(
                t ->
                    data.getMap().getNeighbors(t, Matches.territoryIsLand()).stream()
                        .anyMatch(
                            n ->
                                n.anyUnitsMatch(
                                    Matches.unitIsOwnedBy(germany)
                                        .and(Matches.unitIsLand())
                                        .and(Matches.unitIsNotInfrastructure()))))
            .findFirst()
            .orElseThrow();
    final List<Unit> defending = open.getMatches(Matches.unitIsNotInfrastructure());
    open.getUnitCollection().removeAll(defending);
    assertThat(ProAbilities.useAbility(germany, Blitzkrieg.KIND)).as(open + " empty").isTrue();
    open.getUnitCollection().addAll(defending);
    assertThat(ProAbilities.useAbility(germany, "kamikaze")).isFalse();

    final Comparator<Territory> byName = Comparator.comparing(Territory::getName);
    final Territory from =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.getOwner().equals(germany))
            .filter(
                t ->
                    data.getMap().getNeighbors(t).stream()
                        .anyMatch(n -> !n.isWater() && n.getOwner().equals(france)))
            .min(byName)
            .orElseThrow();
    final Territory target =
        data.getMap().getNeighbors(from).stream()
            .filter(n -> !n.isWater() && n.getOwner().equals(france))
            .min(byName)
            .orElseThrow();
    final Territory beyond =
        data.getMap().getNeighbors(target).stream()
            .filter(n -> !n.isWater() && !n.equals(from))
            .min(byName)
            .orElseThrow();
    final Territory coast =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.getOwner().equals(germany))
            .filter(t -> data.getMap().getNeighbors(t).stream().anyMatch(Territory::isWater))
            .min(byName)
            .orElseThrow();
    final Territory sea =
        data.getMap().getNeighbors(coast).stream()
            .filter(Territory::isWater)
            .min(byName)
            .orElseThrow();
    data.performChange(ChangeFactory.removeUnits(target, List.copyOf(target.getUnits())));
    final List<Unit> infantry = create(data, from, germany, "infantry", 1);
    final List<Unit> armor = create(data, from, germany, "medium_armor", 1);
    final List<Unit> resting = create(data, from, germany, "infantry", 1);
    final List<Unit> coastal = create(data, coast, germany, "infantry", 1);
    final Unit destroyer = create(data, sea, germany, "destroyer", 1).get(0);
    final Territory paris = territory(data, "Paris");
    final List<Unit> parisians = create(data, paris, france, "infantry", 1);
    assertThat(TerritoryEffectHelper.getEffects(paris))
        .extracting(TerritoryEffect::getName)
        .contains("city");

    // Germany decides at the start of its first Combat Movement
    final IDelegateBridge bridge = bridge(data, germany, 0);
    final Player remote = remote(bridge);
    when(remote.useAbility(any(), anyString(), anyString())).thenReturn(true);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge);
    data.getSequence().setRoundAndStep(4, "Combat Move", germany);
    moves.start();
    verify(remote).useAbility(eq(germany), eq(Blitzkrieg.KIND), anyString());
    assertThat(Blitzkrieg.usedThisTurn(data, germany)).isTrue();
    assertThat(Blitzkrieg.available(data, germany)).as("once per game").isFalse();
    assertThat(Blitzkrieg.skips(data, second)).isFalse();
    // no city penalty for its attacking vehicles that turn, in the AI's quick estimate too
    assertThat(strengthAgainst(data, armor, parisians, paris, true, armor.get(0))).isEqualTo(6);
    assertThat(quickEstimate(germany, france, paris, armor, parisians).attackers())
        .extracting(f -> strongest(f, true))
        .isEqualTo(6);

    // the first sequence captures the land zone next door
    assertThat(moves.performMove(new MoveDescription(infantry, new Route(from, target)))).isEmpty();
    assertThat(AbstractMoveDelegate.getBattleTracker(data).wasConquered(target)).isTrue();
    moves.end();
    data.getSequence().setRoundAndStep(4, "Non Combat Move", germany);
    moves.start();
    assertThat(StrategicRail.canMoveByRail(resting.get(0), germany))
        .as("no rail in the first non-combat movement")
        .isFalse();
    moves.end();
    assertThat(infantry.get(0).isMovedEarlier()).isTrue();
    assertThat(infantry.get(0).getAlreadyMoved()).isZero();
    assertThat(resting.get(0).isMovedEarlier()).isFalse();

    // the second sequence: ships stay, land units do not go by sea or through the zone captured
    data.getSequence().setRoundAndStep(4, "Blitzkrieg Combat Move", germany);
    moves.start();
    assertThat(Matches.unitHasMovementLeft().test(destroyer)).isFalse();
    assertThat(Matches.unitHasMovementLeft().test(armor.get(0))).isTrue();
    assertThat(Blitzkrieg.closedToLandPassage(germany, target)).isTrue();
    assertThat(Blitzkrieg.closedToLandPassage(germany, from)).isFalse();
    // but units may go on from it: the zone conquered this turn does not hold them back
    assertThat(Blitzkrieg.mayLeaveCaptured(data, germany, target)).isTrue();
    assertThat(Blitzkrieg.mayLeaveCaptured(data, germany, from)).isFalse();
    assertThat(
            ProMatches.landUnitCanLeaveContestedTerritory(
                germany, infantry.get(0), new Route(target, beyond)))
        .isTrue();
    if (beyond.getOwner().equals(france)) {
      assertThat(moves.performMove(new MoveDescription(infantry, new Route(target, beyond))))
          .as("on from the zone captured")
          .isEmpty();
    }
    assertThat(moves.performMove(new MoveDescription(armor, new Route(from, target, beyond))))
        .hasValueSatisfying(e -> assertThat(e).contains("just captured"));
    assertThat(moves.performMove(new MoveDescription(coastal, new Route(coast, sea))))
        .hasValueSatisfying(e -> assertThat(e).contains("by sea"));
    assertThat(strengthAgainst(data, armor, parisians, paris, true, armor.get(0))).isEqualTo(6);
    moves.end();
    data.getSequence().setRoundAndStep(4, "Blitzkrieg Non Combat Move", germany);
    moves.start();
    if (StrategicRail.inUse(data)) {
      assertThat(StrategicRail.canMoveByRail(infantry.get(0), germany))
          .as("moved in the first sequence")
          .isFalse();
      assertThat(StrategicRail.canMoveByRail(resting.get(0), germany)).isTrue();
    }
    moves.end();
    assertThat(infantry.get(0).isMovedEarlier()).isFalse();

    // the next Player Turn: no second sequence, the city penalty again
    data.getSequence().setRoundAndStep(5, "Combat Move", germany);
    assertThat(Blitzkrieg.skips(data, second)).isTrue();
    assertThat(Blitzkrieg.closedToLandPassage(germany, target)).isFalse();
    assertThat(strengthAgainst(data, armor, parisians, paris, true, armor.get(0))).isEqualTo(4);
    assertThat(quickEstimate(germany, france, paris, armor, parisians).attackers())
        .extracting(f -> strongest(f, true))
        .isEqualTo(4);
  }

  /** The odds calculator's quick estimate of a battle (GameDataBattleAdapter). */
  private static BattleScenario quickEstimate(
      final GamePlayer attacker,
      final GamePlayer defender,
      final Territory t,
      final List<Unit> attacking,
      final List<Unit> defending) {
    return new GameDataBattleAdapter()
        .toScenario(
            attacker,
            defender,
            t,
            attacking,
            defending,
            List.of(),
            TerritoryEffectHelper.getEffects(t),
            new BattleOptions(false, List.of(), List.of()));
  }

  /** The highest attack (or defense) of a force's units in a quick estimate. */
  private static int strongest(final Force force, final boolean attack) {
    return force.counts().keySet().stream()
        .mapToInt(k -> attack ? k.profile().attack() : k.profile().defense())
        .max()
        .orElse(0);
  }

  /**
   * Milestone 7 step 10a: I Want You (15.8), Inefficiency (15.3), Call to Arms and Canadian
   * Industrial Capacity (15.5), and the Demilitarized Border (15.6).
   */
  @Test
  void economicAndBuildingAbilities() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Abilities.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer usa = player(germany, "USA");
    final GamePlayer ussr = player(germany, "USSR");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer fec = player(germany, "FEC");
    final GamePlayer france = player(germany, "France");
    final GamePlayer belgium = player(germany, "Belgium");
    final Resource pus = data.getResourceList().getResourceOrThrow("PUs");

    // I Want You: infantry-class units 1 IPP less in the first Production Phase at war
    final Function<GamePlayer, Map<String, Integer>> prices =
        p -> {
          final Map<String, Integer> out = new HashMap<>();
          p.getProductionFrontier()
              .getRules()
              .forEach(r -> out.put(r.getAnyResultKey().getName(), r.getCosts().getInt(pus)));
          return out;
        };
    data.getSequence().setRoundAndStep(1, "Production", usa);
    final Map<String, Integer> full = prices.apply(usa);
    WarDiscount.purchaseStart(bridge(data, usa, 0), usa);
    assertThat(prices.apply(usa)).as("at peace").isEqualTo(full);
    declareWar(data, germany, usa);
    WarDiscount.purchaseStart(bridge(data, usa, 0), usa);
    final Map<String, Integer> cheaper = prices.apply(usa);
    for (final String infantry : List.of("infantry", "marines", "airborne_infantry")) {
      assertThat(cheaper.get(infantry)).as(infantry).isEqualTo(full.get(infantry) - 1);
    }
    for (final String other : List.of("fighter", "medium_armor", "artillery", "destroyer")) {
      if (full.containsKey(other)) {
        assertThat(cheaper.get(other)).as(other).isEqualTo(full.get(other));
      }
    }
    WarDiscount.purchaseEnd(bridge(data, usa, 0), usa);
    assertThat(prices.apply(usa)).isEqualTo(full);

    // Inefficiency: a captured land zone adds nothing below Full Production; an Annexed one does
    assertThat(PlayerAttachment.getIncomeShortfall(ussr)).isPositive();
    final Territory gained =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.getOwner().getName().equals("Poland"))
            .filter(t -> TerritoryAttachment.getProduction(t) > 0)
            .findFirst()
            .orElseThrow();
    final int value = TerritoryAttachment.getProduction(gained);
    final int income = StagedTechnology.income(data, ussr);
    final int estimate = AbstractEndTurnDelegate.findEstimatedIncome(ussr, data).getInt(pus);
    data.performChange(ChangeFactory.changeOwner(gained, ussr));
    assertThat(Inefficiency.uncountedZones(data, ussr)).containsExactly(gained);
    assertThat(StagedTechnology.income(data, ussr)).isEqualTo(income);
    assertThat(AbstractEndTurnDelegate.findEstimatedIncome(ussr, data).getInt(pus))
        .isEqualTo(estimate);
    assertThat(Inefficiency.uncountedZones(data, germany)).as("only the USSR's").isEmpty();
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(ussr), new ArrayList<>(List.of(gained.getName())), "annexed"));
    assertThat(Inefficiency.uncounted(data, ussr)).isZero();
    assertThat(StagedTechnology.income(data, ussr)).isEqualTo(income + value);
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(ussr), new ArrayList<String>(), "annexed"));
    assertThat(StagedTechnology.income(data, ussr)).isEqualTo(income);
    final IDelegateBridge soviet = bridge(data, ussr, 0);
    Inefficiency.atIncome(soviet, ussr);
    assertThat(Abilities.recorded(ussr, "Inefficiency")).as("not yet").isEmpty();
    setShortfall(data, "USSR", 0);
    assertThat(Inefficiency.uncounted(data, ussr)).as("at Full Production").isZero();
    Inefficiency.atIncome(soviet, ussr);
    assertThat(Abilities.recorded(ussr, "Inefficiency")).contains("over");
    setShortfall(data, "USSR", 5);
    assertThat(Inefficiency.uncounted(data, ussr)).as("for good").isZero();

    // Canadian Industrial Capacity: Medium and Major Factories, Major Dockyards and Shipyards in
    // Canada; Lend-lease from the USA delivered there
    final UnitType mediumFactory = data.getUnitTypeList().getUnitTypeOrThrow("factory_medium");
    final UnitType minorFactory = data.getUnitTypeList().getUnitTypeOrThrow("factory_minor");
    final Territory ontario = territory(data, "Ontario");
    assertThat(PlacementLimits.homeCountryAllows(mediumFactory, ontario, britain)).isTrue();
    assertThat(PlacementLimits.homeCountryAllows(mediumFactory, territory(data, "London"), britain))
        .isTrue();
    for (final String elsewhere : List.of("Newfoundland", "Labrador", "Gold Coast")) {
      assertThat(
              PlacementLimits.homeCountryAllows(mediumFactory, territory(data, elsewhere), britain))
          .as(elsewhere)
          .isFalse();
    }
    assertThat(PlacementLimits.homeCountryAllows(mediumFactory, ontario, usa)).isFalse();
    assertThat(PlacementLimits.homeCountryAllows(minorFactory, ontario, britain)).isTrue();
    final Set<Territory> canada = HomeCountryAlso.lendLeaseZones(data, usa, britain);
    assertThat(canada).hasSize(12).contains(ontario);
    assertThat(HomeCountryAlso.lendLeaseZones(data, ussr, britain)).isEmpty();
    assertThat(
            SupplyPaths.lendLeaseRoute(data, usa, britain, false, 0, t -> 0, (a, b) -> 0)
                .map(SupplyPaths.Delivery::destination))
        .as("by land to Canada")
        .hasValueSatisfying(t -> assertThat(canada).contains(t));

    // Demilitarized Border: no new Fortification facing neutral Belgium
    final UnitType fortification = data.getUnitTypeList().getUnitTypeOrThrow("fortification");
    final Territory picardy = territory(data, "Picardy");
    final Territory belgian = territory(data, "Belgium");
    assertThat(picardy.isOwnedBy(france)).isTrue();
    assertThat(BorderDefenses.facingCandidates(fortification, picardy)).contains(belgian);
    final List<Territory> free =
        BorderDefenses.freeBorders(fortification, picardy, picardy.getUnits(), Map.of());
    assertThat(free).isNotEmpty().doesNotContain(belgian);
    assertThat(BorderDefenses.capacity(fortification, picardy, picardy.getUnits())).isNotZero();
    final Territory westernGermany = territory(data, "Western Germany");
    assertThat(
            BorderDefenses.freeBorders(
                fortification, westernGermany, westernGermany.getUnits(), Map.of()))
        .as("only France's")
        .contains(belgian);
    declareWar(data, germany, belgium);
    assertThat(BorderDefenses.freeBorders(fortification, picardy, picardy.getUnits(), Map.of()))
        .as("Belgium no longer neutral")
        .contains(belgian);

    // Call to Arms: once the Commonwealth is at war with an Axis Major Power, Great Britain
    // places two Militia at home and two Colonial Infantry outside, and moves two technologies
    final GameData fresh = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer britons = fresh.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer germans = fresh.getPlayerList().getPlayerId("Germany");
    final GamePlayer farEast = fresh.getPlayerList().getPlayerId("FEC");
    final Objectives.Objective call =
        Objectives.of(britons).stream()
            .filter(o -> o.name().equals("Call to Arms"))
            .findFirst()
            .orElseThrow();
    assertThat(call.isAbility()).isTrue();
    assertThat(call.points()).isZero();
    assertThat(call.what()).isEqualTo("special ability");
    final Player remote = mock(Player.class);
    final List<List<String>> technologies = new ArrayList<>();
    when(remote.chooseObjectiveTechnology(any(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              technologies.add(List.copyOf(invocation.getArgument(2, List.class)));
              return 0;
            });
    final IDelegateBridge british = bridge(fresh, britons, 0);
    when(british.getRemotePlayer(any())).thenReturn(remote);
    fresh.getSequence().setRoundAndStep(1, "Place Units", britons);
    Objectives.update(british, false);
    assertThat(Objectives.isMet(call)).as("at peace").isFalse();
    final int points = Objectives.points(britons);
    declareWar(fresh, germans, farEast);
    Objectives.update(british, false);
    assertThat(Objectives.isMet(call)).as("FEC at war with Germany").isTrue();
    assertThat(Objectives.points(call)).isZero();
    assertThat(Objectives.points(britons)).as("no victory points").isEqualTo(points);
    final Set<Territory> home = PlayerAttachment.get(britons).getHomeCountry();
    final Predicate<Unit> britishMilitia =
        u -> u.isOwnedBy(britons) && u.getType().getName().equals("militia");
    final Predicate<Unit> britishColonials =
        u -> u.isOwnedBy(britons) && u.getType().getName().equals("colonial_infantry");
    final Function<Predicate<Unit>, Map<Territory, Integer>> where =
        match -> {
          final Map<Territory, Integer> out = new HashMap<>();
          for (final Territory t : fresh.getMap().getTerritories()) {
            final int n = t.getUnitCollection().countMatches(match);
            if (n > 0) {
              out.put(t, n);
            }
          }
          return out;
        };
    final Map<Territory, Integer> militiaBefore = where.apply(britishMilitia);
    final Map<Territory, Integer> colonialsBefore = where.apply(britishColonials);
    ObjectivePlacements.place(british, britons, t -> true);
    final Map<Territory, Integer> militiaAfter = where.apply(britishMilitia);
    final Map<Territory, Integer> colonialsAfter = where.apply(britishColonials);
    final BiFunction<Map<Territory, Integer>, Map<Territory, Integer>, Map<Territory, Integer>>
        added =
            (was, now) -> {
              final Map<Territory, Integer> out = new HashMap<>();
              now.forEach(
                  (t, n) -> {
                    final int more = n - was.getOrDefault(t, 0);
                    if (more > 0) {
                      out.put(t, more);
                    }
                  });
              return out;
            };
    final Map<Territory, Integer> newMilitia = added.apply(militiaBefore, militiaAfter);
    final Map<Territory, Integer> newColonials = added.apply(colonialsBefore, colonialsAfter);
    assertThat(newMilitia.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(2);
    assertThat(home).containsAll(newMilitia.keySet());
    assertThat(newColonials).hasSize(2).containsValues(1);
    for (final Territory t : newColonials.keySet()) {
      assertThat(home).doesNotContain(t);
      assertThat(t.isOwnedBy(britons)).isTrue();
      assertThat(TerritoryAttachment.getProduction(t)).as(t.getName()).isPositive();
      assertThat(OriginalOwnerTracker.getOriginalOwner(t)).contains(britons);
    }
    ObjectivePlacements.place(british, britons, t -> true);
    assertThat(where.apply(britishMilitia)).as("once").isEqualTo(militiaAfter);
    final List<String> three =
        List.of("Anti-Submarine Warfare", "Long-range Aircraft", "Heavy Strategic Bombers");
    final Function<GamePlayer, Map<String, Integer>> stages =
        p -> {
          final Map<String, Integer> out = new HashMap<>();
          StagedTechnology.options(fresh, p).stream()
              .filter(o -> three.contains(o.getName()))
              .forEach(o -> out.put(o.getName(), o.stage()));
          return out;
        };
    final Map<String, Integer> before = stages.apply(britons);
    assertThat(before).hasSize(3);
    ObjectiveBonuses.moveTechnologies(british, britons);
    final Map<String, Integer> after = stages.apply(britons);
    assertThat(three.stream().filter(n -> after.get(n) == before.get(n) + 1).count()).isEqualTo(2);
    assertThat(three.stream().filter(n -> after.get(n).equals(before.get(n))).count()).isEqualTo(1);
    ObjectiveBonuses.moveTechnologies(british, britons);
    assertThat(stages.apply(britons)).as("once").isEqualTo(after);
  }

  /**
   * Milestone 7 step 10b: the USSR's Factory Movement, with Access to the Mediterranean, and
   * Scorched Earth (15.3).
   */
  @Test
  void factoryMovementAndScorchedEarth() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Abilities.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ussr = player(germany, "USSR");
    final Territory moscow = territory(data, "Moscow");
    final Territory stalingrad = territory(data, "Stalingrad");
    final Territory kiev = territory(data, "Kiev");
    final Territory leningrad = territory(data, "Leningrad");
    final Unit major = moscow.getMatches(u -> u.getType().getName().equals("factory_major")).get(0);
    final Unit medium =
        stalingrad.getMatches(u -> u.getType().getName().equals("factory_medium")).get(0);
    final Unit kievMinor =
        kiev.getMatches(u -> u.getType().getName().equals("factory_minor")).get(0);
    final Unit leningradFactory =
        leningrad.getMatches(u -> u.getType().getName().equals("factory_major")).get(0);
    data.getSequence().setRoundAndStep(2, "Non Combat Move", ussr);
    final IDelegateBridge bridge = bridge(data, ussr, 0);
    final Player remote = remote(bridge);

    // Factory Movement: only once at war with a Major Power
    assertThat(FactoryMoves.options(data, ussr)).as("at peace").isEmpty();
    declareWar(data, germany, ussr);
    final List<FactoryMoveOption> options = FactoryMoves.options(data, ussr);
    assertThat(options).isNotEmpty();
    assertThat(options)
        .allSatisfy(
            o -> {
              assertThat(PlayerAttachment.isHomeCountry(ussr, o.getTo())).as(o.toString()).isTrue();
              assertThat(o.isAnywhere()).isFalse();
              assertThat(o.getRailMoves())
                  .isEqualTo(o.getFactory().getType().getName().equals("factory_major") ? 2 : 1);
            });

    // the AI moves a factory in danger out of it
    final Territory front =
        data.getMap().getNeighbors(leningrad, Matches.territoryIsLand()).stream()
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    assertThat(ScorchedEarth.candidates(data, ussr)).doesNotContainKey(leningrad);
    assertThat(ProFactoryMoves.chooseFactoryMove(ussr, options)).as("none in danger").isNull();
    data.performChange(ChangeFactory.removeUnits(front, List.copyOf(front.getUnits())));
    final List<Unit> panzers = create(data, front, germany, "medium_armor", 6);
    final FactoryMoveOption flight =
        ProFactoryMoves.chooseFactoryMove(ussr, FactoryMoves.options(data, ussr));
    assertThat(flight).isNotNull();
    assertThat(flight.getFactory()).isEqualTo(leningradFactory);
    assertThat(ScorchedEarth.enemyLandUnitWithin(data, ussr, flight.getTo(), 0)).isFalse();

    // Scorched Earth: offered within two land zones of an Enemy land unit
    final Map<Territory, List<Unit>> candidates = ScorchedEarth.candidates(data, ussr);
    assertThat(candidates).containsKey(leningrad);
    assertThat(candidates.get(leningrad))
        .extracting(u -> u.getType().getName())
        .contains("factory_major", "coastal_artillery", "fortification");
    // the AI destroys what it cannot move away, in a zone in danger twice over
    final Collection<Unit> burnt = ProFactoryMoves.chooseFacilitiesToDestroy(ussr, candidates);
    assertThat(burnt)
        .extracting(u -> u.getType().getName())
        .contains("coastal_artillery", "fortification")
        .doesNotContain("factory_major");
    data.getSequence().setRoundAndStep(2, "Combat", ussr);
    when(remote.chooseFacilitiesToDestroy(any(), anyString(), any())).thenReturn(burnt);
    ScorchedEarth.afterCombat(bridge);
    verify(remote).chooseFacilitiesToDestroy(eq(ussr), anyString(), any());
    assertThat(leningrad.getUnits()).doesNotContainAnyElementsOf(burnt);
    assertThat(leningrad.getUnits()).contains(leningradFactory);
    data.performChange(ChangeFactory.removeUnits(front, panzers));

    // the major factory in Moscow moves at the start of the Non-combat Movement
    data.getSequence().setRoundAndStep(2, "Non Combat Move", ussr);
    final FactoryMoveOption first =
        FactoryMoves.options(data, ussr).stream()
            .filter(o -> o.getFactory().equals(major))
            .findFirst()
            .orElseThrow();
    final String region = StrategicRail.region(moscow);
    assertThat(StrategicRail.left(data, ussr, List.of()).get(region)).isEqualTo(2);
    final List<String> asked = new ArrayList<>();
    when(remote.chooseFactoryMove(any(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              asked.add(invocation.getArgument(1, String.class));
              return asked.size() == 1 ? first : null;
            });
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    final Territory to = first.getTo();
    assertThat(moscow.getUnits()).doesNotContain(major);
    assertThat(to.getUnits()).contains(major);
    assertThat(FactoryMoves.movedThisTurn(major)).isTrue();
    // it produces nothing this Player Turn
    assertThat(UnitUtils.getHowMuchCanUnitProduce(major, to, true, true)).isZero();
    // its 2 Strategic Rail Moves were the region's whole capacity, so it was asked only once
    assertThat(StrategicRail.left(data, ussr, List.of()).get(region)).isZero();
    assertThat(FactoryMoves.options(data, ussr)).isEmpty();
    assertThat(asked).hasSize(1);

    // the next Player Turn: a factory moved may not be upgraded that Player Turn
    data.getSequence().setRoundAndStep(3, "Non Combat Move", ussr);
    assertThat(FactoryMoves.movedThisTurn(major)).isFalse();
    final FactoryMoveOption mediumMove =
        FactoryMoves.options(data, ussr).stream()
            .filter(o -> o.getFactory().equals(medium))
            .findFirst()
            .orElseThrow();
    assertThat(FactoryMoves.move(bridge, ussr, mediumMove)).isTrue();
    final UnitType upgrade = data.getUnitTypeList().getUnitTypeOrThrow("upgrade_factory_major");
    final Territory mediumAt = mediumMove.getTo();
    assertThat(PlacementLimits.upgradeSources(upgrade, mediumAt, ussr, mediumAt.getUnits(), true))
        .doesNotContain(medium);
    assertThat(FactoryMoves.move(bridge, ussr, mediumMove)).as("not twice").isFalse();

    // Access to the Mediterranean: one Minor Factory a Player Turn outside the Home Country
    final Territory border =
        data.getMap().getTerritories().stream()
            .filter(t -> t.isOwnedBy(ussr) && PlayerAttachment.isHomeCountry(ussr, t))
            .filter(
                t ->
                    TerritoryAttachment.get(t).orElseThrow().getRailroads().stream()
                        .anyMatch(n -> !n.isWater() && !PlayerAttachment.isHomeCountry(ussr, n)))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final Territory outside =
        TerritoryAttachment.get(border).orElseThrow().getRailroads().stream()
            .filter(t -> !t.isWater() && !PlayerAttachment.isHomeCountry(ussr, t))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final Unit minor =
        border.getUnits().contains(kievMinor)
            ? kievMinor
            : create(data, border, ussr, "factory_minor", 1).get(0);
    data.performChange(ChangeFactory.removeUnits(outside, List.copyOf(outside.getUnits())));
    data.performChange(ChangeFactory.changeOwner(outside, ussr));
    assertThat(FactoryMoves.options(data, ussr)).noneMatch(FactoryMoveOption::isAnywhere);
    final PlayerAttachment soviets = PlayerAttachment.get(ussr);
    final List<String> met = new ArrayList<>(soviets.getObjectivesMet());
    met.add("Access to the Mediterranean");
    data.performChange(ChangeFactory.attachmentPropertyChange(soviets, met, "objectivesMet"));
    final FactoryMoveOption away =
        FactoryMoves.options(data, ussr).stream()
            .filter(o -> o.getFactory().equals(minor) && o.getTo().equals(outside))
            .findFirst()
            .orElseThrow();
    assertThat(away.isAnywhere()).isTrue();
    assertThat(away.getRailMoves()).isEqualTo(1);
    assertThat(FactoryMoves.options(data, ussr))
        .as("not for Medium or Major Factories")
        .filteredOn(FactoryMoveOption::isAnywhere)
        .allMatch(o -> o.getFactory().getType().getName().equals("factory_minor"));
    assertThat(FactoryMoves.move(bridge, ussr, away)).isTrue();
    assertThat(outside.getUnits()).contains(minor);
    assertThat(FactoryMoves.options(data, ussr))
        .as("once a Player Turn")
        .noneMatch(FactoryMoveOption::isAnywhere);
  }

  /**
   * Milestone 7 step 10c: Germany's Deutsches Afrika Korps (rule 15.1). Created once, while Italy
   * is at war with an Allies' Major Power, from German units in Supply Paths, within its limits and
   * for at most 5 IPP; it goes to an Italian North African land zone at the end of the Place Units
   * Phase as DAK units, which the desert does not slow or weaken; a unit eliminated is replaced in
   * a later Production Phase for 1 IPP; an upgraded DAK Infantry stays DAK; DAK units may be
   * recalled to Germany's Home Country. Foreign Legions get +1 in the desert.
   */
  @Test
  void deutschesAfrikaKorps() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Abilities.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer italy = player(germany, "Italy");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer france = player(germany, "France");
    final List<String> north = List.of("Tripoli", "Tripolitania", "Tobruk", "Cyrenaica");
    data.getSequence().setRoundAndStep(2, "Purchase", germany);
    final IDelegateBridge bridge = bridge(data, germany, data.getDiceSides() - 1);
    final Player remote = remote(bridge);
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);

    // only while Italy is at war with an Allies' Major Power
    assertThat(Dak.creationCandidates(data, germany)).as("at peace").isEmpty();
    declareWar(data, italy, britain);
    assertThat(Dak.creationCandidates(data, germany)).as("Italy not Aligned").isEmpty();
    data.performChange(
        ChangeFactory.relationshipChange(
            germany,
            italy,
            data.getRelationshipTracker().getRelationshipType(germany, italy),
            data.getRelationshipTypeList().getRelationshipType("Aligned")));
    // Italy's North African zones are Friendly, but with Austria in between no Supply Path
    // reaches them (no German port is within range)
    assertThat(Dak.friendlyDestinations(data, germany)).isNotEmpty();
    assertThat(Dak.creationCandidates(data, germany)).as("no Supply Path").isEmpty();
    data.performChange(ChangeFactory.changeOwner(territory(data, "Austria"), germany));
    assertThat(Dak.destinations(data, germany))
        .isNotEmpty()
        .allMatch(t -> north.contains(t.getName()));
    final Map<Territory, List<Unit>> candidates = Dak.creationCandidates(data, germany);
    assertThat(candidates).isNotEmpty();
    final Set<String> kinds =
        Set.of(
            "infantry",
            "motorized_infantry",
            "artillery",
            "self_propelled_artillery",
            "advanced_artillery",
            "advanced_self_propelled_artillery",
            "light_armor",
            "medium_armor");
    assertThat(candidates.values().stream().flatMap(List::stream))
        .allMatch(u -> u.isOwnedBy(germany) && kinds.contains(u.getType().getName()));

    // the AI's choice, within the limits
    final List<Unit> all = candidates.values().stream().flatMap(List::stream).toList();
    final long onBoard =
        data.getMap().getTerritories().stream()
            .mapToLong(t -> t.getUnitCollection().countMatches(u -> u.isOwnedBy(germany)))
            .sum();
    final Collection<Unit> chosen = ProDak.chooseUnits(germany, DakChoice.CREATE, candidates);
    when(remote.chooseDakUnits(any(), eq(DakChoice.CREATE), anyString(), any())).thenReturn(all);
    final int before = germany.getResources().getQuantity(pus);
    Dak.atPurchaseStart(bridge, germany);
    final List<Unit> box = germany.getUnitCollection().getMatches(Dak::isDak);
    assertThat(box).isNotEmpty().allMatch(u -> u.getType().getName().startsWith("dak_"));
    final Function<Set<String>, Long> count =
        names ->
            box.stream().filter(u -> names.contains(u.getType().getName().substring(4))).count();
    assertThat(count.apply(Set.of("infantry"))).isLessThanOrEqualTo(3);
    assertThat(count.apply(Set.of("motorized_infantry"))).isLessThanOrEqualTo(1);
    assertThat(
            count.apply(
                Set.of(
                    "artillery",
                    "self_propelled_artillery",
                    "advanced_artillery",
                    "advanced_self_propelled_artillery")))
        .isLessThanOrEqualTo(2);
    assertThat(count.apply(Set.of("light_armor", "medium_armor"))).isLessThanOrEqualTo(2);
    assertThat(count.apply(Set.of("medium_armor"))).isLessThanOrEqualTo(1);
    assertThat(germany.getResources().getQuantity(pus)).isEqualTo(before - Math.min(box.size(), 5));
    assertThat(
            data.getMap().getTerritories().stream()
                .mapToLong(t -> t.getUnitCollection().countMatches(u -> u.isOwnedBy(germany)))
                .sum())
        .isEqualTo(onBoard - box.size());
    assertThat(chosen).as("the AI takes some").isNotEmpty();
    // once per game; they wait, never placed
    assertThat(Dak.creationCandidates(data, germany)).isEmpty();
    assertThat(box).allMatch(BuildStages.unitWaitsInBuildQueue());

    // the end of the Place Units Phase: by Supply Path to the zone the AI chooses
    data.getSequence().setRoundAndStep(2, "Place Units", germany);
    when(remote.chooseCivilWarZone(any(), eq(CivilWarChoice.DAK), anyString(), any()))
        .thenAnswer(i -> ProDak.chooseZone(germany, i.getArgument(3)));
    Dak.transfer(bridge, germany);
    assertThat(germany.getUnitCollection().getMatches(Dak::isDak)).isEmpty();
    final Territory where =
        north.stream()
            .map(name -> territory(data, name))
            .filter(t -> t.getUnits().containsAll(box))
            .findFirst()
            .orElseThrow();

    // the desert: no -1 attack and no stop for DAK units; +1 attack for Foreign Legions
    final Territory desert =
        data.getMap().getTerritories().stream()
            .filter(
                t ->
                    TerritoryEffectHelper.getEffects(t).stream()
                        .anyMatch(e -> e.getName().equals("desert")))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    final Unit dakArmor = create(data, desert, germany, "dak_light_armor", 1).get(0);
    final Unit armor = create(data, desert, germany, "light_armor", 1).get(0);
    assertThat(strengthAgainst(data, List.of(dakArmor), List.of(), desert, true, dakArmor))
        .isEqualTo(strengthAgainst(data, List.of(armor), List.of(), desert, true, armor) + 1);
    assertThat(TerritoryEffectHelper.getUnitTypesThatLostBlitz(List.of(desert)))
        .contains(armor.getType())
        .doesNotContain(dakArmor.getType());
    final Unit legion = create(data, desert, france, "foreign_legion", 1).get(0);
    assertThat(strengthAgainst(data, List.of(legion), List.of(), desert, true, legion))
        .isEqualTo(legion.getUnitAttachment().getAttack(france) + 1);
    data.performChange(ChangeFactory.removeUnits(desert, List.of(dakArmor, armor, legion)));

    // a DAK unit eliminated is replaced in a later Production Phase, for 1 IPP
    final Unit lost = box.get(0);
    data.performChange(ChangeFactory.removeUnits(where, List.of(lost)));
    assertThat(Dak.missing(data, germany).getInt(lost.getType())).isEqualTo(1);
    data.getSequence().setRoundAndStep(3, "Purchase", germany);
    when(remote.chooseDakReplacements(any(), anyString(), any()))
        .thenAnswer(i -> ProDak.chooseReplacements(i.getArgument(2)));
    final int beforeReplacing = germany.getResources().getQuantity(pus);
    Dak.atPurchaseStart(bridge, germany);
    assertThat(germany.getUnitCollection().getMatches(Dak::isDak))
        .extracting(Unit::getType)
        .containsExactly(lost.getType());
    assertThat(germany.getResources().getQuantity(pus)).isEqualTo(beforeReplacing - 1);
    assertThat(Dak.missing(data, germany).isEmpty()).isTrue();
    data.getSequence().setRoundAndStep(3, "Place Units", germany);
    Dak.transfer(bridge, germany);
    assertThat(germany.getUnitCollection().getMatches(Dak::isDak)).isEmpty();

    // an upgraded DAK Infantry becomes a DAK Motorized Infantry, and the DAK counts it so
    final UnitType motorized = data.getUnitTypeList().getUnitTypeOrThrow("motorized_infantry");
    final Unit dakInfantry = create(data, where, germany, "dak_infantry", 1).get(0);
    data.performChange(
        Abilities.recordChange(
            germany,
            "Deutsches Afrika Korps#roster",
            Abilities.recorded(germany, "Deutsches Afrika Korps#roster").orElseThrow()
                + ",dak_infantry*1"));
    final UnitType upgradedTo = Dak.upgradeTarget(data, dakInfantry, motorized);
    assertThat(upgradedTo.getName()).isEqualTo("dak_motorized_infantry");
    final Unit infantry = create(data, where, germany, "infantry", 1).get(0);
    assertThat(Dak.upgradeTarget(data, infantry, motorized)).isEqualTo(motorized);
    data.performChange(ChangeFactory.removeUnits(where, List.of(infantry)));
    final Unit dakMotorized = create(data, where, germany, "dak_motorized_infantry", 1).get(0);
    data.performChange(ChangeFactory.removeUnits(where, List.of(dakInfantry)));
    data.performChange(Dak.upgraded(List.of(dakInfantry), List.of(dakMotorized)));
    assertThat(Dak.missing(data, germany).isEmpty()).as("upgraded, not eliminated").isTrue();

    // the recall: the AI recalls none while North Africa is Friendly; to the Home Country
    data.getSequence().setRoundAndStep(3, "Non Combat Move", germany);
    final Map<Territory, List<Unit>> recallable = Dak.recallable(data, germany);
    assertThat(recallable).containsKey(where);
    assertThat(ProDak.chooseUnits(germany, DakChoice.RECALL, recallable)).isEmpty();
    final List<Unit> home = List.copyOf(recallable.get(where));
    when(remote.chooseDakUnits(any(), eq(DakChoice.RECALL), anyString(), any())).thenReturn(home);
    when(remote.chooseCivilWarZone(any(), eq(CivilWarChoice.DAK_RECALL), anyString(), any()))
        .thenAnswer(i -> i.<List<Territory>>getArgument(3).get(0));
    Dak.recall(bridge, germany);
    assertThat(where.getUnits()).doesNotContainAnyElementsOf(home);
    final Territory back =
        data.getMap().getTerritories().stream()
            .filter(t -> t.getUnits().containsAll(home))
            .findFirst()
            .orElseThrow();
    assertThat(PlayerAttachment.isHomeCountry(germany, back)).isTrue();
    assertThat(home).allMatch(Dak::isDak);
  }

  private static int strengthAgainst(
      final GameData data,
      final List<Unit> units,
      final List<Unit> enemies,
      final Territory site,
      final boolean attacking,
      final Unit unit) {
    return CombatValueBuilder.mainCombatValue()
        .enemyUnits(enemies)
        .friendlyUnits(units)
        .side(attacking ? BattleState.Side.OFFENSE : BattleState.Side.DEFENSE)
        .gameSequence(data.getSequence())
        .supportAttachments(data.getUnitTypeList().getSupportRules())
        .lhtrHeavyBombers(false)
        .gameDiceSides(data.getDiceSides())
        .territoryEffects(TerritoryEffectHelper.getEffects(site))
        .build()
        .getPower()
        .getValue(unit);
  }

  @Test
  void strategicObjectivesGiveTheirOtherBonuses() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Objectives.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer ussr = player(japan, "USSR");
    final GamePlayer usa = player(japan, "USA");
    final GamePlayer britain = player(japan, "Great_Britain");
    final GamePlayer italy = player(japan, "Italy");
    data.getSequence().setRoundAndStep(1, "Place Units", japan);
    final Player remote = mock(Player.class);
    final List<List<RecruitmentOption>> offered = new ArrayList<>();
    final List<Function<List<RecruitmentOption>, RecruitmentOption>> answer = new ArrayList<>();
    when(remote.chooseObjectivePlacement(any(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              final List<RecruitmentOption> options = invocation.getArgument(2);
              offered.add(options);
              return answer.isEmpty() ? null : answer.get(0).apply(options);
            });
    final List<List<String>> technologies = new ArrayList<>();
    when(remote.chooseObjectiveTechnology(any(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              technologies.add(List.copyOf(invocation.getArgument(2, List.class)));
              return 1;
            });
    final Function<GamePlayer, IDelegateBridge> bridgeOf =
        p -> {
          final IDelegateBridge b = bridge(data, p, 0);
          when(b.getRemotePlayer(any())).thenReturn(remote);
          return b;
        };

    // Kido Butai: Capital Ships 1 IPP less a stage while completed, then full price again
    final Resource pus = data.getResourceList().getResourceOrThrow("PUs");
    final Function<GamePlayer, Map<String, Integer>> prices =
        p -> {
          final Map<String, Integer> out = new HashMap<>();
          p.getProductionFrontier()
              .getRules()
              .forEach(r -> out.put(r.getAnyResultKey().getName(), r.getCosts().getInt(pus)));
          return out;
        };
    final Map<String, Integer> full = prices.apply(japan);
    assertThat(full).containsKey("battleship_queue3").containsKey("advance_battleship_queue2");
    setMet(data, japan, "Kido Butai");
    ObjectiveBonuses.syncCheaperRules(bridgeOf.apply(japan), japan);
    final Map<String, Integer> cheaper = prices.apply(japan);
    assertThat(cheaper.keySet()).isEqualTo(full.keySet());
    assertThat(cheaper.get("battleship_queue3")).isEqualTo(full.get("battleship_queue3") - 1);
    assertThat(cheaper.get("advance_battleship_queue2"))
        .isEqualTo(full.get("advance_battleship_queue2") - 1);
    assertThat(cheaper.get("fleet_carrier_queue3")).isEqualTo(full.get("fleet_carrier_queue3") - 1);
    assertThat(cheaper.get("destroyer")).isEqualTo(full.get("destroyer"));
    // not for the USA, which has not completed Big Blue Fleet
    assertThat(prices.apply(usa).get("battleship_queue3")).isEqualTo(full.get("battleship_queue3"));
    setMet(data, japan);
    ObjectiveBonuses.syncCheaperRules(bridgeOf.apply(japan), japan);
    assertThat(prices.apply(japan)).isEqualTo(full);

    // Rapid Industrialization: one technology roll, below 15 IPP too
    final int rolls = StagedTechnology.rolls(data, ussr);
    setMet(data, ussr, "Rapid Industrialization");
    assertThat(StagedTechnology.rolls(data, ussr)).isEqualTo(rolls + 1);

    // Winter War: two of the three up one stage, chosen by the USSR, once
    final List<String> three =
        List.of("Advanced Artillery", "Advanced Mechanized Infantry", "Heavy Armor");
    final Function<GamePlayer, Map<String, Integer>> stages =
        p -> {
          final Map<String, Integer> out = new HashMap<>();
          StagedTechnology.options(data, p).stream()
              .filter(o -> three.contains(o.getName()))
              .forEach(o -> out.put(o.getName(), o.stage()));
          return out;
        };
    assertThat(stages.apply(ussr).values()).containsOnly(0);
    setMet(data, ussr, "Winter War");
    ObjectiveBonuses.moveTechnologies(bridgeOf.apply(ussr), ussr);
    assertThat(technologies).hasSize(2);
    assertThat(technologies.get(0)).containsExactlyInAnyOrderElementsOf(three);
    assertThat(technologies.get(1)).hasSize(2).doesNotContain(technologies.get(0).get(1));
    final Map<String, Integer> moved = stages.apply(ussr);
    assertThat(moved.values()).containsExactlyInAnyOrder(0, 1, 1);
    assertThat(moved.get(technologies.get(0).get(1))).isEqualTo(1);
    assertThat(PlayerAttachment.get(ussr).getObjectivesPlaced())
        .filteredOn(s -> s.startsWith("Winter War#tech:"))
        .hasSize(2);
    ObjectiveBonuses.moveTechnologies(bridgeOf.apply(ussr), ussr);
    assertThat(stages.apply(ussr)).isEqualTo(moved);
    // the AI picks one of those offered
    assertThat(ProStagedTechUtils.pickFreeStage(data, ussr, three)).isBetween(0, 2);
    // Stage III before July 1939: nothing yet, and nothing recorded
    final GameData fresh = GameParser.parse(xml, false).orElseThrow();
    fresh.getSequence().setRoundAndStep(1, "Place Units", japan);
    final GamePlayer soviets = fresh.getPlayerList().getPlayerId("USSR");
    final IDelegateBridge freshBridge = bridge(fresh, soviets, 0);
    when(freshBridge.getRemotePlayer(any())).thenReturn(remote);
    for (final StagedTechnology.Option o : StagedTechnology.options(fresh, soviets)) {
      if (three.contains(o.getName())) {
        TechTracker.addAdvance(soviets, freshBridge, o.technology().getTechs().get(0));
        TechTracker.addAdvance(soviets, freshBridge, o.technology().getTechs().get(1));
      }
    }
    setMet(fresh, soviets, "Winter War");
    ObjectiveBonuses.moveTechnologies(freshBridge, soviets);
    assertThat(
            StagedTechnology.options(fresh, soviets).stream()
                .filter(o -> three.contains(o.getName()))
                .map(StagedTechnology.Option::stage))
        .containsOnly(2);
    assertThat(PlayerAttachment.get(soviets).getObjectivesPlaced())
        .noneMatch(s -> s.startsWith("Winter War"));

    // Triumph of Capitalism: one purchased land unit or aircraft at a British factory
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final UnitType fighter = data.getUnitTypeList().getUnitTypeOrThrow("fighter");
    final UnitType destroyer = data.getUnitTypeList().getUnitTypeOrThrow("destroyer");
    data.performChange(ChangeFactory.addUnits(usa, infantry.create(1, usa)));
    data.performChange(ChangeFactory.addUnits(usa, fighter.create(1, usa)));
    data.performChange(ChangeFactory.addUnits(usa, destroyer.create(1, usa)));
    final IDelegateBridge american = bridgeOf.apply(usa);
    offered.clear();
    ObjectiveBonuses.placeBought(american, usa);
    assertThat(offered).isEmpty();
    setMet(data, usa, "Triumph of Capitalism");
    answer.add(
        options -> {
          final RecruitmentOption o =
              options.stream()
                  .filter(x -> x.getUnitType().equals(fighter))
                  .findFirst()
                  .orElseThrow();
          return o.placing(List.of(o.getZones().get(o.getZones().size() - 1)));
        });
    ObjectiveBonuses.placeBought(american, usa);
    assertThat(offered).hasSize(1);
    assertThat(offered.get(0))
        .extracting(RecruitmentOption::getUnitType)
        .containsExactly(infantry, fighter);
    final List<Territory> factories = offered.get(0).get(0).getZones();
    assertThat(factories)
        .isNotEmpty()
        .allMatch(t -> t.isOwnedBy(britain))
        .allMatch(t -> PlayerAttachment.get(britain).getHomeCountry().contains(t));
    final Territory at = factories.get(factories.size() - 1);
    assertThat(
            at.getUnitCollection()
                .countMatches(u -> u.isOwnedBy(usa) && u.getType().equals(fighter)))
        .isEqualTo(1);
    // (the ships on its build queue are in hand too)
    assertThat(usa.getUnitCollection().getUnits())
        .extracting(Unit::getType)
        .contains(infantry, destroyer)
        .doesNotContain(fighter);
    // the AI places the strongest
    assertThat(ProObjectivePlacement.choose(data, usa, offered.get(0)).getUnitType()).isNotNull();
    // declined: nothing placed
    answer.clear();
    ObjectiveBonuses.placeBought(american, usa);
    assertThat(usa.getUnitCollection().countMatches(u -> u.getType().equals(infantry)))
        .isEqualTo(1);

    // Impero Italiano: Supply Paths from Airbase to Airbase, blocked by Enemy Fighters, permanent
    declareWar(data, italy, britain);
    final Territory sicily = territory(data, "Sicily");
    final Territory eritrea = territory(data, "Eritrea");
    final UnitType airbase = data.getUnitTypeList().getUnitTypeOrThrow("airbase");
    data.performChange(ChangeFactory.addUnits(sicily, airbase.create(1, italy)));
    data.performChange(ChangeFactory.addUnits(eritrea, airbase.create(1, italy)));
    assertThat(SupplyPaths.of(data, italy).land()).contains(sicily).doesNotContain(eritrea);
    data.getSequence().setRoundAndStep(1, "Place Units", italy);
    seize(
        data, italy, "Albania", "Cyprus", "Malta", "Crete", "Macedonia", "Peloponnese", "Thessaly");
    Objectives.update(bridge(data, italy, 0), true);
    assertThat(PlayerAttachment.get(italy).getObjectivesMet()).contains("Impero Italiano");
    assertThat(SupplyPaths.of(data, italy).land()).contains(eritrea);
    // by sea to Sicily (which may be interdicted), then by air
    final Optional<List<Territory>> route =
        SupplyPaths.cheapestSeaRoute(data, italy, eritrea, t -> 1.0, (a, b) -> 1.0);
    assertThat(route).isPresent();
    assertThat(route.get()).isNotEmpty().allMatch(Territory::isWater);
    assertThat(data.getMap().getNeighbors(sicily))
        .contains(route.get().get(route.get().size() - 1));
    // lost, but the path stays
    seize(data, britain, "Malta");
    Objectives.update(bridge(data, italy, 0), true);
    assertThat(PlayerAttachment.get(italy).getObjectivesMet()).doesNotContain("Impero Italiano");
    assertThat(SupplyPaths.of(data, italy).land()).contains(eritrea);
    // an Enemy Fighter at the far end closes it
    data.performChange(ChangeFactory.addUnits(eritrea, fighter.create(1, britain)));
    assertThat(SupplyPaths.of(data, italy).land()).doesNotContain(eritrea);
  }

  private static void setMet(final GameData data, final GamePlayer nation, final String... names) {
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(nation), new ArrayList<>(List.of(names)), "objectivesMet"));
  }

  /**
   * Rule 3.3: the Spanish Civil War objective lost for good with Madrid; France's A World Power
   * keeping a point once Paris is liberated; evolution; One China; the fleets in the Pacific;
   * Triumph of Capitalism's incomes; technologies; a railroad link and its bonus in Africa.
   */
  @Test
  void strategicObjectivesOfEveryKind() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Objectives.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer france = player(germany, "France");
    final GamePlayer usa = player(germany, "USA");
    final GamePlayer ussr = player(germany, "USSR");
    final GamePlayer japan = player(germany, "Japan");
    final GamePlayer kmt = player(germany, "KMT");
    final GamePlayer ccp = player(germany, "CCP");
    final GamePlayer nationalists = player(germany, "Spanish_Nationalists");
    data.getSequence().setRoundAndStep(1, "Combat", germany);
    final IDelegateBridge bridge = bridge(data, germany, 0);

    // the Spanish Civil War, lost for good when an Enemy Alliance captures Madrid (the winner
    // takes the loser's land zones, rule 14.1)
    seize(data, nationalists, "Madrid");
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(nationalists), true, "civilWarWon"));
    Objectives.update(bridge, true);
    assertThat(objectivesMet(germany)).contains("Spanish Civil War");
    seize(data, britain, "Madrid");
    Objectives.update(bridge, true);
    assertThat(PlayerAttachment.get(germany).getObjectivesLost())
        .containsExactly("Spanish Civil War");
    seize(data, nationalists, "Madrid");
    Objectives.update(bridge, true);
    assertThat(objectivesMet(germany)).doesNotContain("Spanish Civil War");
    assertThat(Objectives.points(objective(germany, "Spanish Civil War"))).isZero();

    // A World Power: at war with an Axis Major Power; one point kept once France is resurrected
    final Objectives.Objective worldPower = objective(france, "A World Power");
    declareWar(data, germany, france);
    Objectives.update(bridge, true);
    assertThat(Objectives.points(worldPower)).isEqualTo(2);
    assertThat(PlayerAttachment.get(france).getObjectivesKept()).isEmpty();
    data.performChange(
        ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(france), 3, "fallenRound"));
    Objectives.update(bridge, true);
    assertThat(PlayerAttachment.get(france).getObjectivesKept()).containsExactly("A World Power");
    relate(data, germany, france, "Peace");
    Objectives.update(bridge, true);
    assertThat(Objectives.points(worldPower)).isEqualTo(1);

    // Chinese Civil War: evolution; One China: KMT possesses no Chinese Home Country land zone
    data.performChange(
        ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(kmt), true, "majorPower"));
    Objectives.update(bridge, true);
    assertThat(objectivesMet(kmt)).containsExactly("Chinese Civil War");
    assertThat(objectivesMet(ccp)).isEmpty();
    seize(data, japan, objective(ccp, "One China").fields().get("zones").split(":"));
    Objectives.update(bridge, true);
    assertThat(objectivesMet(ccp)).containsExactly("One China");

    // a railroad link through British Commonwealth land zones (Lower Egypt to Sudan here: Cape
    // Town needs railroads built during the game) and its Strategic Rail Movement in Africa
    final PlayerAttachment british = PlayerAttachment.get(britain);
    final int africaRail = StrategicRail.capacity(data, britain, "Africa");
    final int europeRail = StrategicRail.capacity(data, britain, "Europe");
    Objectives.update(bridge, true);
    assertThat(objectivesMet(britain)).doesNotContain("African Colonialism");
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            british,
            new ArrayList<>(
                british.getObjective().stream()
                    .map(v -> v.replace("to=Cape Town", "to=Sudan"))
                    .toList()),
            "objective"));
    Objectives.update(bridge, true);
    assertThat(objectivesMet(britain)).contains("African Colonialism");
    assertThat(StrategicRail.capacity(data, britain, "Africa")).isEqualTo(africaRail + 1);
    assertThat(StrategicRail.capacity(data, britain, "Europe")).isEqualTo(europeRail);
    seize(data, germany, "Upper Egypt");
    Objectives.update(bridge, true);
    assertThat(objectivesMet(britain)).doesNotContain("African Colonialism");

    // Big Blue Fleet, then Kido Butai (only at war with an Allies' Major Power)
    final Territory pacific = territory(data, "P1");
    create(data, pacific, usa, "battleship", 40);
    Objectives.update(bridge, true);
    assertThat(objectivesMet(usa)).contains("Big Blue Fleet");
    create(data, pacific, japan, "heavy_battleship", 40);
    Objectives.update(bridge, true);
    assertThat(objectivesMet(usa)).doesNotContain("Big Blue Fleet");
    assertThat(objectivesMet(japan)).doesNotContain("Kido Butai");
    // Triumph of Capitalism: Great Britain and the USA (11 + 6 IPP) earn over twice the USSR's 4,
    // but the USA must be at war with a Major Power
    assertThat(objectivesMet(usa)).doesNotContain("Triumph of Capitalism");
    declareWar(data, japan, usa);
    Objectives.update(bridge, true);
    assertThat(objectivesMet(japan)).contains("Kido Butai");
    assertThat(objectivesMet(usa)).contains("Triumph of Capitalism");
    // the USSR with Great Britain's and the USA's land zones
    for (final GamePlayer p : List.of(britain, usa)) {
      for (final Territory t : data.getMap().getTerritoriesOwnedBy(p)) {
        data.performChange(ChangeFactory.changeOwner(t, ussr));
      }
    }
    Objectives.update(bridge, true);
    assertThat(objectivesMet(usa)).doesNotContain("Triumph of Capitalism");

    // Soviet Technological Supremacy: Jet Fighters and Strategic Rockets complete
    for (final TechnologyFrontier tech : TechAdvance.getPlayerTechCategories(ussr)) {
      if (List.of("Jet Fighters", "Strategic Rockets").contains(tech.getName())) {
        for (final TechAdvance advance : tech.getTechs()) {
          TechTracker.addAdvance(ussr, bridge(data, ussr, 0), advance);
        }
      }
    }
    Objectives.update(bridge, true);
    assertThat(objectivesMet(ussr)).contains("Soviet Technological Supremacy");
  }

  /**
   * Rules 3.1 to 3.4.1: victory cities score for nations at war with a Major Power; from July 1944
   * the game end die roll, less 1 for each Enemy-possessed Major Power Capital, ends the game for
   * the leading Alliance; a tie for first goes into Sudden Death.
   */
  @Test
  void victoryPointsAndTheGameEnd() {
    ClientSetting.setPreferences(new MemoryPreferences());
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(VictoryPoints.inUse(data), "the full map only");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = data.getPlayerList().getPlayerId("France");
    final GamePlayer usa = data.getPlayerList().getPlayerId("USA");
    final Map<String, Integer> before = VictoryPoints.byAlliance(data);
    assertThat(before).containsOnlyKeys("Allies", "Axis", "Comintern");
    // Berlin and Paris score once Germany and France are at war
    assertThat(VictoryPoints.of(data, germany)).isZero();
    declareWar(data, germany, france);
    assertThat(VictoryPoints.of(data, germany)).isEqualTo(1);
    assertThat(VictoryPoints.of(data, france)).isEqualTo(1);
    assertThat(VictoryPoints.byAlliance(data).get("Axis")).isEqualTo(before.get("Axis") + 1);
    // the game end die roll, from July 1944
    assertThat(VictoryPoints.target(data, 16)).isEmpty();
    assertThat(VictoryPoints.target(data, 17)).hasValue(1);
    assertThat(VictoryPoints.target(data, 20)).hasValue(5);
    assertThat(VictoryPoints.target(data, 30)).hasValue(6);
    // Paris, Enemy-possessed, lowers the roll
    final Territory paris = territory(data, "Paris");
    data.performChange(ChangeFactory.changeOwner(paris, germany));
    assertThat(VictoryPoints.capitalsLost(data)).containsExactly(paris);
    assertThat(VictoryPoints.of(data, germany)).isEqualTo(2);
    assertThat(VictoryPoints.of(data, france)).isZero();
    final Map<String, Integer> now = VictoryPoints.byAlliance(data);
    assertThat(now.get("Axis")).isGreaterThan(Math.max(now.get("Allies"), now.get("Comintern")));

    data.getSequence().setRoundAndStep(16, "Collect Income", usa);
    final IDelegateBridge early = bridge(data, usa, 0);
    VictoryPoints.endOfRound(early);
    verify(early, never()).getRandom(anyInt(), any(), any(), anyString());
    data.getSequence().setRoundAndStep(17, "Collect Income", usa);
    final IDelegateBridge three = bridge(data, usa, 0);
    when(three.getRandom(anyInt(), any(), any(), anyString())).thenReturn(2);
    VictoryPoints.endOfRound(three);
    assertThat(data.getEndRoundDelegate().isGameOver()).isFalse();
    final IDelegateBridge two = bridge(data, usa, 0);
    when(two.getRandom(anyInt(), any(), any(), anyString())).thenReturn(1);
    VictoryPoints.endOfRound(two);
    assertThat(data.getEndRoundDelegate().isGameOver()).isTrue();
    assertThat(data.getEndRoundDelegate().getWinners()).contains(germany).doesNotContain(usa);

    // a tie for first: Sudden Death, then the leading Alliance's roll at the end of a Player Turn
    final GameData tied = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer germany2 = tied.getPlayerList().getPlayerId("Germany");
    final GamePlayer usa2 = tied.getPlayerList().getPlayerId("USA");
    for (final Territory t : tied.getMap().getTerritories()) {
      if (Matches.territoryIsVictoryCity().test(t)) {
        tied.performChange(ChangeFactory.changeOwner(t, tied.getPlayerList().getNullPlayer()));
      }
    }
    tied.getSequence().setRoundAndStep(17, "Collect Income", usa2);
    VictoryPoints.endOfRound(bridge(tied, usa2, 0));
    assertThat(VictoryPoints.inSuddenDeath(tied)).isTrue();
    assertThat(tied.getEndRoundDelegate().isGameOver()).isFalse();
    final IDelegateBridge stillTied = bridge(tied, germany2, 0);
    VictoryPoints.endOfPlayerTurn(stillTied, germany2);
    verify(stillTied, never()).getRandom(anyInt(), any(), any(), anyString());
    tied.performChange(ChangeFactory.changeOwner(territory(tied, "Berlin"), germany2));
    declareWar(tied, germany2, tied.getPlayerList().getPlayerId("France"));
    final IDelegateBridge miss = bridge(tied, germany2, 0);
    when(miss.getRandom(anyInt(), any(), any(), anyString())).thenReturn(5);
    VictoryPoints.endOfPlayerTurn(miss, germany2);
    assertThat(tied.getEndRoundDelegate().isGameOver()).isFalse();
    // once per Calendar Turn, and no end of round roll in Sudden Death
    final IDelegateBridge again = bridge(tied, germany2, 0);
    VictoryPoints.endOfPlayerTurn(again, germany2);
    VictoryPoints.endOfRound(again);
    verify(again, never()).getRandom(anyInt(), any(), any(), anyString());
    tied.getSequence().setRoundAndStep(18, "Collect Income", germany2);
    VictoryPoints.endOfPlayerTurn(bridge(tied, germany2, 0), germany2);
    assertThat(tied.getEndRoundDelegate().isGameOver()).isTrue();
    assertThat(tied.getEndRoundDelegate().getWinners()).contains(germany2);
  }

  @Test
  void recruitmentRolls() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Recruitment.inUse(data), "the full map only");
    final GamePlayer siam = data.getPlayerList().getPlayerId("Siam");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer finland = data.getPlayerList().getPlayerId("Finland");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer ccp = data.getPlayerList().getPlayerId("CCP");
    final GamePlayer vichy = data.getPlayerList().getPlayerId("Vichy");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final GamePlayer nationalists = data.getPlayerList().getPlayerId("Spanish_Nationalists");
    // Controlled Minor Powers roll; Major Powers and nations not Controlled do not
    assertThat(Recruitment.rolls(data, siam)).isTrue();
    assertThat(Recruitment.rolls(data, ccp)).isTrue();
    assertThat(Recruitment.rolls(data, japan)).isFalse();
    assertThat(Recruitment.rolls(data, finland)).isFalse();
    // Finland: only while Controlled and at war with USSR (rule 6.4)
    data.performChange(Control.change(data, finland, germany));
    assertThat(Recruitment.rolls(data, finland)).isFalse();
    declareWar(data, finland, ussr);
    assertThat(Recruitment.rolls(data, finland)).isTrue();

    // offshore land zones do not count; mainland conquests do
    final Territory siamZone = territory(data, "Siam");
    final Territory malaya = territory(data, "British Malaya");
    assertThat(Recruitment.countedZones(data, siam)).containsExactly(siamZone);
    data.performChange(ChangeFactory.changeOwner(malaya, siam));
    data.performChange(ChangeFactory.changeOwner(territory(data, "Hainan"), siam));
    assertThat(Recruitment.countedZones(data, siam)).containsExactly(malaya, siamZone);
    // the Spanish factions count all their land zones, islands and Africa too
    assertThat(Recruitment.countedZones(data, nationalists)).hasSize(5);
    // Vichy: Corsica is in its Home Country; a Foreign Legion, only where there is an IPP value
    final Territory corsica = territory(data, "Corsica");
    final Territory southernFrance = territory(data, "Southern France");
    data.performChange(ChangeFactory.changeOwner(corsica, vichy));
    data.performChange(ChangeFactory.changeOwner(southernFrance, vichy));
    data.performChange(ChangeFactory.changeOwner(territory(data, "Cyprus"), vichy));
    assertThat(Recruitment.countedZones(data, vichy)).containsExactly(corsica, southernFrance);
    assertThat(Recruitment.units(data, vichy).keySet())
        .extracting(UnitType::getName)
        .containsExactly("foreign_legion");
    assertThat(Recruitment.placeableZones(data, vichy, t -> true))
        .contains(southernFrance)
        .allMatch(t -> TerritoryAttachment.getProduction(t) > 0);

    // the options: units where it has possessed land zones since the start of the turn, the
    // advance of a ship on its build queue, the repair of a facility
    final UnitType queued =
        data.getUnitTypeList().stream()
            .filter(t -> t.getUnitAttachment().getNextBuildStage() != null)
            .filter(t -> !t.getUnitAttachment().isInfrastructure())
            .min(Comparator.comparing(UnitType::getName))
            .orElseThrow();
    final Unit ship = queued.create(siam);
    data.performChange(ChangeFactory.addUnits(siam, List.of(ship)));
    final Unit factory = data.getUnitTypeList().getUnitTypeOrThrow("factory_minor").create(siam);
    data.performChange(ChangeFactory.addUnits(siamZone, List.of(factory)));
    data.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(factory, 2)), List.of(siamZone)));
    final List<RecruitmentOption> options = Recruitment.options(data, siam, t -> !t.equals(malaya));
    assertThat(options)
        .extracting(RecruitmentOption::getKind)
        .containsExactly(
            RecruitmentOption.Kind.UNITS,
            RecruitmentOption.Kind.UNITS,
            RecruitmentOption.Kind.SHIP,
            RecruitmentOption.Kind.REPAIR);
    assertThat(options.get(0).describe()).isEqualTo("1 infantry");
    assertThat(options.get(1).getCount()).isEqualTo(2);
    // offshore Hainan does not count for the roll, but recruits may go there
    assertThat(options.get(0).getZones()).containsExactly(territory(data, "Hainan"), siamZone);
    // CCP: units only, in Chinese Home Country
    assertThat(Recruitment.options(data, ccp, t -> true))
        .allMatch(o -> o.getKind() == RecruitmentOption.Kind.UNITS)
        .allMatch(o -> o.getZones().equals(List.of(territory(data, "Shensi"))));

    // a roll above the land zones counted gives nothing
    final Player remote = mock(Player.class);
    final IDelegateBridge miss = bridge(data, siam, 0);
    when(miss.getRemotePlayer(any())).thenReturn(remote);
    when(miss.getRandom(anyInt(), any(), any(), anyString())).thenReturn(2);
    Recruitment.roll(miss, siam, t -> true);
    verify(remote, never()).chooseRecruitment(any(), anyString(), any());
    // at or under: 2 Militia, one in each of two land zones
    final IDelegateBridge hit = bridge(data, siam, 0);
    when(hit.getRemotePlayer(any())).thenReturn(remote);
    when(hit.getRandom(anyInt(), any(), any(), anyString())).thenReturn(1);
    when(remote.chooseRecruitment(any(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              final List<RecruitmentOption> offered = invocation.getArgument(2);
              return offered.get(1).placing(List.of(siamZone, malaya));
            });
    final Predicate<Unit> militia =
        u -> u.getType().getName().equals("militia") && u.isOwnedBy(siam);
    final int inSiam = siamZone.getUnitCollection().countMatches(militia);
    Recruitment.roll(hit, siam, t -> true);
    assertThat(siamZone.getUnitCollection().countMatches(militia)).isEqualTo(inSiam + 1);
    assertThat(malaya.getUnitCollection().countMatches(militia)).isEqualTo(1);
    // an answer not offered gets the first option, in its first land zone
    assertThat(
            Recruitment.valid(options, options.get(0).placing(List.of(territory(data, "Burma")))))
        .satisfies(o -> assertThat(o.getCount()).isEqualTo(1))
        .satisfies(o -> assertThat(o.getZones()).containsExactly(territory(data, "Hainan")));
    // the ship advances a stage; the facility is fully repaired
    final IDelegateBridge take = bridge(data, siam, 0);
    Recruitment.take(take, siam, options.get(2));
    assertThat(siam.getUnitCollection().getUnits())
        .extracting(Unit::getType)
        .contains(queued.getUnitAttachment().getNextBuildStage())
        .doesNotContain(queued);
    Recruitment.take(take, siam, options.get(3));
    assertThat(factory.getUnitDamage()).isZero();

    // the AI: units, the most where an enemy is beside
    final RecruitmentOption quiet = ProRecruitment.choose(data, siam, options);
    assertThat(quiet.getKind()).isEqualTo(RecruitmentOption.Kind.UNITS);
    assertThat(quiet.getCount()).isEqualTo(1);
    declareWar(data, siam, britain);
    data.performChange(
        ChangeFactory.addUnits(
            territory(data, "Burma"),
            List.of(data.getUnitTypeList().getUnitTypeOrThrow("infantry").create(britain))));
    final RecruitmentOption threatened = ProRecruitment.choose(data, siam, options);
    assertThat(threatened.getCount()).isEqualTo(2);
    // Siam, beside Burma, rather than Hainan
    assertThat(threatened.getZones()).containsExactly(siamZone, siamZone);
  }

  @Test
  void spanishCivilWar() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(CivilWar.inUse(data), "the full map only");
    final GamePlayer nationalists = data.getPlayerList().getPlayerId("Spanish_Nationalists");
    final GamePlayer republicans = data.getPlayerList().getPlayerId("Spanish_Republicans");
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = data.getPlayerList().getPlayerId("Great_Britain");
    final Territory madrid = territory(data, "Madrid");
    final Territory galicia = territory(data, "Galicia and León");
    final Territory canaries = territory(data, "Canary Islands");
    final Territory london = territory(data, "London");
    final Territory berlin = territory(data, "Berlin");
    assertThat(CivilWar.ongoing(data, nationalists)).isTrue();
    assertThat(CivilWar.opponent(data, nationalists)).contains(republicans);

    // the factions move only within Spain (all 11 Spanish land zones) and the seas beside it
    final Predicate<Territory> mayEnter = Matches.territoryIsPassableAndNotRestricted(nationalists);
    assertThat(mayEnter.test(madrid)).isTrue();
    assertThat(mayEnter.test(canaries)).isTrue();
    assertThat(mayEnter.test(territory(data, "Spanish Morocco"))).isTrue();
    assertThat(mayEnter.test(territory(data, "Portugal"))).isFalse();
    assertThat(
            data.getMap().getNeighbors(canaries, Matches.territoryIsWater()).stream()
                .allMatch(mayEnter))
        .isTrue();
    assertThat(mayEnter.test(territory(data, "A8"))).isFalse();
    assertThat(Matches.territoryIsPassableAndNotRestricted(germany).test(territory(data, "A8")))
        .isTrue();

    // nobody may declare war on them until the war is won
    final PoliticalActionAttachment onNationalists =
        declaration(data, "Great_Britain", "Spanish_Nationalists");
    assertThat(onNationalists).isNotNull();
    final RulesAttachment won =
        (RulesAttachment)
            data.getPlayerList().getPlayers().stream()
                .map(p -> p.getAttachment("conditionAttachment_Spanish_Nationalists_WonCivilWar"))
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow();
    assertThat(onNationalists.getConditions()).contains(won);
    assertThat(won.isSatisfied(null, bridge(data, britain, 0))).isFalse();
    // and they do not Align while it goes on
    data.performChange(ChangeFactory.changeOwner(london, germany));
    MinorAlignments.afterCombat(bridge(data, germany, 0));
    assertThat(MinorAlignments.incorporated(data, nationalists)).isFalse();
    data.performChange(ChangeFactory.changeOwner(london, britain));

    // the Condor Legion: a German fighter in Supply, for 5 PUs, once a game
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    final int money = germany.getResources().getQuantity(pus);
    final List<Territory> from = CivilWar.condorLegionZones(data, germany);
    assertThat(from).isNotEmpty();
    final Player remote = mock(Player.class);
    final Map<CivilWarChoice, Territory> answers = new HashMap<>();
    when(remote.chooseCivilWarZone(any(), any(), anyString(), any()))
        .thenAnswer(
            invocation -> {
              final List<Territory> offered = invocation.getArgument(3);
              final Territory answer = answers.get(invocation.getArgument(1, CivilWarChoice.class));
              return answer == null ? offered.get(0) : answer;
            });
    final IDelegateBridge create = bridge(data, germany, 11);
    when(create.getRemotePlayer(any())).thenReturn(remote);
    final Predicate<Unit> germanFighter =
        u -> u.isOwnedBy(germany) && u.getType().getName().equals("fighter");
    final int fighters = from.get(0).getUnitCollection().countMatches(germanFighter);
    CivilWar.offerCondorLegion(create, germany);
    assertThat(from.get(0).getUnitCollection().countMatches(germanFighter)).isEqualTo(fighters - 1);
    final Unit legion = CivilWar.condorLegion(data, germany).orElseThrow();
    assertThat(germany.getUnitCollection().getUnits()).contains(legion);
    assertThat(legion.getLendLeaseTo()).isEqualTo(nationalists);
    assertThat(germany.getResources().getQuantity(pus)).isEqualTo(money - 5);
    assertThat(PlayerAttachment.get(republicans).getExtraRecruitmentRolls()).isEqualTo(1);
    assertThat(CivilWar.condorLegionZones(data, germany)).isEmpty();
    // it is not Lend-lease
    assertThat(LendLease.pending(data, germany)).noneMatch(o -> legion.equals(o.unit()));
    // the Spanish Republicans' extra recruitment roll
    final IDelegateBridge rolls = bridge(data, republicans, 0);
    when(rolls.getRemotePlayer(any())).thenReturn(mock(Player.class));
    when(rolls.getRandom(anyInt(), any(), any(), anyString())).thenReturn(11);
    Recruitment.roll(rolls, republicans, t -> true);
    verify(rolls, times(2)).getRandom(anyInt(), any(), any(), anyString());
    assertThat(PlayerAttachment.get(republicans).getExtraRecruitmentRolls()).isZero();

    // in the place step it goes to a land zone the Nationalists possess, and becomes theirs
    final List<Territory> to = CivilWar.transferZones(data, germany, nationalists);
    assertThat(to).allMatch(t -> t.isOwnedBy(nationalists)).isNotEmpty();
    final Territory landing = to.contains(galicia) ? galicia : to.get(0);
    answers.put(CivilWarChoice.CONDOR_LEGION_TRANSFER, landing);
    CivilWar.transferCondorLegion(create, germany);
    assertThat(landing.getUnitCollection().getUnits()).contains(legion);
    assertThat(legion.getOwner()).isEqualTo(nationalists);
    assertThat(legion.getLendLeaseTo()).isNull();
    // no recall while the war goes on
    assertThat(CivilWar.recallZones(data, germany)).isEmpty();
    // the AI sends it where the Republicans threaten most
    assertThat(ProCivilWar.choose(data, germany, CivilWarChoice.CONDOR_LEGION_TRANSFER, to))
        .isIn(to);

    // the end: the Nationalists possess the 6 continental land zones
    final Unit factory =
        madrid.getUnitCollection().getMatches(Matches.unitIsOwnedBy(republicans)).stream()
            .filter(u -> u.getUnitAttachment().isInfrastructure())
            .findFirst()
            .orElseThrow();
    data.performChange(
        ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(factory, 2)), List.of(madrid)));
    for (final Territory t : CivilWar.zones(data, nationalists)) {
      data.performChange(ChangeFactory.changeOwner(t, nationalists));
    }
    CivilWar.afterCombat(bridge(data, nationalists, 0));
    assertThat(CivilWar.won(nationalists)).isTrue();
    assertThat(CivilWar.over(data, republicans)).isTrue();
    assertThat(PlayerAttachment.get(republicans).isEliminated()).isTrue();
    // the Republicans' units are gone, their land zones and facilities the Nationalists', repaired
    assertThat(
            data.getMap().getTerritories().stream()
                .flatMap(t -> t.getUnits().stream())
                .noneMatch(Matches.unitIsOwnedBy(republicans)))
        .isTrue();
    assertThat(canaries.getOwner()).isEqualTo(nationalists);
    assertThat(territory(data, "Rio de Oro").getOwner()).isEqualTo(nationalists);
    assertThat(factory.getOwner()).isEqualTo(nationalists);
    assertThat(factory.getUnitDamage()).isZero();
    // Spain's Home Country is the 6 zones; offshore zones no longer count for recruitment
    final PlayerAttachment spain = PlayerAttachment.get(nationalists);
    assertThat(spain.getHomeCountry())
        .containsExactlyInAnyOrderElementsOf(CivilWar.zones(data, nationalists));
    // (Spain's African land zones are joined to it over land, through Asia; the islands are not)
    assertThat(Recruitment.countedZones(data, nationalists))
        .containsAll(CivilWar.zones(data, nationalists))
        .contains(territory(data, "Spanish Morocco"))
        .doesNotContain(canaries, territory(data, "Balearic Islands"));
    assertThat(Recruitment.rolls(data, nationalists)).isTrue();
    assertThat(Recruitment.rolls(data, republicans)).isFalse();
    // it moves freely; war may be declared on it; no more Lend-lease
    assertThat(nationalists.getRulesAttachment().getMovementRestrictionTerritories()).isNull();
    assertThat(won.isSatisfied(null, bridge(data, britain, 0))).isTrue();
    assertThat(LendLease.barred(data, germany, nationalists)).isPresent();
    // Germany uses Spain's naval facilities as a neutral's
    assertThat(SupplyPaths.friendly(data, nationalists, germany)).isTrue();
    assertThat(SupplyPaths.friendly(data, nationalists, britain)).isFalse();

    // Germany recalls the Condor Legion to its Home Country
    final List<Territory> home = CivilWar.recallZones(data, germany);
    assertThat(home).contains(berlin);
    answers.put(CivilWarChoice.CONDOR_LEGION_RECALL, berlin);
    CivilWar.recallCondorLegion(create, germany);
    assertThat(berlin.getUnitCollection().getUnits()).contains(legion);
    assertThat(legion.getOwner()).isEqualTo(germany);
    assertThat(CivilWar.condorLegion(data, germany)).isEmpty();

    // the Blue Division: an Infantry in Madrid or Berlin each German Place Units Phase
    assertThat(CivilWar.volunteerZones(data, germany, nationalists))
        .containsExactly(madrid, berlin);
    assertThat(
            ProCivilWar.choose(data, germany, CivilWarChoice.VOLUNTEERS, List.of(madrid, berlin)))
        .isEqualTo(berlin);
    answers.put(CivilWarChoice.VOLUNTEERS, madrid);
    final Predicate<Unit> germanInfantry =
        u -> u.isOwnedBy(germany) && u.getType().getName().equals("infantry");
    CivilWar.volunteers(create, germany);
    assertThat(madrid.getUnitCollection().countMatches(germanInfantry)).isEqualTo(1);

    // Nationalist Spain Aligns with Germany when the Axis possesses London
    data.performChange(ChangeFactory.changeOwner(london, germany));
    MinorAlignments.afterCombat(bridge(data, germany, 0));
    assertThat(MinorAlignments.incorporated(data, nationalists)).isTrue();
    assertThat(madrid.getOwner()).isEqualTo(germany);
    // no more volunteers once Madrid has been captured by an Enemy
    declareWar(data, germany, britain);
    data.performChange(ChangeFactory.changeOwner(madrid, britain));
    CivilWar.afterCombat(bridge(data, britain, 0));
    assertThat(spain.isCivilWarVolunteersEnded()).isTrue();
    data.performChange(ChangeFactory.changeOwner(madrid, germany));
    final int inBerlin = berlin.getUnitCollection().countMatches(germanInfantry);
    CivilWar.volunteers(create, germany);
    assertThat(madrid.getUnitCollection().countMatches(germanInfantry)).isEqualTo(1);
    assertThat(berlin.getUnitCollection().countMatches(germanInfantry)).isEqualTo(inBerlin);
  }

  /**
   * Rule 14.2: the Italian Campaign in Abyssinia. Abyssinia attacks only in Eritrea; it wins when
   * it possesses Eritrea, Italy when it possesses Abyssinia, and the first victory counts. After
   * its victory Abyssinia Aligns with France once France is at war with a Major Power; after either
   * victory Italy and France attack each other's units there at peace, as the Monroe Doctrine's
   * attacks (the user's reading, 2026-12-10).
   */
  @Test
  void italianCampaignInAbyssinia() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Campaign.inUse(data), "the full map only");
    final GamePlayer abyssinia = data.getPlayerList().getPlayerId("Abyssinia");
    final GamePlayer italy = player(abyssinia, "Italy");
    final GamePlayer france = player(abyssinia, "France");
    final GamePlayer germany = player(abyssinia, "Germany");
    final Territory home = territory(data, "Abyssinia");
    final Territory eritrea = territory(data, "Eritrea");
    assertThat(Campaign.isCampaigner(abyssinia)).isTrue();
    assertThat(Campaign.against(data, abyssinia)).contains(italy);
    assertThat(abyssinia.isAtWar(italy)).isTrue();
    // "Abyssinia may only attack Italy in Eritrea"
    final Predicate<Territory> mayEnter = Matches.territoryIsPassableAndNotRestricted(abyssinia);
    assertThat(mayEnter.test(home)).isTrue();
    assertThat(mayEnter.test(eritrea)).isTrue();
    assertThat(mayEnter.test(territory(data, "Italian Somaliland"))).isFalse();
    assertThat(mayEnter.test(territory(data, "French Somaliland"))).isFalse();
    assertThat(
            Matches.territoryIsPassableAndNotRestricted(italy)
                .test(territory(data, "Italian Somaliland")))
        .isTrue();
    Campaign.afterCombat(bridge(data, italy, 0));
    assertThat(Campaign.winner(data, abyssinia)).isEmpty();
    assertThat(Campaign.peaceTargets(data, france)).isEmpty();

    // Abyssinia wins by possessing Eritrea; Italy taking Abyssinia later changes nothing
    data.performChange(ChangeFactory.changeOwner(eritrea, abyssinia));
    Campaign.afterCombat(bridge(data, abyssinia, 0));
    assertThat(Campaign.won(data, abyssinia)).isTrue();
    data.performChange(ChangeFactory.changeOwner(home, italy));
    Campaign.afterCombat(bridge(data, italy, 0));
    assertThat(Campaign.winner(data, abyssinia)).contains(abyssinia);
    data.performChange(ChangeFactory.changeOwner(home, abyssinia));
    // it Aligns with France once France is at war with a Major Power
    MinorAlignments.atOnce(bridge(data, france, 0));
    assertThat(MinorAlignments.incorporated(data, abyssinia)).isFalse();
    declareWar(data, france, germany);
    MinorAlignments.atOnce(bridge(data, france, 0));
    assertThat(MinorAlignments.incorporated(data, abyssinia)).isTrue();
    assertThat(home.getOwner()).isEqualTo(france);
    assertThat(eritrea.getOwner()).isEqualTo(france);

    // Italy wins by possessing Abyssinia: Abyssinia never Aligns
    final GameData lost = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer abyssinia2 = lost.getPlayerList().getPlayerId("Abyssinia");
    final GamePlayer italy2 = player(abyssinia2, "Italy");
    final GamePlayer france2 = player(abyssinia2, "France");
    final Territory home2 = territory(lost, "Abyssinia");
    lost.performChange(ChangeFactory.changeOwner(home2, italy2));
    Campaign.afterCombat(bridge(lost, italy2, 0));
    assertThat(Campaign.winner(lost, abyssinia2)).contains(italy2);
    assertThat(Campaign.won(lost, abyssinia2)).isFalse();
    declareWar(lost, france2, player(france2, "Germany"));
    MinorAlignments.atOnce(bridge(lost, france2, 0));
    assertThat(MinorAlignments.incorporated(lost, abyssinia2)).isFalse();

    // France attacks Italian units in Abyssinia at peace, and may conquer it
    assertThat(Campaign.peaceTargets(lost, france2))
        .singleElement()
        .satisfies(t -> assertThat(t.players()).containsExactly(italy2));
    assertThat(Campaign.peaceTargets(lost, italy2))
        .singleElement()
        .satisfies(
            t -> assertThat(t.players()).containsExactly(france2, player(france2, "Free_France")));
    final Territory djibouti = territory(lost, "French Somaliland");
    final List<Unit> italians = create(lost, home2, italy2, "infantry", 1);
    final List<Unit> french = create(lost, djibouti, france2, "infantry", 3);
    final IDelegateBridge bridge = bridge(lost, france2, 0);
    final Player remote = remote(bridge);
    diceByPlayer(bridge, france2, 0, 11);
    when(remote.selectUnitsQuery(any(), any(), anyString()))
        .thenAnswer(i -> home2.equals(i.getArgument(0)) ? french : List.of());
    lost.getSequence().setRoundAndStep(1, "Combat Move", france2);
    PeaceAttacks.afterCombatMove(bridge);
    verify(remote).selectUnitsQuery(eq(home2), any(), anyString());
    assertThat(home2.getUnits()).doesNotContainAnyElementsOf(italians).containsAll(french);
    assertThat(home2.getOwner()).isEqualTo(france2);
    assertThat(france2.isAtWar(italy2)).isFalse();

    // the AI attacks back where it is clearly the stronger
    italy2.setWhoAmI("AI:Hard (AI)");
    final List<Unit> army =
        create(lost, territory(lost, "Italian Somaliland"), italy2, "infantry", 12);
    final IDelegateBridge italian = bridge(lost, italy2, 0);
    remote(italian);
    diceByPlayer(italian, italy2, 0, 11);
    lost.getSequence().setRoundAndStep(1, "Combat Move", italy2);
    PeaceAttacks.afterCombatMove(italian);
    assertThat(home2.getUnits()).doesNotContainAnyElementsOf(french).containsAll(army);
    assertThat(home2.getOwner()).isEqualTo(italy2);
    assertThat(italy2.isAtWar(france2)).isFalse();
  }

  /**
   * Rules 15.2, 15.7 and 1.12: KMT and CCP place infantry and cavalry in Chinese Home Country
   * without a factory; CCP places artillery where a railroad joins a Soviet land zone (Comintern
   * Brothers); KMT places artillery in Yunnan while the Burma Road is open, which also carries
   * Lend-lease through the Himalayas, as the Ledo Road does from Bengal.
   */
  @Test
  void chineseProductionWithoutFactories() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Evolution.inUse(data), "the full map only");
    final GamePlayer kmt = data.getPlayerList().getPlayerId("KMT");
    final GamePlayer ccp = player(kmt, "CCP");
    final GamePlayer ussr = player(kmt, "USSR");
    final GamePlayer japan = player(kmt, "Japan");
    final GamePlayer fec = player(kmt, "FEC");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final UnitType cavalry = data.getUnitTypeList().getUnitTypeOrThrow("cavalry");
    final UnitType artillery = data.getUnitTypeList().getUnitTypeOrThrow("artillery");
    final Territory shensi = territory(data, "Shensi");
    final Territory yunnan = territory(data, "Yunnan");
    final Territory burma = territory(data, "Burma");
    final Territory bengal = territory(data, "Bengal");
    data.getSequence().setRoundAndStep(1, "Place Units", ccp);

    // Decentralized Production: in Chinese Home Country, held since the start of the turn
    assertThat(PlacementLimits.factorylessCapacity(infantry, shensi, ccp, List.of(), true))
        .isEqualTo(Integer.MAX_VALUE);
    assertThat(PlacementLimits.factorylessCapacity(cavalry, shensi, ccp, List.of(), true))
        .isEqualTo(Integer.MAX_VALUE);
    assertThat(PlacementLimits.factorylessCapacity(infantry, shensi, ccp, List.of(), false))
        .isZero();
    assertThat(PlacementLimits.factorylessCapacity(artillery, shensi, ccp, List.of(), true))
        .isZero();
    assertThat(SpecialProduction.decentralized(ccp, artillery)).isFalse();

    // Comintern Brothers: none until CCP possesses a land zone a railroad joins to the USSR
    assertThat(SpecialProduction.purchaseError(ccp, artillery)).isPresent();
    final Territory border =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && !t.isOwnedBy(ussr))
            .filter(
                t ->
                    TerritoryAttachment.get(t)
                        .map(ta -> ta.getRailroads().stream().anyMatch(n -> n.isOwnedBy(ussr)))
                        .orElse(false))
            .min(Comparator.comparing(Territory::getName))
            .orElseThrow();
    data.performChange(ChangeFactory.changeOwner(border, ccp));
    assertThat(SpecialProduction.sites(ccp, artillery)).containsExactly(border);
    assertThat(SpecialProduction.purchaseError(ccp, artillery)).isEmpty();
    assertThat(PlacementLimits.factorylessCapacity(artillery, border, ccp, List.of(), true))
        .isEqualTo(Integer.MAX_VALUE);
    assertThat(SpecialProduction.sites(ccp, infantry)).isEmpty();

    // the Burma Road: from July 1938, KMT at war with Japan, KMT in Yunnan, the Allies in Burma
    data.performChange(ChangeFactory.changeOwner(yunnan, kmt));
    final Supplier<Optional<SupplyPaths.Delivery>> toYunnan =
        () ->
            SupplyPaths.deliveryRoute(
                data,
                fec,
                kmt,
                Set.of(yunnan),
                false,
                0,
                Interdiction.seaCost(data, fec, kmt),
                Interdiction.stepCost(data, fec));
    assertThat(SpecialProduction.openRoads(data)).isEmpty();
    assertThat(SpecialProduction.purchaseError(kmt, artillery)).isPresent();
    assertThat(toYunnan.get()).as("the Himalayas are impassable").isEmpty();
    data.getSequence().setRoundAndStep(5, "Place Units", kmt);
    assertThat(SpecialProduction.openRoads(data)).as("not at war yet").isEmpty();
    declareWar(data, kmt, japan);
    assertThat(SpecialProduction.openRoads(data))
        .containsEntry(burma, Set.of(yunnan, bengal))
        .containsEntry(yunnan, Set.of(burma))
        .containsEntry(bengal, Set.of(burma));
    assertThat(SpecialProduction.sites(kmt, artillery)).containsExactly(yunnan);
    assertThat(SpecialProduction.purchaseError(kmt, artillery)).isEmpty();
    assertThat(toYunnan.get())
        .hasValueSatisfying(
            d -> {
              assertThat(d.destination()).isEqualTo(yunnan);
              assertThat(d.seas()).as("by land").isEmpty();
            });
    // the Ledo Road needs the Burma Road and the Allies in Bengal
    data.performChange(ChangeFactory.changeOwner(bengal, japan));
    assertThat(SpecialProduction.openRoads(data)).doesNotContainKey(bengal);
    data.performChange(ChangeFactory.changeOwner(bengal, fec));
    data.performChange(ChangeFactory.changeOwner(burma, japan));
    assertThat(SpecialProduction.openRoads(data)).isEmpty();
    assertThat(SpecialProduction.sites(kmt, artillery)).isEmpty();
  }

  /**
   * Rule 14.3.1: KMT and CCP evolve to Major Powers when their land zones add to 13 IPP. Until then
   * they move only in Chinese Home Country and the sea zones beside it, and do not research or move
   * by Strategic Naval Movement. On evolving they choose a Capital and get a factory there (a Major
   * Factory in a city), buy from their Major Power chart, may declare war on any nation, end the
   * Chinese Truce, and keep Decentralized Production for the rest of their own Player Turn.
   */
  @Test
  void chinaEvolvesToAMajorPower() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Evolution.inUse(data), "the full map only");
    final GamePlayer kmt = data.getPlayerList().getPlayerId("KMT");
    final GamePlayer ccp = player(kmt, "CCP");
    final GamePlayer japan = player(kmt, "Japan");
    final PlayerAttachment pa = PlayerAttachment.get(kmt);
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final Territory burma = territory(data, "Burma");
    assertThat(pa.isMajorPower()).isFalse();
    assertThat(pa.getRetainCapitalProduceNumber()).as("income without a Capital").isZero();
    assertThat(Evolution.ipp(data, kmt)).isLessThan(13);
    assertThat(Evolution.ipp(data, ccp)).isLessThan(13);
    assertThat(Matches.territoryIsPassableAndNotRestricted(kmt).test(burma)).isFalse();
    assertThat(Matches.territoryIsPassableAndNotRestricted(kmt).test(territory(data, "Yunnan")))
        .isTrue();
    assertThat(StagedTechnology.rolls(data, kmt)).isZero();
    assertThat(StrategicNaval.capacity(data, kmt)).isZero();
    assertThat(kmt.getProductionFrontier().getName()).isEqualTo("production_KMT");
    sign(data, kmt, ccp, "Chinese Truce");
    assertThat(Treaties.between(data, kmt, ccp)).isPresent();
    declareWar(data, kmt, japan);
    assertThat(
            condition(japan, "conditionAttachment_Japan_AtWarWithMajorPower")
                .isSatisfied(null, bridge(data, japan, 0)))
        .as("KMT is not a Major Power yet")
        .isFalse();
    assertThat(
            condition(kmt, "conditionAttachment_KMT_DeclareWar_Germany_Because2")
                .isSatisfied(null, bridge(data, kmt, 0)))
        .isFalse();

    // KMT's land zones reach 13 IPP in its own turn
    data.getSequence().setRoundAndStep(3, "Place Units", kmt);
    for (final String name :
        PlayerAttachment.get(kmt).getHomeCountry().stream()
            .map(Territory::getName)
            .sorted()
            .toList()) {
      if (Evolution.ipp(data, kmt) >= 13) {
        break;
      }
      final Territory t = territory(data, name);
      if (!t.isOwnedBy(ccp)) {
        data.performChange(ChangeFactory.changeOwner(t, kmt));
      }
    }
    assertThat(Evolution.ipp(data, kmt)).isGreaterThanOrEqualTo(13);
    final List<Territory> options = Evolution.capitalOptions(data, kmt);
    final Territory capital = ProCivilWar.choose(data, kmt, CivilWarChoice.CAPITAL, options);
    assertThat(options).contains(capital);
    assertThat(Evolution.factory(data, kmt, capital)).isPresent();
    final IDelegateBridge bridge = bridge(data, kmt, 0);
    final Player remote = remote(bridge);
    when(remote.chooseCivilWarZone(eq(kmt), eq(CivilWarChoice.CAPITAL), anyString(), any()))
        .thenReturn(capital);
    Evolution.update(bridge);
    verify(remote).chooseCivilWarZone(eq(kmt), eq(CivilWarChoice.CAPITAL), anyString(), any());
    assertThat(pa.isMajorPower()).isTrue();
    assertThat(pa.getRetainCapitalProduceNumber()).isOne();
    assertThat(Evolution.hasEvolved(kmt)).isTrue();
    assertThat(Evolution.hasEvolved(ccp)).isFalse();
    assertThat(TerritoryAttachment.get(capital).orElseThrow().getCapital()).contains("KMT");
    final boolean city =
        TerritoryAttachment.get(capital).orElseThrow().getTerritoryEffect().stream()
            .anyMatch(e -> e.getName().equals("city"));
    assertThat(capital.getUnitCollection().getMatches(Matches.unitIsOwnedBy(kmt)))
        .anySatisfy(
            u ->
                assertThat(u.getType().getName())
                    .isEqualTo(city ? "factory_major" : "factory_medium"));
    assertThat(kmt.getProductionFrontier().getName()).isEqualTo("production_KMT_major");
    assertThat(kmt.getProductionFrontier().getRules()).hasSizeGreaterThan(5);
    assertThat(Matches.territoryIsPassableAndNotRestricted(kmt).test(burma)).isTrue();
    assertThat(StrategicNaval.capacity(data, kmt)).isPositive();
    // "If either faction evolves to Major Power, the truce is automatically terminated"
    assertThat(Treaties.between(data, kmt, ccp)).isEmpty();
    assertThat(kmt.isAtWar(ccp)).isTrue();
    // Decentralized Production for the rest of this Player Turn only
    assertThat(SpecialProduction.decentralized(kmt, infantry)).isTrue();
    data.getSequence().setRoundAndStep(3, "Place Units", japan);
    assertThat(SpecialProduction.decentralized(kmt, infantry)).isFalse();
    // evolution happens once
    Evolution.update(bridge);
    verify(remote).chooseCivilWarZone(eq(kmt), eq(CivilWarChoice.CAPITAL), anyString(), any());
    // "Any other nation: Yes, once evolved to Major Power"
    assertThat(
            condition(kmt, "conditionAttachment_KMT_DeclareWar_Germany_Because2")
                .isSatisfied(null, bridge))
        .isTrue();
    assertThat(
            condition(ccp, "conditionAttachment_CCP_DeclareWar_Germany_Because2")
                .isSatisfied(null, bridge))
        .isFalse();
    // Japan at war with KMT is at war with a Major Power now (income, wartime bonuses)
    assertThat(
            condition(japan, "conditionAttachment_Japan_AtWarWithMajorPower")
                .isSatisfied(null, bridge))
        .isTrue();
  }

  private static RulesAttachment condition(final GamePlayer player, final String name) {
    return (RulesAttachment) Objects.requireNonNull(player.getAttachment(name), name);
  }

  /** An influence roll on {@code target} spending {@code ipp}; the die shows {@code die} + 1. */
  @SuppressWarnings("unchecked")
  private static Player influence(
      final IDelegateBridge bridge, final GamePlayer target, final int ipp) {
    final Player remote = remote(bridge);
    final int die = bridge.getRandom(12, 1, null, null, "")[0];
    when(bridge.getRandom(anyInt(), any(), any(), anyString())).thenReturn(die);
    when(remote.chooseInfluence(any(), anyString(), any()))
        .thenAnswer(
            i ->
                ((List<InfluenceOption>) i.getArgument(2))
                    .stream()
                        .filter(o -> o.getTarget().equals(target))
                        .findFirst()
                        .map(o -> o.withSpend(ipp))
                        .orElse(null));
    return remote;
  }

  /**
   * Rule 15.2 Spreading Influence: in its Place Units Phase CCP may roll on a warlord next to an
   * Influencing Zone (glossary 0.2), succeeding at or under the adjacent land zones it possesses,
   * less 1 for each IPP spent (up to that number, the user's reading); a 12 backfires to KMT.
   */
  @Test
  void ccpSpreadsInfluence() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Influence.inUse(data), "the full map only");
    final GamePlayer ccp = data.getPlayerList().getPlayerId("CCP");
    final GamePlayer hopeh = player(ccp, "Warlord_Hopeh");
    final Territory shensi = territory(data, "Shensi");
    final Territory hopehZone = territory(data, "Hopeh");
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    setPus(data, ccp, 2);
    // nothing recorded at the beginning of the turn: no Influencing Zone
    data.getSequence().setRoundAndStep(1, "Place Units", ccp);
    assertThat(Influence.options(data, ccp)).isEmpty();
    Influence.atStepStart(bridge(data, ccp, 0));
    assertThat(Influence.influencingZones(data, ccp)).containsExactly(shensi);
    final List<InfluenceOption> options = Influence.options(data, ccp);
    assertThat(options)
        .extracting(o -> o.getTarget().getName())
        .containsExactlyInAnyOrder("Warlord_Hopeh", "Warlord_Tsinghai", "Warlord_Suiyuan");
    assertThat(options)
        .allSatisfy(
            o -> {
              assertThat(o.getSuccess()).as("Shensi alone").isEqualTo(1);
              assertThat(o.getMaxSpend()).isEqualTo(1);
            });
    // the AI rolls, spending what raises its chance
    assertThat(ProInfluence.choose(data, ccp, options))
        .satisfies(o -> assertThat(o.getSpend()).isEqualTo(1));
    // a 2, less 1 IPP: Warlord Hopeh's land zones and units become CCP's
    final List<Unit> warlordUnits = hopehZone.getMatches(Matches.unitIsOwnedBy(hopeh));
    final IDelegateBridge roll = bridge(data, ccp, 1);
    final Player remote = influence(roll, hopeh, 1);
    Influence.roll(roll, ccp);
    verify(remote).chooseInfluence(eq(ccp), anyString(), any());
    assertThat(ccp.getResources().getQuantity(pus)).isEqualTo(1);
    assertThat(hopehZone.getOwner()).isEqualTo(ccp);
    assertThat(territory(data, "Beiping").getOwner()).isEqualTo(ccp);
    assertThat(warlordUnits).allSatisfy(u -> assertThat(u.getOwner()).isEqualTo(ccp));
    assertThat(MinorAlignments.incorporated(data, hopeh)).isTrue();
    // one roll per Place Units Phase
    Influence.roll(roll, ccp);
    verify(remote).chooseInfluence(eq(ccp), anyString(), any());

    // a 12 backfires, whatever is spent
    final GameData backfire = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer ccp2 = backfire.getPlayerList().getPlayerId("CCP");
    final GamePlayer tsinghai = player(ccp2, "Warlord_Tsinghai");
    backfire.getSequence().setRoundAndStep(1, "Place Units", ccp2);
    Influence.atStepStart(bridge(backfire, ccp2, 0));
    final IDelegateBridge twelve = bridge(backfire, ccp2, 11);
    influence(twelve, tsinghai, 1);
    Influence.roll(twelve, ccp2);
    assertThat(territory(backfire, "Tsinghai").getOwner()).isEqualTo(player(ccp2, "KMT"));

    // a 3, less 1, fails; declining spends nothing
    final GameData fails = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer ccp3 = fails.getPlayerList().getPlayerId("CCP");
    fails.getSequence().setRoundAndStep(1, "Place Units", ccp3);
    Influence.atStepStart(bridge(fails, ccp3, 0));
    final IDelegateBridge three = bridge(fails, ccp3, 2);
    influence(three, player(ccp3, "Warlord_Suiyuan"), 1);
    Influence.roll(three, ccp3);
    assertThat(territory(fails, "Suiyuan").getOwner().getName()).isEqualTo("Warlord_Suiyuan");
    // the Influencing Zone needs a unit there since the beginning of the turn
    final GameData moved = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer ccp4 = moved.getPlayerList().getPlayerId("CCP");
    moved.getSequence().setRoundAndStep(1, "Place Units", ccp4);
    Influence.atStepStart(bridge(moved, ccp4, 0));
    final Territory shensi4 = territory(moved, "Shensi");
    moved.performChange(ChangeFactory.removeUnits(shensi4, shensi4.getUnitCollection().getUnits()));
    assertThat(Influence.options(moved, ccp4)).isEmpty();
  }

  /**
   * Rule 15.4: Japan's influence roll counts the land zones of the Minor Powers it plays (the
   * user's reading); a warlord it wins becomes the Dadao Government, which Aligns with Japan only
   * once Japan is at war with China and a Major Power. Attacks on it are not attacks on China, and
   * KMT and CCP may attack it by combat move.
   */
  @Test
  void japanCreatesTheDadaoGovernment() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Influence.inUse(data), "the full map only");
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    final GamePlayer dadao = player(japan, "Dadao_Government");
    final GamePlayer hopeh = player(japan, "Warlord_Hopeh");
    final GamePlayer kmt = player(japan, "KMT");
    final GamePlayer ussr = player(japan, "USSR");
    final Territory beiping = territory(data, "Beiping");
    final Territory hopehZone = territory(data, "Hopeh");
    assertThat(Influence.counted(data, japan)).contains(japan, player(japan, "Siam"), dadao);
    assertThat(Eliminations.isEliminated(data, dadao)).as("not yet created").isTrue();
    // before it exists the Dadao Government does not Align
    declareWar(data, japan, kmt);
    declareWar(data, japan, ussr);
    MinorAlignments.atOnce(bridge(data, japan, 0));
    assertThat(MinorAlignments.incorporated(data, dadao)).isFalse();
    final GameData fresh = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer japan2 = fresh.getPlayerList().getPlayerId("Japan");
    final GamePlayer dadao2 = player(japan2, "Dadao_Government");
    final GamePlayer hopeh2 = player(japan2, "Warlord_Hopeh");
    final GamePlayer kmt2 = player(japan2, "KMT");
    final Territory beiping2 = territory(fresh, "Beiping");
    final Territory hopehZone2 = territory(fresh, "Hopeh");

    // Rehe is Japan's Influencing Zone next to Beiping
    fresh.getSequence().setRoundAndStep(1, "Place Units", japan2);
    Influence.atStepStart(bridge(fresh, japan2, 0));
    assertThat(Influence.influencingZones(fresh, japan2)).contains(territory(fresh, "Rehe"));
    final InfluenceOption onHopeh =
        Influence.options(fresh, japan2).stream()
            .filter(o -> o.getTarget().equals(hopeh2))
            .findFirst()
            .orElseThrow();
    assertThat(onHopeh.getSuccess()).isEqualTo(1);
    final IDelegateBridge roll = bridge(fresh, japan2, 1);
    influence(roll, hopeh2, 1);
    Influence.roll(roll, japan2);
    assertThat(beiping2.getOwner()).isEqualTo(dadao2);
    assertThat(hopehZone2.getOwner()).isEqualTo(dadao2);
    assertThat(Eliminations.isEliminated(fresh, dadao2)).isFalse();
    assertThat(MinorAlignments.incorporated(fresh, hopeh2)).isTrue();
    // next turn the Dadao Government's land zones count for Japan
    fresh.getSequence().setRoundAndStep(2, "Place Units", japan2);
    Influence.atStepStart(bridge(fresh, japan2, 0));
    final Territory suiyuan = territory(fresh, "Suiyuan");
    final long expected =
        fresh.getMap().getNeighbors(suiyuan, Matches.territoryIsLand()).stream()
            .filter(t -> t.isOwnedBy(japan2) || t.isOwnedBy(dadao2))
            .count();
    assertThat(Influence.options(fresh, japan2))
        .filteredOn(o -> o.getTarget().getName().equals("Warlord_Suiyuan"))
        .singleElement()
        .satisfies(o -> assertThat(o.getSuccess()).isEqualTo((int) expected));

    // KMT may attack it by combat move, war on it alone
    final PoliticalActionAttachment onDadao = declaration(fresh, "KMT", "Dadao_Government");
    assertThat(onDadao.isByCombatMove()).isTrue();
    assertThat(mayDeclareWar(fresh, "KMT", "Dadao_Government")).isTrue();
    // an attack on its land zones is not an attack on China: the warlords stay
    final GamePlayer ussr2 = player(japan2, "USSR");
    fresh.getSequence().setRoundAndStep(2, "Combat Move", ussr2);
    ChineseWarlords.atStepStart(bridge(fresh, ussr2, 0));
    assertThat(PlayerAttachment.get(dadao2).getZonesAtCombatStart())
        .containsExactlyInAnyOrder("Beiping", "Hopeh");
    declareWar(fresh, ussr2, dadao2);
    fresh.performChange(ChangeFactory.changeOwner(beiping2, ussr2));
    AbstractMoveDelegate.getBattleTracker(fresh).addToConquered(beiping2);
    ChineseWarlords.afterCombat(bridge(fresh, ussr2, 0));
    assertThat(suiyuan.getOwner().getName()).isEqualTo("Warlord_Suiyuan");

    // "If Japan is at war with both China and a Major Power, Dadao Aligns with Japan"
    declareWar(fresh, japan2, kmt2);
    MinorAlignments.atOnce(bridge(fresh, japan2, 0));
    assertThat(MinorAlignments.incorporated(fresh, dadao2)).as("no Major Power yet").isFalse();
    declareWar(fresh, japan2, player(japan2, "Great_Britain"));
    MinorAlignments.atOnce(bridge(fresh, japan2, 0));
    assertThat(MinorAlignments.incorporated(fresh, dadao2)).isTrue();
    assertThat(hopehZone2.getOwner()).isEqualTo(japan2);
    assertThat(hopeh.isAtWar(japan)).isFalse();
    assertThat(beiping.getOwner()).isEqualTo(hopeh);
    assertThat(hopehZone.getOwner()).isEqualTo(hopeh);
  }

  /**
   * Rule 15.7 Low Morale: KMT infantry and cavalry that roll 10 or more go back to the land zone
   * they attacked from, in every round of a battle and, into an empty land zone, at the move (the
   * user's readings); breaking the truce, those in shared land zones are eliminated on 10 or more.
   * Not once KMT is a Major Power.
   */
  @Test
  void kmtLowMorale() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Evolution.inUse(data), "the full map only");
    final GamePlayer kmt = data.getPlayerList().getPlayerId("KMT");
    final GamePlayer kwangtung = player(kmt, "Warlord_Kwangtung");
    final Territory hunan = territory(data, "Hunan");
    final Territory kwangtungZone = territory(data, "Kwangtung");
    assertThat(LowMorale.applies(kmt)).isTrue();
    assertThat(LowMorale.applies(player(kmt, "CCP"))).isFalse();
    declareWar(data, kmt, kwangtung);
    final List<Unit> attackers = hunan.getMatches(Matches.unitIsOwnedBy(kmt));
    assertThat(attackers).isNotEmpty().allMatch(LowMorale::subject);

    // a battle: every KMT die shows 10, the defenders all miss; they go back to Hunan
    final IDelegateBridge bridge = bridge(data, kmt, 0);
    diceByPlayer(bridge, kmt, 9, 11);
    final MoveDelegate moves = combatMove(data, bridge, kmt);
    assertThat(moves.performMove(new MoveDescription(attackers, new Route(hunan, kwangtungZone))))
        .isEmpty();
    moves.end();
    fightAt(data, bridge, kmt, kwangtungZone);
    assertThat(hunan.getUnits()).containsAll(attackers);
    assertThat(kwangtungZone.getOwner()).isEqualTo(kwangtung);
    assertThat(kwangtungZone.getUnits()).noneMatch(Matches.unitIsOwnedBy(kmt));

    // into an empty land zone they roll at the move: on 10 they stay, on 1 they take it
    final GameData empty = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer kmt2 = empty.getPlayerList().getPlayerId("KMT");
    final GamePlayer hopeh = player(kmt2, "Warlord_Hopeh");
    final Territory shantung = territory(empty, "Shantung");
    final Territory hopehZone = territory(empty, "Hopeh");
    empty.performChange(
        ChangeFactory.removeUnits(hopehZone, hopehZone.getMatches(Matches.unitIsOwnedBy(hopeh))));
    declareWar(empty, kmt2, hopeh);
    final List<Unit> infantry =
        shantung.getMatches(Matches.unitIsOwnedBy(kmt2).and(LowMorale::subject));
    assertThat(infantry).isNotEmpty();
    final MoveDelegate stay = combatMove(empty, bridge(empty, kmt2, 9), kmt2);
    assertThat(stay.performMove(new MoveDescription(infantry, new Route(shantung, hopehZone))))
        .isEmpty();
    assertThat(shantung.getUnits()).containsAll(infantry);
    assertThat(hopehZone.getOwner()).isEqualTo(hopeh);
    assertThat(infantry).noneMatch(Unit::hasMovementLeft);
    final List<Unit> fresh =
        create(empty, shantung, kmt2, "infantry", 1).stream().filter(LowMorale::subject).toList();
    final MoveDelegate go = combatMove(empty, bridge(empty, kmt2, 0), kmt2);
    assertThat(go.performMove(new MoveDescription(fresh, new Route(shantung, hopehZone))))
        .isEmpty();
    assertThat(hopehZone.getOwner()).isEqualTo(kmt2);
    assertThat(go.getMovesMade()).singleElement().matches(m -> !m.getCanUndo());

    // breaking the truce: KMT infantry in a land zone shared with CCP, eliminated on 10
    final GameData truce = GameParser.parse(xml, false).orElseThrow();
    final GamePlayer kmt3 = truce.getPlayerList().getPlayerId("KMT");
    final GamePlayer ccp3 = player(kmt3, "CCP");
    final Territory shensi = territory(truce, "Shensi");
    final List<Unit> shared = create(truce, shensi, kmt3, "infantry", 2);
    truce.getSequence().setRoundAndStep(1, "Combat Move", kmt3);
    assertThat(kmt3.isAtWar(ccp3)).isTrue();
    Treaties.sharedZoneBattles(bridge(truce, kmt3, 9));
    assertThat(shensi.getUnits()).doesNotContainAnyElementsOf(shared);
    assertThat(AbstractMoveDelegate.getBattleTracker(truce).hasPendingNonBombingBattle(shensi))
        .isFalse();
    final List<Unit> shared2 = create(truce, shensi, kmt3, "infantry", 2);
    Treaties.sharedZoneBattles(bridge(truce, kmt3, 0));
    assertThat(shensi.getUnits()).containsAll(shared2);
    assertThat(AbstractMoveDelegate.getBattleTracker(truce).hasPendingNonBombingBattle(shensi))
        .isTrue();

    // the battle calculator, and so the AI's plans, count on it
    assertThat(kmtWinsAtKwangtung(empty, true)).isLessThan(kmtWinsAtKwangtung(empty, false) - 5);

    // an evolved KMT no longer suffers it
    data.performChange(
        ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(kmt), true, "majorPower"));
    assertThat(LowMorale.applies(kmt)).isFalse();
  }

  /** How often (in percent) 6 KMT infantry beat 4 infantry in Kwangtung, with Low Morale or not. */
  private static double kmtWinsAtKwangtung(final GameData data, final boolean lowMorale) {
    final GamePlayer kmt = data.getPlayerList().getPlayerId("KMT");
    final GamePlayer warlord = player(kmt, "Warlord_Kwangtung");
    final Territory kwangtung = territory(data, "Kwangtung");
    final List<Unit> attackers = create(data, territory(data, "Hunan"), kmt, "infantry", 6);
    final List<Unit> defenders = create(data, kwangtung, warlord, "infantry", 4);
    final int roll = PlayerAttachment.get(kmt).getLowMoraleRoll();
    if (!lowMorale) {
      data.performChange(
          ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(kmt), 0, "lowMoraleRoll"));
    }
    final ConcurrentBattleCalculator calculator = new ConcurrentBattleCalculator();
    try {
      calculator.setGameData(data).get();
      return 100
          * calculator
              .calculate(
                  kmt,
                  warlord,
                  kwangtung,
                  attackers,
                  defenders,
                  List.of(),
                  TerritoryEffectHelper.getEffects(kwangtung),
                  false,
                  1000)
              .getAttackerWinPercent();
    } catch (final InterruptedException | java.util.concurrent.ExecutionException e) {
      throw new IllegalStateException(e);
    } finally {
      calculator.setGameData(null);
      data.performChange(
          ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(kmt), roll, "lowMoraleRoll"));
    }
  }

  /**
   * International Red Aid by the AI: its only air transport goes from Moscow to where it can fly to
   * CCP, stays there, and delivers a Militia upgrade.
   */
  @Test
  void aiFliesInternationalRedAid() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(LendLease.inUse(data), "the full map only");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer ccp = player(ussr, "CCP");
    final UnitType upgrade = data.getUnitTypeList().getUnitTypeOrThrow("upgrade_militia");
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    int round = 1;
    for (; round <= 4 && !LendLease.couldDeliverByAir(data, ussr, ccp, upgrade); round++) {
      data.getSequence().setRoundAndStep(round, "Non Combat Move", ussr);
      moves.setDelegateBridgeAndPlayer(bridge(data, ussr, 0));
      moves.start();
      assertThat(ProRedAid.station(data, ussr, moves)).as("round " + round).hasSize(1);
      moves.end();
    }
    log.info("GW1936 Red Aid: the AI's air transport is in place after {} rounds", round - 1);
    assertThat(LendLease.couldDeliverByAir(data, ussr, ccp, upgrade)).isTrue();

    data.getSequence().setRoundAndStep(round, "Purchase", ussr);
    final PurchaseDelegate purchase = (PurchaseDelegate) data.getDelegate("purchase");
    purchase.setDelegateBridgeAndPlayer(bridge(data, ussr, 0));
    purchase.start();
    assertThat(ProLendLease.declare(purchase, data, ussr)).isTrue();
    assertThat(LendLease.pending(data, ussr))
        .anyMatch(o -> o.recipient().equals(ccp) && o.unit().getType().equals(upgrade));
    data.getSequence().setRoundAndStep(round, "Non Combat Move", ussr);
    moves.setDelegateBridgeAndPlayer(bridge(data, ussr, 0));
    moves.start();
    final Set<Unit> staying = ProRedAid.station(data, ussr, moves);
    assertThat(staying).singleElement().matches(u -> u.getAlreadyMoved().signum() == 0);
    moves.end();
    assertThat(LendLease.airDelivery(data, ussr, ccp, upgrade)).isPresent();
    data.getSequence().setRoundAndStep(round, "Place Units", ussr);
    LendLease.deliver(bridge(data, ussr, 0), ussr);
    assertThat(ccp.getUnitCollection().getUnitCount(upgrade)).isEqualTo(1);

    // CCP's AI places it, through a remote as in a game: one militia becomes infantry
    final Territory shensi = territory(data, "Shensi");
    final UnitType infantry = data.getUnitTypeList().getUnitTypeOrThrow("infantry");
    final long before =
        shensi.getUnits().stream().filter(u -> u.getType().equals(infantry)).count();
    data.getSequence().setRoundAndStep(round, "Place Units", ccp);
    final PlaceDelegate place = (PlaceDelegate) data.getDelegate("place");
    place.setDelegateBridgeAndPlayer(bridge(data, ccp, 11));
    place.start();
    ProLendLease.place(remoteOnly(place), data, ccp);
    assertThat(ccp.getUnitCollection().getUnitCount(upgrade)).isZero();
    assertThat(shensi.getUnits().stream().filter(u -> u.getType().equals(infantry)).count())
        .isEqualTo(before + 1);
  }

  /** {@code delegate} as an AI in a game sees it: only methods with a RemoteActionCode work. */
  private static IAbstractPlaceDelegate remoteOnly(final IAbstractPlaceDelegate delegate) {
    return (IAbstractPlaceDelegate)
        java.lang.reflect.Proxy.newProxyInstance(
            IAbstractPlaceDelegate.class.getClassLoader(),
            new Class<?>[] {IAbstractPlaceDelegate.class},
            (proxy, method, args) -> {
              assertThat(method.getAnnotation(RemoteActionCode.class))
                  .as("%s can be called remotely", method)
                  .isNotNull();
              return method.invoke(delegate, args);
            });
  }

  /**
   * The end of the Chinese civil war (the user's readings): an unevolved faction with no units
   * ceases to exist, its land zones passing to the other. Rule 14.3.1: an evolved CCP makes no
   * influence rolls.
   */
  @Test
  void chineseCivilWarEnds() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Evolution.inUse(data), "the full map only");
    final GamePlayer ccp = data.getPlayerList().getPlayerId("CCP");
    final GamePlayer kmt = player(ccp, "KMT");
    final Territory shensi = territory(data, "Shensi");
    Eliminations.ceaseWithoutUnits(bridge(data, ccp, 0));
    assertThat(shensi.getOwner()).as("CCP still has units").isEqualTo(ccp);
    for (final Territory t : data.getMap().getTerritories()) {
      final List<Unit> mine =
          t.getMatches(Matches.unitIsOwnedBy(ccp).and(Matches.unitIsNotInfrastructure()));
      if (!mine.isEmpty()) {
        data.performChange(ChangeFactory.removeUnits(t, mine));
      }
    }
    // an evolved CCP stays, as a Major Power
    final PlayerAttachment pa = PlayerAttachment.get(ccp);
    data.performChange(ChangeFactory.attachmentPropertyChange(pa, true, "majorPower"));
    Eliminations.ceaseWithoutUnits(bridge(data, ccp, 0));
    assertThat(shensi.getOwner()).isEqualTo(ccp);
    data.getSequence().setRoundAndStep(1, "Place Units", ccp);
    Influence.atStepStart(bridge(data, ccp, 0));
    assertThat(Influence.options(data, ccp)).as("rule 14.3.1").isEmpty();
    data.performChange(ChangeFactory.attachmentPropertyChange(pa, false, "majorPower"));
    Eliminations.ceaseWithoutUnits(bridge(data, ccp, 0));
    assertThat(shensi.getOwner()).isEqualTo(kmt);
    assertThat(pa.isEliminated()).isTrue();
    assertThat(Eliminations.hasBeenEliminated(data, ccp)).isTrue();
  }

  /**
   * Rule 15.6 International Red Aid: a Soviet air transport that has not moved flies a Militia
   * upgrade to CCP, over warlords' land zones, and lands in a Soviet land zone; Lend-lease to the
   * Spanish Republicans goes through the Turkish Straits while Turkey is a neutral.
   */
  @Test
  void internationalRedAid() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(LendLease.inUse(data), "the full map only");
    final GamePlayer ussr = data.getPlayerList().getPlayerId("USSR");
    final GamePlayer ccp = player(ussr, "CCP");
    final Territory kazakhstan = territory(data, "Eastern Kazakhstan");
    final UnitType upgrade = data.getUnitTypeList().getUnitTypeOrThrow("upgrade_militia");
    final Unit transport = create(data, kazakhstan, ussr, "air_transport", 1).get(0);
    data.getSequence().setRoundAndStep(1, "Purchase", ussr);
    assertThat(LendLease.couldDeliverByAir(data, ussr, ccp, upgrade)).isTrue();
    assertThat(LendLease.airDelivery(data, ussr, ccp, upgrade)).as("not yet recorded").isEmpty();
    assertThat(
            LendLease.declare(
                bridge(data, ussr, 0), ussr, List.of(LendLease.Order.buy(ccp, upgrade))))
        .isEmpty();
    data.getSequence().setRoundAndStep(1, "Non Combat Move", ussr);
    LendLease.recordAirDelivery(bridge(data, ussr, 0), ussr);
    assertThat(PlayerAttachment.get(ussr).getAirDeliveryReady())
        .contains(transport.getId().toString());
    final LendLease.AirDelivery flight =
        LendLease.airDelivery(data, ussr, ccp, upgrade).orElseThrow();
    assertThat(flight.to()).isEqualTo(territory(data, "Shensi"));
    assertThat(flight.transport()).as("the nearest").isEqualTo(transport);
    data.getSequence().setRoundAndStep(1, "Place Units", ussr);
    LendLease.deliver(bridge(data, ussr, 0), ussr);
    assertThat(LendLease.pending(data, ussr)).isEmpty();
    assertThat(ccp.getUnitCollection().getUnitCount(upgrade)).isEqualTo(1);
    assertThat(flight.landing().getOwner()).isEqualTo(ussr);
    assertThat(flight.landing().getUnits()).contains(transport);
    assertThat(flight.landing()).isEqualTo(kazakhstan);
    assertThat(PlayerAttachment.get(ussr).getAirDeliveryReady())
        .as("the USSR's other air transport may still fly one")
        .doesNotContain(flight.transport().getId().toString());
    // a transport that moved this turn does not fly it
    data.getSequence().setRoundAndStep(2, "Non Combat Move", ussr);
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getMatches(Matches.unitIsOwnedBy(ussr))) {
        if (isType(u, "air_transport")) {
          data.performChange(
              ChangeFactory.unitPropertyChange(
                  u, java.math.BigDecimal.ONE, Unit.PropertyName.ALREADY_MOVED));
        }
      }
    }
    LendLease.recordAirDelivery(bridge(data, ussr, 0), ussr);
    assertThat(LendLease.airDelivery(data, ussr, ccp, upgrade)).isEmpty();

    // the Turkish Straits, while Turkey is a Non-controlled neutral
    final GamePlayer republicans = player(ussr, "Spanish_Republicans");
    final GamePlayer turkey = player(ussr, "Turkey");
    final Set<Territory> straits = new HashSet<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (CanalAttachment.get(t).stream()
          .anyMatch(ca -> ca.getCanalName().equals("Turkish Straits"))) {
        straits.add(t);
      }
    }
    assertThat(straits).hasSize(2);
    final Function<GameData, Optional<SupplyPaths.Delivery>> route =
        d ->
            SupplyPaths.lendLeaseRoute(
                d,
                ussr,
                republicans,
                false,
                0,
                Interdiction.seaCost(d, ussr, republicans),
                Interdiction.stepCost(d, ussr));
    assertThat(route.apply(data))
        .hasValueSatisfying(r -> assertThat(r.seas()).containsAll(straits));
    declareWar(data, ussr, turkey);
    assertThat(route.apply(data).map(r -> r.seas().containsAll(straits)).orElse(false))
        .as("closed at war")
        .isFalse();
  }

  private static GameData treatyData() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Treaties.inUse(data), "treaties only");
    return data;
  }

  private static PoliticalActionAttachment treaty(final GamePlayer player, final String what) {
    return (PoliticalActionAttachment)
        player.getAttachments().get("politicalActionAttachment_" + player.getName() + "_" + what);
  }

  /** {@code a} and {@code b} have signed {@code treaty}. */
  private static void sign(
      final GameData data, final GamePlayer a, final GamePlayer b, final String treaty) {
    relate(data, a, b, treaty);
    for (final GamePlayer p : List.of(a, b)) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      final List<String> signed = new ArrayList<>(pa.getTreaties());
      signed.add(treaty);
      data.performChange(ChangeFactory.attachmentPropertyChange(pa, signed, "treaties"));
    }
  }

  private static GameData alignData() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(MinorAlignments.inUse(data), "Alignment of Minor Powers only");
    return data;
  }

  private static Player human(final GamePlayer player) {
    final Player human = mock(Player.class);
    when(human.getGamePlayer()).thenReturn(player);
    when(human.isAi()).thenReturn(false);
    return human;
  }

  private static GameStep step(final GameData data, final String name) {
    for (final GameStep s : data.getSequence()) {
      if (s.getName().equals(name)) {
        return s;
      }
    }
    throw new IllegalArgumentException(name);
  }

  private static void relate(
      final GameData data, final GamePlayer a, final GamePlayer b, final String type) {
    data.performChange(
        ChangeFactory.relationshipChange(
            a,
            b,
            data.getRelationshipTracker().getRelationshipType(a, b),
            data.getRelationshipTypeList().getRelationshipType(type)));
  }

  private static GameData controlData() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Control.inUse(data), "Control of Minor Powers only");
    return data;
  }

  private static GameData declarationsData() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Declarations.inUse(data), "declarations at any time only");
    return data;
  }

  /** Takes the AI's war plans away (milestone 8 step 2), for tests of the AI without them. */
  private static void withoutWarPlans(final GameData data) {
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      for (final PoliticalActionAttachment a :
          PoliticalActionAttachment.getPoliticalActionAttachments(p)) {
        if (a.getAiWarPlan() != null) {
          data.performChange(ChangeFactory.attachmentPropertyReset(a, "aiWarPlan"));
        }
      }
    }
  }

  private static void removeUnitsOf(final GameData data, final GamePlayer owner) {
    for (final Territory t : data.getMap().getTerritories()) {
      data.performChange(ChangeFactory.removeUnits(t, t.getMatches(Matches.unitIsOwnedBy(owner))));
    }
  }

  private static GameData warByMoveData() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    final PoliticalActionAttachment action = declaration(data, "Germany", "Poland");
    Assumptions.assumeTrue(action != null && action.isByCombatMove(), "war by combat move only");
    return data;
  }

  private static Territory germanNeighbor(final GameData data, final Territory t) {
    return data.getMap().getNeighbors(t, Matches.territoryIsLand()).stream()
        .filter(n -> n.getOwner().getName().equals("Germany"))
        .min(Comparator.comparing(Territory::getName))
        .orElseThrow();
  }

  private static void setPus(final GameData data, final GamePlayer player, final int pus) {
    data.performChange(
        ChangeFactory.changeResourcesChange(
            player,
            data.getResourceList().getResourceOrThrow("PUs"),
            pus - player.getResources().getQuantity("PUs")));
  }

  private static GameData alignmentData() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeTrue(Alignment.inUse(data), "the Alignment rules only");
    return data;
  }

  private static GamePlayer player(final GamePlayer any, final String name) {
    return any.getData().getPlayerList().getPlayerId(name);
  }

  private static void setShortfall(final GameData data, final String name, final int shortfall) {
    data.performChange(
        ChangeFactory.attachmentPropertyChange(
            PlayerAttachment.get(data.getPlayerList().getPlayerId(name)),
            shortfall,
            "incomeShortfall"));
  }

  private static PoliticalActionAttachment declaration(
      final GameData data, final String by, final String on) {
    final String name = "politicalActionAttachment_" + by + "_DeclareWar_" + on;
    return (PoliticalActionAttachment)
        data.getPlayerList().getPlayerId(by).getAttachments().get(name);
  }

  private static PoliticsDelegate politics(final GameData data, final String by) {
    final PoliticsDelegate politics = data.getPoliticsDelegate();
    politics.setDelegateBridgeAndPlayer(bridge(data, data.getPlayerList().getPlayerId(by), 0));
    return politics;
  }

  private static boolean mayDeclareWar(final GameData data, final String by, final String on) {
    final PoliticalActionAttachment action = declaration(data, by, on);
    return action != null && action.canPerform(politics(data, by).getTestedConditions());
  }

  private static void declare(final GameData data, final String by, final String on) {
    politics(data, by).attemptAction(declaration(data, by, on));
  }

  private static int income(final GameData data, final String player) {
    return AbstractEndTurnDelegate.findEstimatedIncome(
            data.getPlayerList().getPlayerId(player), data)
        .getInt(data.getResourceList().getResourceOrThrow("PUs"));
  }

  /**
   * Fires the triggers of the beginning of the player's turn: before its politics step (calendar
   * income increases), then before its purchase step (units becoming available).
   */
  private static void fireBeforePurchase(
      final GameData data, final IDelegateBridge bridge, final GamePlayer player) {
    final String prefix =
        Character.toLowerCase(player.getName().charAt(0))
            + player.getName().substring(1).replace("_", "");
    for (final String step : List.of(prefix + "Politics", prefix + "Purchase")) {
      TriggerAttachment.collectAndFireTriggers(
          new HashSet<>(data.getPlayerList().getPlayers()),
          TriggerAttachment.availableUses.and(TriggerAttachment.whenOrDefaultMatch("before", step)),
          bridge,
          "before",
          step);
    }
  }

  /** A delegate bridge on {@code data} whose dice all roll {@code die} (0-based). */
  private static IDelegateBridge bridge(
      final GameData data, final GamePlayer player, final int die) {
    final IDelegateBridge bridge = mock(IDelegateBridge.class, Mockito.RETURNS_DEEP_STUBS);
    when(bridge.getData()).thenReturn(data);
    when(bridge.getGamePlayer()).thenReturn(player);
    when(bridge.getHistoryWriter()).thenReturn(mock(IDelegateHistoryWriter.class));
    doAnswer(
            invocation -> {
              data.performChange(invocation.getArgument(0, Change.class));
              return null;
            })
        .when(bridge)
        .addChange(any());
    when(bridge.getRandom(anyInt(), anyInt(), any(), any(), anyString()))
        .thenAnswer(
            invocation -> {
              final int[] dice = new int[invocation.getArgument(1, Integer.class)];
              java.util.Arrays.fill(dice, die);
              return dice;
            });
    return bridge;
  }

  private static void declareWar(final GameData data, final GamePlayer a, final GamePlayer b) {
    data.performChange(
        ChangeFactory.relationshipChange(
            a,
            b,
            data.getRelationshipTracker().getRelationshipType(a, b),
            data.getRelationshipTypeList().getRelationshipType("War")));
  }

  private static MustFightBattle headlessBattle(
      final GameData data,
      final Territory site,
      final GamePlayer attacker,
      final List<Unit> attackers,
      final List<Unit> bombarding) {
    final MustFightBattle battle = new MustFightBattle(site, attacker, data, new BattleTracker());
    battle.setHeadless(true);
    battle.setUnits(
        site.getUnits(),
        attackers,
        bombarding,
        site.getOwner(),
        TerritoryEffectHelper.getEffects(site));
    return battle;
  }

  private static boolean isType(final Unit unit, final String type) {
    return unit.getType().getName().equals(type);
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
        units, combatValue(data, units, site, attacking, borderEffects));
  }

  private static GameData fallData() {
    final GameData data = GameParser.parse(xml, false).orElseThrow();
    Assumptions.assumeFalse(
        PlayerAttachment.get(data.getPlayerList().getPlayerId("France")).getFall().isEmpty(),
        "France's surrender only");
    return data;
  }

  /** {@code owner} has {@code zones}, with none of the former possessor's combat units there. */
  private static void seize(final GameData data, final GamePlayer owner, final String... zones) {
    for (final String name : zones) {
      final Territory t = territory(data, name);
      final List<Unit> units =
          t.getMatches(
              Matches.unitIsOwnedBy(t.getOwner())
                  .and(Matches.unitIsInfrastructureAndNotInPort().negate()));
      if (!units.isEmpty()) {
        data.performChange(ChangeFactory.removeUnits(t, units));
      }
      data.performChange(ChangeFactory.changeOwner(t, owner));
    }
  }

  private static List<String> typesOf(
      final Territory t, final GamePlayer owner, final Predicate<Unit> match) {
    return t.getMatches(Matches.unitIsOwnedBy(owner).and(match)).stream()
        .map(u -> u.getType().getName())
        .sorted()
        .toList();
  }

  private static long unitsOf(final GameData data, final GamePlayer owner) {
    return data.getMap().getTerritories().stream()
        .mapToLong(t -> t.getMatches(Matches.unitIsOwnedBy(owner)).size())
        .sum();
  }

  /**
   * Rule 4.11: Paris falls in Germany's Player Turn. Vichy and Free France are created; with 12s
   * every ship in port at home or elsewhere joins the Axis (Japan in the Pacific), the build queue
   * is Germany's and the offshore land zones are Vichy's, or Japan's in the Pacific.
   */
  @Test
  void franceSurrendersInTheGermanPlayerTurn() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final GamePlayer vichy = player(germany, "Vichy");
    final GamePlayer freeFrance = player(germany, "Free_France");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer japan = player(germany, "Japan");
    final IDelegateBridge bridge = bridge(data, germany, 11);
    when(remote(bridge)
            .chooseCivilWarZone(any(), eq(CivilWarChoice.EVACUATION), anyString(), any()))
        .thenReturn(territory(data, "A22"));
    data.getSequence().setRoundAndStep(4, "Combat", germany);
    NationFall.afterCombat(bridge);
    assertThat(NationFall.hasFallen(france)).as("at peace, with Paris").isFalse();
    relate(data, germany, france, "War");
    relate(data, germany, britain, "War");
    relate(data, france, britain, "Aligned");
    seize(data, germany, "Picardy", "Alsace-Lorraine");
    NationFall.afterCombat(bridge);
    assertThat(NationFall.hasFallen(france)).as("Paris is French").isFalse();

    // Allies' units in Normandy leave on a transport; those in Aquitaine cannot
    final Territory normandy = territory(data, "Normandy");
    final Territory channel = territory(data, "A22");
    final Unit british = create(data, normandy, britain, "infantry", 1).get(0);
    final Unit transport = create(data, channel, britain, "naval_transport", 1).get(0);
    final Unit stranded = create(data, territory(data, "Aquitaine"), britain, "infantry", 1).get(0);
    final int germanPus = germany.getResources().getQuantity("PUs");
    final int frenchPus = france.getResources().getQuantity("PUs");
    assertThat(frenchPus).isPositive();
    seize(data, germany, "Paris");
    NationFall.afterCombat(bridge);

    assertThat(NationFall.hasFallen(france)).isTrue();
    assertThat(Surrender.hasSurrendered(france)).isTrue();
    assertThat(france.getResources().getQuantity("PUs")).isZero();
    assertThat(germany.getResources().getQuantity("PUs")).isEqualTo(germanPus + frenchPus);
    assertThat(unitsOf(data, france)).isZero();
    assertThat(france.getUnits()).isEmpty();
    assertThat(data.getMap().getTerritoriesOwnedBy(france)).isEmpty();
    for (final String zone :
        List.of("Paris", "Picardy", "Alsace-Lorraine", "Normandy", "Aquitaine")) {
      assertThat(territory(data, zone).getOwner()).as(zone).isEqualTo(germany);
    }
    final Territory south = territory(data, "Southern France");
    assertThat(south.getOwner()).isEqualTo(vichy);
    assertThat(territory(data, "Corsica").getOwner()).isEqualTo(vichy);
    assertThat(typesOf(south, vichy, Matches.unitIsInfrastructureAndNotInPort().negate()))
        .containsExactly("artillery", "fighter", "infantry", "infantry", "infantry");
    assertThat(typesOf(south, vichy, Matches.unitIsInfrastructureAndNotInPort()))
        .contains("shipyard_major");
    // the ships: Germany's, but for the transport in P50
    final Territory m1 = territory(data, "M1");
    assertThat(typesOf(m1, germany, Matches.unitIsSea()))
        .contains("destroyer", "light_cruiser", "submarine", "torpedo_boat");
    assertThat(typesOf(territory(data, "A29"), germany, Matches.unitIsSea()))
        .contains("battleship", "destroyer");
    assertThat(typesOf(territory(data, "P50"), japan, Matches.unitIsSea()))
        .contains("naval_transport");
    assertThat(germany.getUnits()).extracting(u -> u.getType().getName()).contains("submarine");
    // the offshore land zones
    assertThat(territory(data, "French Guiana").getOwner()).isEqualTo(freeFrance);
    assertThat(territory(data, "St. Pierre Island").getOwner()).isEqualTo(freeFrance);
    for (final String zone : List.of("Syria", "Chad", "Madagascar", "Northern Algeria")) {
      assertThat(territory(data, zone).getOwner()).as(zone).isEqualTo(vichy);
    }
    assertThat(typesOf(territory(data, "Northern Algeria"), vichy, Matches.unitIsLand()))
        .contains("foreign_legion");
    for (final String zone : List.of("Annam Tonkin", "Cochinchina", "New Caledonia")) {
      assertThat(territory(data, zone).getOwner()).as(zone).isEqualTo(japan);
    }
    assertThat(typesOf(territory(data, "Cochinchina"), japan, Matches.unitIsLand()))
        .contains("infantry");
    // relationships
    assertThat(freeFrance.isAtWar(germany)).isTrue();
    assertThat(freeFrance.isAtWar(vichy)).isTrue();
    assertThat(freeFrance.isAllied(britain)).isTrue();
    assertThat(vichy.isAtWar(britain)).isFalse();
    assertThat(Control.controls(data, germany, vichy)).isTrue();
    // the British
    assertThat(channel.getUnits()).contains(british);
    assertThat(british.getTransportedBy()).isEqualTo(transport);
    assertThat(territory(data, "Aquitaine").getUnits()).as("no way out").doesNotContain(stranded);
    // Free France's Capital
    assertThat(
            data.getMap().getTerritories().stream()
                .filter(
                    t ->
                        TerritoryAttachment.get(t)
                            .flatMap(TerritoryAttachment::getCapital)
                            .filter("Free_France"::equals)
                            .isPresent())
                .map(Territory::getOwner))
        .containsExactly(freeFrance);
    // Vichy only makes non-combat moves this turn
    assertThat(NationFall.createdNow(data, vichy)).isTrue();
    data.getSequence().setRoundAndStep(5, "Combat Move", vichy);
    assertThat(NationFall.createdNow(data, vichy)).isFalse();
    // "Note that France only surrenders once per game"
    assertThat(NationFall.reason(data, france)).isEmpty();
  }

  /**
   * Rule 4.11.2: the die rolls: 1 scuttles the ships in port at home and makes the others Free
   * French, with the offshore land zones; 4 scuttles those too; with 8 all are Vichy's, the ships
   * in M1 or in port, with their damage and without movement.
   */
  @Test
  void theFrenchNavyIsRolledFor() {
    for (final int roll : List.of(1, 4, 8)) {
      final GameData data = fallData();
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer france = player(germany, "France");
      final GamePlayer vichy = player(germany, "Vichy");
      final GamePlayer freeFrance = player(germany, "Free_France");
      final Territory south = territory(data, "Southern France");
      final Territory m1 = territory(data, "M1");
      final Territory a29 = territory(data, "A29");
      relate(data, germany, france, "War");
      final Unit inPort = inPort(data, south, m1, france, "destroyer", 1).get(0);
      final Unit atSea =
          a29.getMatches(Matches.unitIsOwnedBy(france).and(u -> isType(u, "battleship"))).get(0);
      final Unit transport = create(data, a29, france, "naval_transport", 1).get(0);
      final Unit cargo = create(data, a29, france, "infantry", 1).get(0);
      data.performChange(
          ChangeFactory.unitPropertyChange(cargo, transport, Unit.PropertyName.TRANSPORTED_BY));
      final int queued = france.getUnits().size();
      assertThat(queued).isPositive();
      seize(data, germany, "Paris");
      data.getSequence().setRoundAndStep(4, "Combat", germany);
      NationFall.afterCombat(bridge(data, germany, roll - 1));
      assertThat(unitsOf(data, france)).isZero();
      final boolean scuttled =
          !m1.getUnits().contains(inPort) && !south.getUnits().contains(inPort);
      assertThat(scuttled).as("in port, " + roll).isEqualTo(roll < 8);
      if (roll == 1) {
        assertThat(atSea.getOwner()).isEqualTo(freeFrance);
        assertThat(a29.getUnits()).contains(atSea, transport, cargo);
        assertThat(cargo.getOwner()).isEqualTo(freeFrance);
      } else if (roll == 4) {
        assertThat(a29.getUnits()).doesNotContain(atSea, transport, cargo);
      } else {
        assertThat(atSea.getOwner()).isEqualTo(vichy);
        assertThat(InPort.isInPort(atSea)).as("eligible: in port").isTrue();
        assertThat(south.getUnits()).contains(atSea, transport, cargo);
        assertThat(cargo.getTransportedBy()).isEqualTo(transport);
        assertThat(atSea.hasMovementLeft()).isFalse();
        assertThat(typesOf(m1, vichy, Matches.unitIsSea()))
            .as("no Submarine Base")
            .containsExactly("submarine", "submarine", "submarine");
      }
      assertThat(vichy.getUnits().isEmpty()).as("the queue, " + roll).isEqualTo(roll < 8);
      assertThat(territory(data, "Syria").getOwner()).isEqualTo(roll < 7 ? freeFrance : vichy);
    }
  }

  /**
   * Rule 4.11.1: Paris surrounded: the Allies' units in it surrender with it, and Germany's land
   * units beside it may move in, and only there, in non-combat movement without movement left.
   */
  @Test
  void franceSurrendersWithParisSurrounded() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final GamePlayer britain = player(germany, "Great_Britain");
    final Territory paris = territory(data, "Paris");
    final Territory picardy = territory(data, "Picardy");
    relate(data, germany, france, "War");
    relate(data, germany, britain, "War");
    final String[] around =
        data.getMap().getNeighbors(paris, Matches.territoryIsLand()).stream()
            .map(Territory::getName)
            .toArray(String[]::new);
    seize(data, germany, around);
    final Unit british = create(data, paris, britain, "infantry", 1).get(0);
    final List<Unit> tired = create(data, picardy, germany, "infantry", 3);
    data.performChange(ChangeFactory.markNoMovementChange(tired));
    final IDelegateBridge bridge = bridge(data, germany, 5);
    remote(bridge);
    data.getSequence().setRoundAndStep(4, "Combat", germany);
    NationFall.afterCombat(bridge);
    assertThat(NationFall.hasFallen(france)).isTrue();
    assertThat(paris.getOwner()).isEqualTo(germany);
    assertThat(paris.getUnits()).doesNotContain(british);
    assertThat(paris.getUnits())
        .as("the Major Factory is downgraded")
        .noneMatch(u -> isType(u, "factory_major"));

    data.getSequence().setRoundAndStep(4, "Non Combat Move", germany);
    final MoveDelegate moves = (MoveDelegate) data.getMoveDelegate();
    moves.setDelegateBridgeAndPlayer(bridge);
    moves.start();
    final Territory elsewhere =
        data.getMap().getNeighbors(picardy, Matches.territoryIsLand()).stream()
            .filter(t -> t.isOwnedBy(germany) && !t.equals(paris))
            .findFirst()
            .orElseThrow();
    assertThat(
            moves.performMove(
                new MoveDescription(tired.subList(0, 1), new Route(picardy, elsewhere))))
        .isPresent();
    final Set<Unit> handled = ProFall.enter(data, germany, moves);
    assertThat(handled).containsAll(tired);
    assertThat(paris.getUnits().stream().filter(tired::contains)).hasSize(2);
  }

  /**
   * Rule 4.11 with the AIs: Germany's Combat Phase ends with Paris surrounded. France surrenders,
   * German land units go into Paris, Vichy has its first steps and Free France its first turn.
   */
  @Test
  void theAisPlayOnWhenFranceSurrenders() {
    final ServerGame game = GameTestUtils.setUpGameWithAis(xml, PlayerTypes.PRO_AI);
    game.setStopGameOnDelegateExecutionStop(true);
    try {
      final GameData data = game.getData();
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer france = player(germany, "France");
      final GamePlayer britain = player(germany, "Great_Britain");
      Assumptions.assumeFalse(
          PlayerAttachment.get(france).getFall().isEmpty(), "France's surrender only");
      declareWar(data, germany, france);
      declareWar(data, germany, britain);
      final Territory paris = territory(data, "Paris");
      for (final Territory t : data.getMap().getNeighbors(paris, Matches.territoryIsLand())) {
        seize(data, germany, t.getName());
        create(data, t, germany, "infantry", 6);
      }
      create(data, paris, france, "infantry", 40);
      create(data, paris, britain, "infantry", 5);
      create(data, territory(data, "Southern France"), britain, "infantry", 2);
      boolean played = false;
      while (!game.isGameOver() && !played) {
        final GameStep step = data.getSequence().getStep();
        game.runNextStep();
        if (step.getName().equals("germanyBattle")) {
          assertThat(NationFall.hasFallen(france)).isTrue();
          assertThat(paris.getOwner()).isEqualTo(germany);
        } else if (step.getName().equals("germanyNonCombatMove")) {
          assertThat(paris.getMatches(Matches.unitIsOwnedBy(germany).and(Matches.unitIsLand())))
              .as("the AI goes into Paris")
              .isNotEmpty();
        }
        played = step.getName().equals("freeFranceEndTurn");
      }
      for (final String name : List.of("Vichy", "Free_France", "Germany")) {
        final GamePlayer p = player(germany, name);
        log.info(
            "GW1936 fall: {} has {} land zones, {} units, {} PUs",
            name,
            data.getMap().getTerritoriesOwnedBy(p).size(),
            unitsOf(data, p),
            p.getResources().getQuantity("PUs"));
      }
      Collections.list(
              ((DefaultMutableTreeNode) data.getHistory().getRoot()).depthFirstEnumeration())
          .stream()
          .filter(n -> n.toString().startsWith("France surrenders"))
          .flatMap(n -> Collections.list(((DefaultMutableTreeNode) n).children()).stream())
          .forEach(n -> log.info("GW1936 fall: {}", n));
      assertThat(unitsOf(data, france)).isZero();
      assertThat(unitsOf(data, player(germany, "Vichy"))).isPositive();
      assertThat(data.getMap().getTerritoriesOwnedBy(player(germany, "Free_France"))).isNotEmpty();
    } finally {
      game.stopGame();
    }
  }

  /**
   * Rule 10.10.2: "If a nation loses its Capital, the conquered player loses all possessed IPPs to
   * the bank. The first time in the game France surrenders to an Axis Power, the conquering player
   * gets to keep all French-possessed IPPs as spoils of war."
   */
  @Test
  void capturedCapitalsLoseTheirIpp() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer france = player(germany, "France");
    final GamePlayer italy = player(germany, "Italy");
    declareWar(data, germany, britain);
    declareWar(data, germany, france);
    declareWar(data, britain, italy);
    setPus(data, germany, 10);
    setPus(data, britain, 30);
    setPus(data, france, 20);
    setPus(data, italy, 15);
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    final IDelegateBridge bridge = bridge(data, germany, 7);
    remote(bridge);
    tracker.takeOver(territory(data, "London"), germany, bridge, null, List.of());
    assertThat(britain.getResources().getQuantity("PUs")).isZero();
    assertThat(germany.getResources().getQuantity("PUs")).isEqualTo(10);
    tracker.takeOver(territory(data, "Paris"), germany, bridge, null, List.of());
    assertThat(france.getResources().getQuantity("PUs")).as("until it surrenders").isEqualTo(20);
    data.getSequence().setRoundAndStep(4, "Combat", germany);
    NationFall.afterCombat(bridge);
    assertThat(NationFall.hasFallen(france)).isTrue();
    assertThat(germany.getResources().getQuantity("PUs")).isEqualTo(30);
    final IDelegateBridge british = bridge(data, britain, 0);
    remote(british);
    tracker.takeOver(territory(data, "Rome"), britain, british, null, List.of());
    assertThat(italy.getResources().getQuantity("PUs")).isZero();
    assertThat(britain.getResources().getQuantity("PUs")).isZero();
  }

  /**
   * Rule 10.10.3: Great Britain moves its Capital when London is captured, here to ANZAC's Sydney
   * beside ANZAC's (the user's reading), which is then Home Country; on to Cape Town when Sydney is
   * captured, with both nations' IPP lost; back to London once it is liberated.
   */
  @Test
  void capitalsMove() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer japan = player(germany, "Japan");
    final GamePlayer usa = player(germany, "USA");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer anzac = player(germany, "ANZAC");
    final Territory london = territory(data, "London");
    final Territory sydney = territory(data, "Sydney");
    final Territory capeTown = territory(data, "Cape Town");
    final boolean capeTownHome = PlayerAttachment.isHomeCountry(britain, capeTown);
    assertThat(PlayerAttachment.isHomeCountry(britain, sydney)).isFalse();
    for (final GamePlayer p : List.of(britain, anzac, usa)) {
      declareWar(data, germany, p);
      declareWar(data, japan, p);
    }
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    final IDelegateBridge bridge = bridge(data, germany, 0);
    when(remote(bridge)
            .chooseCivilWarZone(eq(britain), eq(CivilWarChoice.CAPITAL), anyString(), any()))
        .thenReturn(sydney);
    tracker.takeOver(london, germany, bridge, null, List.of());
    assertThat(TerritoryAttachment.doWeHaveEnoughCapitalsToProduce(britain, data.getMap()))
        .isFalse();
    assertThat(Capitals.options(data, britain))
        .contains(sydney, capeTown, territory(data, "Ottawa"), territory(data, "Calcutta"))
        .doesNotContain(london);
    Capitals.afterCombat(bridge);
    assertThat(TerritoryAttachment.getAllCapitals(britain, data.getMap())).containsExactly(sydney);
    assertThat(TerritoryAttachment.getAllCapitals(anzac, data.getMap())).containsExactly(sydney);
    assertThat(TerritoryAttachment.get(london).orElseThrow().isCapital()).isFalse();
    assertThat(TerritoryAttachment.doWeHaveEnoughCapitalsToProduce(britain, data.getMap()))
        .isTrue();
    assertThat(PlayerAttachment.isHomeCountry(britain, sydney)).isTrue();
    assertThat(PlayerAttachment.get(britain).getCapitalOriginally()).isEqualTo("London");

    // Japan takes Sydney: both lose their IPP, and Great Britain moves on
    setPus(data, britain, 30);
    setPus(data, anzac, 8);
    setPus(data, japan, 5);
    final IDelegateBridge japanese = bridge(data, japan, 0);
    when(remote(japanese)
            .chooseCivilWarZone(eq(britain), eq(CivilWarChoice.CAPITAL), anyString(), any()))
        .thenReturn(capeTown);
    tracker.takeOver(sydney, japan, japanese, null, List.of());
    assertThat(britain.getResources().getQuantity("PUs")).isZero();
    assertThat(anzac.getResources().getQuantity("PUs")).isZero();
    assertThat(japan.getResources().getQuantity("PUs")).isEqualTo(5);
    Capitals.afterCombat(japanese);
    assertThat(TerritoryAttachment.getAllCapitals(britain, data.getMap()))
        .containsExactly(capeTown);
    assertThat(TerritoryAttachment.getAllCapitals(anzac, data.getMap())).containsExactly(sydney);
    assertThat(PlayerAttachment.isHomeCountry(britain, sydney)).isFalse();
    assertThat(PlayerAttachment.isHomeCountry(britain, capeTown)).isTrue();

    // the USA liberates London, which is returned to Great Britain; it moves its Capital back
    tracker.takeOver(london, usa, bridge(data, usa, 0), null, List.of());
    assertThat(london.getOwner()).isEqualTo(britain);
    final IDelegateBridge british = bridge(data, britain, 0);
    when(remote(british)
            .chooseCivilWarZone(eq(britain), eq(CivilWarChoice.CAPITAL_BACK), anyString(), any()))
        .thenReturn(london);
    Capitals.moveBack(british, britain);
    assertThat(TerritoryAttachment.getAllCapitals(britain, data.getMap())).containsExactly(london);
    assertThat(TerritoryAttachment.get(capeTown).orElseThrow().isCapital()).isFalse();
    assertThat(PlayerAttachment.isHomeCountry(britain, capeTown)).isEqualTo(capeTownHome);
    assertThat(PlayerAttachment.get(britain).getCapitalOriginally()).isNull();
    assertThat(PlayerAttachment.get(britain).getCapitalHomeAdded()).isNull();
  }

  /** The AI moves its Capital back unless the original location is more threatened. */
  @Test
  void theAiMovesItsCapitalBack() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final Territory london = territory(data, "London");
    final Territory capeTown = territory(data, "Cape Town");
    declareWar(data, germany, britain);
    assertThat(
            ProCivilWar.choose(
                data, britain, CivilWarChoice.CAPITAL_BACK, List.of(london, capeTown)))
        .isEqualTo(london);
    final Territory beside =
        data.getMap().getNeighbors(london, Matches.territoryIsLand()).iterator().next();
    seize(data, germany, beside.getName());
    create(data, beside, germany, "infantry", 5);
    assertThat(
            ProCivilWar.choose(
                data, britain, CivilWarChoice.CAPITAL_BACK, List.of(london, capeTown)))
        .isEqualTo(capeTown);
  }

  /**
   * Rule 4.11: with Paris liberated France is resurrected at the end of the Combat Phase. Free
   * France and Vichy join it, but Vichy's IPP are lost (the user's reading); its allies return its
   * land zones (rule 10.10.1); units at war with where they are leave. Paris captured again, it
   * loses its IPP (rule 10.10.2) but does not surrender, nor move its Capital (the user's reading).
   */
  @Test
  void franceIsResurrectedWhenParisIsLiberated() {
    final GameData data = vichyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final GamePlayer vichy = player(germany, "Vichy");
    final GamePlayer freeFrance = player(germany, "Free_France");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer usa = player(germany, "USA");
    declareWar(data, germany, britain);
    declareWar(data, germany, usa);
    final Territory paris = territory(data, "Paris");
    final Territory south = territory(data, "Southern France");
    final Territory normandy = territory(data, "Normandy");
    seize(data, usa, "Aquitaine");
    final List<Unit> germans = create(data, south, germany, "infantry", 2);
    final Unit vichyInfantry = create(data, normandy, vichy, "infantry", 1).get(0);
    setPus(data, freeFrance, 6);
    setPus(data, vichy, 4);
    final int queued = vichy.getUnits().size();
    assertThat(TerritoryAttachment.getAllCapitals(freeFrance, data.getMap())).hasSize(1);
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    final IDelegateBridge bridge = bridge(data, britain, 0);
    remote(bridge);
    tracker.takeOver(paris, britain, bridge, null, List.of());
    assertThat(paris.getOwner()).as("France has surrendered").isEqualTo(britain);
    assertThat(territory(data, "Aquitaine").getOwner()).isEqualTo(usa);
    assertThat(NationFall.isLiberated(data, france)).isTrue();

    data.getSequence().setRoundAndStep(5, "Combat", britain);
    NationFall.afterCombat(bridge);
    assertThat(Surrender.hasSurrendered(france)).isFalse();
    assertThat(NationFall.hasFallen(france)).isTrue();
    assertThat(NationFall.isLiberated(data, france)).isFalse();
    for (final String zone :
        List.of("Paris", "Aquitaine", "Southern France", "Corsica", "French Guiana", "Syria")) {
      assertThat(territory(data, zone).getOwner()).as(zone).isEqualTo(france);
    }
    assertThat(normandy.getOwner()).isEqualTo(germany);
    assertThat(data.getMap().getTerritoriesOwnedBy(freeFrance)).isEmpty();
    assertThat(data.getMap().getTerritoriesOwnedBy(vichy)).isEmpty();
    assertThat(unitsOf(data, freeFrance)).isZero();
    assertThat(unitsOf(data, vichy)).isZero();
    assertThat(vichy.getUnits()).isEmpty();
    assertThat(france.getUnits()).hasSizeGreaterThanOrEqualTo(queued);
    assertThat(france.getResources().getQuantity("PUs")).isEqualTo(6);
    assertThat(vichy.getResources().getQuantity("PUs")).isZero();
    assertThat(freeFrance.getResources().getQuantity("PUs")).isZero();
    assertThat(france.isAtWar(germany)).isTrue();
    assertThat(france.isAtWar(britain)).isFalse();
    assertThat(south.getUnits()).doesNotContainAnyElementsOf(germans);
    assertThat(vichyInfantry.getOwner()).isEqualTo(france);
    assertThat(normandy.getUnits()).doesNotContain(vichyInfantry);
    assertThat(TerritoryAttachment.getAllCapitals(freeFrance, data.getMap())).isEmpty();
    assertThat(TerritoryAttachment.doWeHaveEnoughCapitalsToProduce(france, data.getMap())).isTrue();

    // Germany takes Paris again
    setPus(data, france, 9);
    final IDelegateBridge german = bridge(data, germany, 7);
    remote(german);
    tracker.takeOver(paris, germany, german, null, List.of());
    assertThat(france.getResources().getQuantity("PUs")).isZero();
    data.getSequence().setRoundAndStep(6, "Combat", germany);
    NationFall.afterCombat(german);
    Capitals.afterCombat(german);
    assertThat(Surrender.hasSurrendered(france)).isFalse();
    assertThat(TerritoryAttachment.getAllCapitals(france, data.getMap())).containsExactly(paris);
    assertThat(TerritoryAttachment.doWeHaveEnoughCapitalsToProduce(france, data.getMap()))
        .isFalse();
    // liberated again, Paris is France's at once (rule 10.10.1)
    tracker.takeOver(paris, britain, bridge, null, List.of());
    assertThat(paris.getOwner()).isEqualTo(france);
  }

  /**
   * Rule 4.11 with the AIs: France falls in Germany's Combat Phase, Great Britain liberates Paris
   * in its own and France, resurrected, plays its turn.
   */
  @Test
  void theAisPlayOnWhenFranceIsResurrected() {
    final ServerGame game = GameTestUtils.setUpGameWithAis(xml, PlayerTypes.PRO_AI);
    game.setStopGameOnDelegateExecutionStop(true);
    try {
      final GameData data = game.getData();
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer france = player(germany, "France");
      final GamePlayer britain = player(germany, "Great_Britain");
      Assumptions.assumeFalse(
          PlayerAttachment.get(france).getFall().isEmpty(), "France's surrender only");
      declareWar(data, germany, france);
      declareWar(data, germany, britain);
      final Territory paris = territory(data, "Paris");
      seize(data, germany, "Paris");
      create(data, paris, germany, "infantry", 4);
      boolean liberated = false;
      boolean played = false;
      while (!game.isGameOver() && !played) {
        final GameStep step = data.getSequence().getStep();
        if (step.getName().equals("greatBritainBattle") && !liberated) {
          assertThat(NationFall.hasFallen(france)).isTrue();
          seize(data, britain, "Paris");
          create(data, paris, britain, "infantry", 3);
          liberated = true;
        }
        game.runNextStep();
        if (step.getName().equals("greatBritainBattle")) {
          assertThat(Surrender.hasSurrendered(france)).isFalse();
          assertThat(paris.getOwner()).isEqualTo(france);
        }
        played = liberated && step.getName().equals("franceEndTurn");
      }
      log.info(
          "GW1936 rise: France has {} land zones, {} units, {} PUs",
          data.getMap().getTerritoriesOwnedBy(france).size(),
          unitsOf(data, france),
          france.getResources().getQuantity("PUs"));
      assertThat(played).isTrue();
      assertThat(unitsOf(data, france)).isPositive();
      assertThat(data.getMap().getTerritoriesOwnedBy(player(germany, "Free_France"))).isEmpty();
    } finally {
      game.stopGame();
    }
  }

  /** A surrender in another Player Turn (the user's reading): no Vichy, Home Country is lost. */
  @Test
  void franceSurrendersOutsideTheGermanPlayerTurn() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer france = player(germany, "France");
    final GamePlayer italy = player(germany, "Italy");
    final GamePlayer vichy = player(germany, "Vichy");
    final GamePlayer freeFrance = player(germany, "Free_France");
    final Territory south = territory(data, "Southern France");
    final GamePlayer britain = player(germany, "Great_Britain");
    final Unit transport =
        inPort(data, south, territory(data, "M1"), france, "naval_transport", 1).get(0);
    final Unit passenger = create(data, south, britain, "infantry", 1).get(0);
    data.performChange(
        ChangeFactory.unitPropertyChange(passenger, transport, Unit.PropertyName.TRANSPORTED_BY));
    data.performChange(InPort.inPort(passenger, transport.getInPort()));
    relate(data, italy, france, "War");
    seize(data, italy, "Paris");
    data.getSequence().setRoundAndStep(4, "Combat", italy);
    NationFall.afterCombat(bridge(data, italy, 11));
    assertThat(
            data.getMap().getTerritories().stream()
                .noneMatch(
                    t -> t.getUnits().contains(transport) || t.getUnits().contains(passenger)))
        .as("a ship in port and those aboard")
        .isTrue();
    assertThat(NationFall.hasFallen(france)).isTrue();
    assertThat(territory(data, "Paris").getOwner()).isEqualTo(italy);
    for (final String zone : List.of("Normandy", "Southern France", "Alsace-Lorraine")) {
      assertThat(territory(data, zone).getOwner().isNull()).as(zone).isTrue();
    }
    assertThat(unitsOf(data, france)).isZero();
    assertThat(unitsOf(data, vichy)).isZero();
    assertThat(data.getMap().getTerritoriesOwnedBy(vichy)).isEmpty();
    assertThat(NationFall.createdNow(data, vichy)).isFalse();
    for (final String zone : List.of("Corsica", "Syria", "Cochinchina", "French Guiana")) {
      assertThat(territory(data, zone).getOwner()).as(zone).isEqualTo(freeFrance);
    }
    assertThat(typesOf(territory(data, "A29"), freeFrance, Matches.unitIsSea()))
        .contains("battleship", "destroyer");
    assertThat(italy.getUnits()).as("captured ships being built").isNotEmpty();
    assertThat(freeFrance.isAtWar(italy)).isTrue();
    assertThat(freeFrance.isAtWar(germany)).isFalse();
  }

  /** The AI's answers when France surrenders. */
  @Test
  void theAiChoosesWhenFranceSurrenders() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer vichy = player(germany, "Vichy");
    final Territory south = territory(data, "Southern France");
    final Territory m1 = territory(data, "M1");
    final Territory m2 = territory(data, "M2");
    assertThat(ProCivilWar.choose(data, vichy, CivilWarChoice.PUPPET_FLEET, List.of(south, m1)))
        .isEqualTo(south);
    assertThat(
            ProCivilWar.choose(
                data,
                germany,
                CivilWarChoice.ACQUIRED_SHIP,
                List.of(m1, territory(data, "Western Germany"), m2)))
        .isEqualTo(territory(data, "Western Germany"));
    assertThat(
            ProCivilWar.choose(
                data,
                player(germany, "Great_Britain"),
                CivilWarChoice.EVACUATION,
                List.of(territory(data, "London"), m1)))
        .isEqualTo(territory(data, "London"));
  }

  /**
   * France has surrendered in Germany's Player Turn, with every die showing 8: its ships and
   * offshore land zones are Vichy's (Japan's in the Pacific).
   */
  private static GameData vichyData() {
    final GameData data = fallData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    relate(data, germany, player(germany, "France"), "War");
    seize(data, germany, "Paris");
    data.getSequence().setRoundAndStep(4, "Combat", germany);
    final IDelegateBridge bridge = bridge(data, germany, 7);
    when(bridge.getRemotePlayer(any())).thenReturn(mock(Player.class));
    NationFall.afterCombat(bridge);
    assertThat(territory(data, "Southern France").getOwner()).isEqualTo(player(germany, "Vichy"));
    return data;
  }

  /** Rule 4.11.3: Germany decides each turn whether it or Vichy gets Vichy's income. */
  @Test
  void germanyDecidesWhereVichysIncomeGoes() {
    for (final boolean takes : List.of(true, false)) {
      final GameData data = vichyData();
      final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
      final GamePlayer vichy = player(germany, "Vichy");
      setPus(data, germany, 10);
      setPus(data, vichy, 3);
      final int production =
          AbstractEndTurnDelegate.getProduction(data.getMap().getTerritoriesOwnedBy(vichy), data);
      assertThat(production).isPositive();
      assertThat(step(data, "vichyEndTurn").getDelegateName()).isEqualTo("endTurn");
      data.getSequence().setRoundAndStep(4, "Collect Income", vichy);
      final IDelegateBridge bridge = bridge(data, vichy, 0);
      final Player remote = remote(bridge);
      when(remote.takeControlledIncome(eq(vichy), eq(production), anyString())).thenReturn(takes);
      final EndTurnDelegate endTurn = new EndTurnDelegate();
      endTurn.initialize("endTurn", "endTurn");
      endTurn.setDelegateBridgeAndPlayer(bridge);
      endTurn.start();
      verify(bridge, Mockito.atLeastOnce()).getRemotePlayer(germany);
      assertThat(vichy.getResources().getQuantity("PUs")).isEqualTo(takes ? 3 : 3 + production);
      assertThat(germany.getResources().getQuantity("PUs")).isEqualTo(takes ? 10 + production : 10);
    }
  }

  /**
   * The nation sheets: Vichy, and CCP and KMT as Minor Powers, "may collect income without a
   * Capital"; FEC and ANZAC "may continue to collect income" when theirs is captured.
   */
  @Test
  void someNationsCollectIncomeWithoutCapital() {
    final GameData data = fallData();
    final GamePlayer japan = data.getPlayerList().getPlayerId("Japan");
    seize(data, japan, "Calcutta", "Sydney", "London");
    for (final String name : List.of("KMT", "CCP", "FEC", "ANZAC", "Great_Britain")) {
      final GamePlayer nation = player(japan, name);
      setPus(data, nation, 0);
      data.getSequence().setRoundAndStep(1, "Collect Income", nation);
      final IDelegateBridge bridge = bridge(data, nation, 0);
      remote(bridge);
      final EndTurnDelegate endTurn = new EndTurnDelegate();
      endTurn.initialize("endTurn", "endTurn");
      endTurn.setDelegateBridgeAndPlayer(bridge);
      endTurn.start();
      if (name.equals("Great_Britain")) {
        assertThat(nation.getResources().getQuantity("PUs")).as(name).isZero();
      } else {
        assertThat(nation.getResources().getQuantity("PUs")).as(name).isPositive();
      }
    }
  }

  /** The AI leaves Vichy its income when that pays for a ship on its build queue. */
  @Test
  void theAiLeavesVichyIncomeForItsShips() {
    final GameData data = vichyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer vichy = player(germany, "Vichy");
    data.performChange(ChangeFactory.removeUnits(vichy, List.copyOf(vichy.getUnits())));
    setPus(data, vichy, 20);
    assertThat(ProFall.takesIncome(data, vichy)).isTrue();
    final UnitType queued = data.getUnitTypeList().getUnitTypeOrThrow("battleship_queue2");
    data.performChange(ChangeFactory.addUnits(vichy, queued.create(1, vichy)));
    final int cost = LendLease.stageCost(data, queued);
    assertThat(cost).isPositive();
    assertThat(ProFall.takesIncome(data, vichy)).isFalse();
    setPus(data, vichy, cost - 1);
    assertThat(ProFall.takesIncome(data, vichy)).isTrue();
  }

  /**
   * Rule 4.11.3: attacked by anyone besides Free France, Vichy Aligns with Germany after the
   * Attacker's Combat Phase, with its IPP and its build queue.
   */
  @Test
  void vichyAlignsWithGermanyWhenAttacked() {
    final GameData data = vichyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer freeFrance = player(germany, "Free_France");
    final GamePlayer vichy = player(germany, "Vichy");
    final Territory syria = territory(data, "Syria");
    final Territory south = territory(data, "Southern France");
    declareWar(data, germany, britain);
    setPus(data, germany, 10);
    setPus(data, vichy, 4);
    final int queued = vichy.getUnits().size();
    final int inHand = germany.getUnits().size();
    assertThat(queued).isPositive();

    assertThat(freeFrance.isAtWar(vichy)).isTrue();
    data.getSequence().setRoundAndStep(4, "Combat", freeFrance);
    MinorAlignments.afterCombat(bridge(data, freeFrance, 0));
    assertThat(south.getOwner()).as("Free France's attack").isEqualTo(vichy);

    // a British land unit's combat move into Vichy's Syria declares war
    setShortfall(data, "Great_Britain", 0);
    final Territory from =
        data.getMap().getNeighbors(syria, Matches.isTerritoryOwnedBy(britain)).stream()
            .filter(t -> !t.isWater())
            .findFirst()
            .orElseThrow();
    final List<Unit> attackers = create(data, from, britain, "infantry", 3);
    final IDelegateBridge bridge = bridge(data, britain, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, britain);
    assertThat(moves.performMove(new MoveDescription(attackers, new Route(from, syria)))).isEmpty();
    assertThat(britain.isAtWar(vichy)).isTrue();
    assertThat(south.getOwner()).as("not before the Combat Phase is over").isEqualTo(vichy);
    MinorAlignments.afterCombat(bridge);
    assertThat(south.getOwner()).isEqualTo(germany);
    assertThat(unitsOf(data, vichy)).isZero();
    assertThat(vichy.getUnits()).isEmpty();
    assertThat(germany.getUnits()).hasSize(inHand + queued);
    assertThat(germany.getUnits()).allMatch(u -> u.isOwnedBy(germany));
    assertThat(vichy.getResources().getQuantity("PUs")).isZero();
    assertThat(germany.getResources().getQuantity("PUs")).isEqualTo(14);
    assertThat(MinorAlignments.incorporated(data, vichy)).isTrue();
  }

  /**
   * Rule 4.11.2: "Germany can Lend-lease IPPs to advance Vichy ships on the build queue." That is
   * the ship's payment for the turn; Vichy may pay for others itself.
   */
  @Test
  void germanyAdvancesVichysShipsByLendLease() {
    final GameData data = vichyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer vichy = player(germany, "Vichy");
    data.performChange(ChangeFactory.removeUnits(vichy, List.copyOf(vichy.getUnits())));
    final UnitType queue3 = data.getUnitTypeList().getUnitTypeOrThrow("battleship_queue3");
    final UnitType queue2 = data.getUnitTypeList().getUnitTypeOrThrow("battleship_queue2");
    data.performChange(ChangeFactory.addUnits(vichy, queue3.create(1, vichy)));
    seize(data, germany, "Paris", "Alsace-Lorraine");
    setPus(data, germany, 40);
    data.getSequence().setRoundAndStep(5, "Purchase Units", germany);
    final LendLease.Choice advance =
        LendLease.choices(data, germany, vichy).stream()
            .filter(c -> c.order().kind() == LendLease.Kind.ADVANCE)
            .findFirst()
            .orElseThrow();
    assertThat(advance.cost()).isEqualTo(LendLease.stageCost(data, queue3));
    assertThat(LendLease.declare(bridge(data, germany, 0), germany, List.of(advance.order())))
        .isEmpty();
    assertThat(germany.getResources().getQuantity("PUs")).isEqualTo(40 - advance.cost());
    assertThat(LendLease.pending(data, germany)).hasSize(1);
    LendLease.deliver(bridge(data, germany, 11), germany);
    assertThat(LendLease.pending(data, germany)).isEmpty();
    assertThat(vichy.getUnitCollection().getUnitCount(queue3)).as("not before its turn").isOne();

    data.getSequence().setRoundAndStep(5, "Purchase Units", vichy);
    setPus(data, vichy, 40);
    final PurchaseDelegate purchase = new PurchaseDelegate();
    purchase.initialize("purchase", "purchase");
    purchase.setDelegateBridgeAndPlayer(bridge(data, vichy, 0));
    purchase.start();
    assertThat(vichy.getUnitCollection().getUnitCount(queue3)).isZero();
    assertThat(vichy.getUnitCollection().getUnitCount(queue2)).isOne();
    final ProductionRule next =
        vichy.getProductionFrontier().getRules().stream()
            .filter(r -> r.getName().equals("buy_advance_battleship_queue2"))
            .findFirst()
            .orElseThrow();
    assertThat(purchase.purchase(IntegerMap.of(Map.of(next, 1)))).as("paid this turn").isNotNull();
    data.performChange(ChangeFactory.addUnits(vichy, queue2.create(1, vichy)));
    assertThat(purchase.purchase(IntegerMap.of(Map.of(next, 1)))).as("another").isNull();
    assertThat(vichy.getUnitCollection().getMatches(u -> isType(u, "battleship"))).hasSize(1);
  }

  /**
   * Rule 15.5 Operation Catapult: Great Britain attacks Vichy's ships in port without a declaration
   * of war, and Vichy does not Align with Germany.
   */
  @Test
  void operationCatapult() {
    final GameData data = vichyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer vichy = player(germany, "Vichy");
    final Territory south = territory(data, "Southern France");
    final Territory m1 = territory(data, "M1");
    final Territory m2 = territory(data, "M2");
    for (final Unit u : south.getMatches(InPort::isInPort)) {
      data.performChange(ChangeFactory.removeUnits(south, List.of(u)));
    }
    final List<Unit> ships = inPort(data, south, m1, vichy, "battleship", 2);
    final int hitPoints = hitPoints(ships);
    create(data, m2, britain, "fleet_carrier", 3);
    final List<Unit> bombers = create(data, m2, britain, "tactical_bomber", 6);
    for (final String other : List.of("FEC", "ANZAC", "USA", "USSR")) {
      assertThat(PortAttacks.facilities(data, player(germany, other), m1, bombers))
          .as(other)
          .isEmpty();
    }
    assertThat(PortAttacks.facilities(data, britain, m1, bombers)).hasSize(1);
    final IntegerMap<UnitType> values = new TuvCostsCalculator().getCostsForTuv(britain);

    final IDelegateBridge bridge = bridge(data, britain, 2);
    final Player remote = remote(bridge);
    when(remote.shouldBomberBomb(m1)).thenReturn(true);
    final MoveDelegate moves = combatMove(data, bridge, britain);
    final List<Unit> fighter = south.getMatches(u -> isType(u, "fighter") && u.isOwnedBy(vichy));
    assertThat(fighter).isNotEmpty();
    ProPortAttacks.attack(data, britain, values, moves);
    assertThat(m2.getUnits()).as("with a fighter there it should lose more").containsAll(bombers);
    data.performChange(ChangeFactory.removeUnits(south, fighter));
    ProPortAttacks.attack(data, britain, values, moves);
    data.performChange(ChangeFactory.addUnits(south, fighter));
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    assertThat(tracker.getPendingBattle(m1, BattleType.PORT_ATTACK).getAttackingUnits())
        .as("the AI attacks")
        .isNotEmpty();
    assertThat(tracker.hasPendingNonBombingBattle(m1)).isFalse();
    moves.end();
    when(remote.selectUnitsQuery(any(), any(), anyString())).thenReturn(List.of());
    data.getSequence().setRoundAndStep(1, "Combat", britain);
    data.getBattleDelegate().setDelegateBridgeAndPlayer(bridge);
    data.getBattleDelegate().start();
    verify(remote).selectUnitsQuery(eq(south), eq(fighter), anyString());
    data.getBattleDelegate().end();
    assertThat(hitPoints(south.getMatches(InPort::isInPort))).isLessThan(hitPoints);
    assertThat(britain.isAtWar(vichy)).isFalse();
    assertThat(south.getOwner()).isEqualTo(vichy);
    assertThat(MinorAlignments.incorporated(data, vichy)).isFalse();
  }

  /**
   * Rule 4.11.4: when Vichy attacks Free France, other nations' units there take no part, on land
   * and at sea; they leave a land zone Vichy conquers, and stay in the sea zone.
   */
  @Test
  void othersTakeNoPartInTheInternalFrenchConflict() {
    final GameData data = vichyData();
    final GamePlayer germany = data.getPlayerList().getPlayerId("Germany");
    final GamePlayer britain = player(germany, "Great_Britain");
    final GamePlayer freeFrance = player(germany, "Free_France");
    final GamePlayer vichy = player(germany, "Vichy");
    final Territory morocco = territory(data, "French Morocco");
    final Territory algeria = territory(data, "Western Algeria");
    declareWar(data, germany, britain);
    Alignment.update(bridge(data, germany, 0));
    assertThat(britain.isAllied(freeFrance)).isTrue();
    for (final boolean defended : List.of(true, false)) {
      seize(data, freeFrance, "French Morocco");
      data.performChange(ChangeFactory.removeUnits(morocco, List.copyOf(morocco.getUnits())));
      final List<Unit> french =
          defended ? create(data, morocco, freeFrance, "infantry", 1) : List.<Unit>of();
      final List<Unit> guests = create(data, morocco, britain, "infantry", 2);
      final List<Unit> attackers = create(data, algeria, vichy, "infantry", 4);
      final IDelegateBridge bridge = bridge(data, vichy, 0);
      final Player remote = remote(bridge);
      final MoveDelegate moves = combatMove(data, bridge, vichy);
      assertThat(moves.performMove(new MoveDescription(attackers, new Route(algeria, morocco))))
          .isEmpty();
      verify(remote, Mockito.never()).chooseDeclarationOfWar(any(), any(), any(), any());
      moves.end();
      fightAt(data, bridge, vichy, morocco);
      data.getBattleDelegate().end();
      assertThat(morocco.getOwner()).as("defended " + defended).isEqualTo(vichy);
      assertThat(french).noneMatch(u -> morocco.getUnits().contains(u));
      assertThat(morocco.getUnits()).doesNotContainAnyElementsOf(guests);
      assertThat(
              data.getMap().getTerritories().stream()
                  .filter(t -> t.getUnits().containsAll(guests))
                  .findFirst())
          .as("moved to the nearest Friendly land zone, unhurt")
          .hasValueSatisfying(
              t -> assertThat(t.isOwnedBy(britain) || t.getOwner().isAllied(britain)).isTrue());
      assertThat(britain.isAtWar(vichy)).isFalse();
    }

    final Territory sea = emptySea(data, "A50");
    final Unit prey = create(data, sea, freeFrance, "destroyer", 1).get(0);
    final List<Unit> british = create(data, sea, britain, "battleship", 2);
    final Territory beside =
        data.getMap().getNeighbors(sea, Matches.territoryIsWater()).iterator().next();
    emptySea(data, beside.getName());
    final List<Unit> raiders = create(data, beside, vichy, "destroyer", 4);
    final IDelegateBridge bridge = bridge(data, vichy, 0);
    remote(bridge);
    final MoveDelegate moves = combatMove(data, bridge, vichy);
    assertThat(moves.performMove(new MoveDescription(raiders, new Route(beside, sea)))).isEmpty();
    moves.end();
    fightAt(data, bridge, vichy, sea);
    data.getBattleDelegate().end();
    assertThat(sea.getUnits()).doesNotContain(prey);
    assertThat(sea.getUnits()).containsAll(british);
    assertThat(hitPoints(british)).isEqualTo(4);
  }

  private static CombatValue combatValue(
      final GameData data,
      final List<Unit> units,
      final Territory site,
      final boolean attacking,
      final Map<Unit, List<TerritoryEffect>> borderEffects) {
    return CombatValueBuilder.mainCombatValue()
        .enemyUnits(List.of())
        .friendlyUnits(units)
        .side(attacking ? BattleState.Side.OFFENSE : BattleState.Side.DEFENSE)
        .gameSequence(data.getSequence())
        .supportAttachments(data.getUnitTypeList().getSupportRules())
        .lhtrHeavyBombers(false)
        .gameDiceSides(data.getDiceSides())
        .territoryEffects(TerritoryEffectHelper.getEffects(site))
        .attackerBorderEffects(borderEffects)
        .build();
  }
}
