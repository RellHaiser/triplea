package games.strategy.triplea.attachments;

import com.google.common.annotations.VisibleForTesting;
import games.strategy.engine.data.Attachable;
import games.strategy.engine.data.DefaultAttachment;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.MutableProperty;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.gameparser.GameParseException;
import java.io.Serial;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.Getter;
import org.jetbrains.annotations.NonNls;
import org.triplea.java.collections.IntegerMap;
import org.triplea.util.Triple;

/**
 * An attachment for instances of {@link GamePlayer} that defines properties unrelated to rules (see
 * the class description of {@link AbstractPlayerRulesAttachment}). Note: Empty collection fields
 * default to null to minimize memory use and serialization size.
 */
public class PlayerAttachment extends DefaultAttachment {
  @Serial private static final long serialVersionUID = 1880755875866426270L;

  @Getter private int vps = 0;
  // need to store some data during a turn
  @Getter private int captureVps = 0;
  // number of capitals needed before we lose all our money
  @Getter private int retainCapitalNumber = 1;
  // number of capitals needed before we lose ability to gain money and produce units
  @Getter private int retainCapitalProduceNumber = 1;
  private @Nullable List<GamePlayer> giveUnitControl = null;
  private boolean giveUnitControlInAllTerritories = false;
  private @Nullable List<GamePlayer> captureUnitOnEnteringBy = null;
  // gives any technology researched to this player automatically
  private @Nullable List<GamePlayer> shareTechnology = null;
  // allows these players to help pay for technology
  private @Nullable List<GamePlayer> helpPayTechCost = null;
  // do we lose our money and have it disappear or is that money captured?
  private boolean destroysPus = false;
  // are we immune to being blockaded?
  private boolean immuneToBlockade = false;
  // what resources can be used for suicide attacks, and at what attack power
  private @Nullable IntegerMap<Resource> suicideAttackResources = null;
  // what can be hit by suicide attacks
  private @Nullable Set<UnitType> suicideAttackTargets = null;

  // placement limits on a flexible per player basis
  private @Nullable Set<Triple<Integer, String, Set<UnitType>>> placementLimit = null;

  // movement limits on a flexible per player basis
  private @Nullable Set<Triple<Integer, String, Set<UnitType>>> movementLimit = null;

  // attacking limits on a flexible per player basis
  private @Nullable Set<Triple<Integer, String, Set<UnitType>>> attackingLimit = null;

  // how far income stays below the production of the player's territories; income increases
  // (TriggerAttachment incomeIncrease) close the gap
  @Getter private int incomeShortfall = 0;

  // the player is at its Wartime Income once its shortfall is no more than this (e.g. Global War
  // 1936 rule 5.1); below 0 it needs none
  @Getter private int wartimeIncomeShortfall = -1;
  // recorded by the game: the player was at its Wartime Income before its income was decreased
  @Getter private boolean wartimeIncomeReached = false;

  // staged technology: no research while the player's income is below this (e.g. Global War 1936
  // rule 8.2: the USA researches from 10 IPP income)
  @Getter private int techMinimumIncome = 0;

  // with Supply Paths, the player's surface ships out of Naval Supply have -1 movement (e.g. Global
  // War 1936 rule 11.4: Major Powers)
  @Getter private boolean navalSupply = false;

  // Strategic Naval Movement (e.g. Global War 1936 rule 11.4.2): how many units the player may
  // move by it each turn
  @Getter private int strategicNavalMoves = 0;

  // players this player has declared war on through a political action (recorded by the game)
  private @Nullable List<GamePlayer> declaredWarOn = null;

  // Lend-lease (e.g. Global War 1936 rules 8.7, 12.4; LendLease): a Major Power sends it
  @Getter private boolean majorPower = false;
  // allied with the other players of its alliance that have this as soon as they are at war with
  // the same Major Power (Alignment)
  @Getter private boolean alignsInAlliance = false;
  // the player has surrendered when its enemies have all of these (Alignment); none: never
  private @Nullable Set<Territory> surrendersWithout = null;
  // to whom the player may send Lend-lease: "recipient:condition", recipient "*" for any other
  // player; condition yes, no, atWar (the recipient is at war with a Major Power) or group:<name>
  // (one sender of the player's alliance per round for the group's recipients)
  private @Nullable List<String> lendLease = null;
  // who gains Control of the player when it is attacked (Control): "Alliance:Major:Major..." for
  // an attacker of that Alliance
  private @Nullable List<String> controlledBy = null;
  // with whom and when the player Aligns (MinorAlignments): "Major:condition:args..."
  private @Nullable List<String> alignsWith = null;
  // the place steps since a nation surrendered in which the player could Align nations of its
  // choice (recorded by the game; MinorAlignments)
  @Getter private int alignmentPhases = 0;
  // the treaties (relationship types) the player has signed, also those since ended (recorded by
  // the game; Treaties)
  private @Nullable List<String> treaties = null;
  // the land zones the player has Annexed (recorded by the game; WarByMove)
  private @Nullable List<String> annexed = null;
  // whether the player has had no land zones and no units at some time (recorded by the game;
  // Eliminations)
  @Getter private boolean eliminated = false;
  // China (rule 4.9; ChineseWarlords): the nations whose Originally possessed land zones count when
  // attacked, those whose attacks and possessed land zones do not, and how the warlord's land zones
  // Align: "none:Nation", or "Bordering+Bordering:highRoll:Nation:highRoll:Nation..." for a land
  // zone bordering land zones possessed by exactly these
  private @Nullable List<String> chinaNations = null;
  private @Nullable List<String> chinaExempt = null;
  private @Nullable List<String> alignsWhenChinaAttacked = null;
  // rule 10.10.1: may be given land zones of its Home Country a Major Power conquers
  // (ChineseConquests)
  @Getter private boolean receivesConquests = false;
  // treaties offered to the player, once a game (recorded by the game; Treaties)
  private @Nullable List<String> treatiesOffered = null;
  // land zones the player gave away this turn, which its units must leave by the end of its
  // Non-combat Movement (recorded by the game; ChineseConquests)
  private @Nullable List<String> mustLeave = null;
  // technology rolls the player has from a treaty's trade, for its next technology step, whatever
  // its income (recorded by the game; Treaties)
  @Getter private int extraTechRolls = 0;
  // rules 3.4, 3.4.1: on the game end roller, recorded by the game (VictoryPoints): "sudden"
  // once the game is in Sudden Death, and "round:Alliance" for each roll an Alliance made then
  private @Nullable List<String> gameEndRolls = null;
  // rule 12.7: makes recruitment rolls without Control by rule 4.5 (a Minor Power its
  // scenario's controller plays, or one its national sheet gives them, e.g. CCP); others make
  // them only while Controlled. Never a Major Power (Recruitment)
  @Getter private boolean recruits = false;
  // national sheets: "start:Player:amount" or "complete:Player:amount", an income increase for the
  // player each time this one starts (buys) or completes (places) a Capital Ship
  // (CapitalShipIncome)
  private @Nullable List<String> capitalShipIncome = null;
  // rule 12.7: what a recruitment roll may give, "type" or "type*count", instead of the
  // game property Recruitment Units (e.g. Vichy's Foreign Legion)
  private @Nullable List<String> recruitmentUnits = null;
  // rule 12.7: its recruits go only to land zones with an IPP value (Vichy)
  @Getter private boolean recruitmentNeedsValue = false;
  // rule 12.7: counts all its land zones, offshore ones too (e.g. the Spanish factions)
  @Getter private boolean recruitmentCountsAllZones = false;
  // rule 12.7: makes recruitment rolls only while at war with this player (e.g. Finland, USSR)
  @Getter private @Nullable String recruitmentAtWarWith = null;
  // rule 12.7: a recruitment roll gives only units, no ship advance or facility repair (CCP)
  @Getter private boolean recruitmentUnitsOnly = false;
  // rule 12.7: its recruits go only to land zones of its Home Country (CCP)
  @Getter private boolean recruitmentInHomeCountry = false;
  // rule 14.2: a nation in a campaign (Campaign) against this Major Power (Abyssinia against
  // Italy)
  @Getter private @Nullable String campaignAgainst = null;
  // rule 14.2: the nation wins its campaign when it possesses all these land zones (Eritrea)
  private @Nullable List<String> campaignWinZones = null;
  // rule 14.2: campaignAgainst wins when it possesses all these land zones (Abyssinia)
  private @Nullable List<String> campaignLossZones = null;
  // rule 14.2: after the campaign is won, these players and campaignAgainst may attack each
  // other's units in campaignPeaceAttacksIn without a declaration of war (France, Free France)
  private @Nullable List<String> campaignPeaceAttacksBy = null;
  // rule 14.2: where (Abyssinia, Eritrea)
  private @Nullable List<String> campaignPeaceAttacksIn = null;
  // rule 14.2: who won the campaign: the nation or campaignAgainst (recorded by the game)
  @Getter private @Nullable String campaignWinner = null;
  // rule 14.3.1: the player evolves to a Major Power (Evolution) once the IPP values of its land
  // zones add up to this (13); 0: never
  @Getter private int evolvesAt = 0;
  // rule 14.3.1: the free factory placed in the new Capital: the first type in a land zone with the
  // territory effect second (factory_major:city), the third elsewhere (factory_medium)
  private @Nullable List<String> evolutionFactories = null;
  // rule 14.3.1: the production frontier the player buys from once evolved (its Major Power build
  // chart)
  @Getter private @Nullable String evolutionFrontier = null;
  // rule 14.3.1: the round in which the player evolved during its own Player Turn (recorded by the
  // game): it keeps decentralizedProduction for that turn
  @Getter private int evolvedInOwnTurn = 0;
  // rules 15.2, 15.7 Decentralized Production: unit types the player places without a factory in
  // any land zone of its Home Country held since the start of the Player Turn, until it is a Major
  // Power
  private @Nullable List<String> decentralizedProduction = null;
  // rule 15.2 Comintern Brothers: unit types the player may buy only while one of its land zones is
  // joined by a railroad to one of railroadProductionWith's, and places there without a factory
  private @Nullable List<String> railroadProduction = null;
  // rule 15.2: the player whose land zones those railroads lead to (USSR)
  @Getter private @Nullable String railroadProductionWith = null;
  // rule 1.12: roads that join two land zones for Lend-lease Supply Paths while a condition of this
  // player's holds, each zone:zone:condition (the Burma Road: Burma:Yunnan:<condition>)
  private @Nullable List<String> supplyRoads = null;
  // rule 1.12: unit types the player may buy only while a condition of its holds, and places in a
  // land zone without a factory, each zone:condition:type:type... (Yunnan, the Burma Road open:
  // artillery and aa_artillery)
  private @Nullable List<String> roadProduction = null;
  // rules 15.2, 15.4: the nations (the Chinese warlords) the player may make an influence roll on
  // in its Place Units Phase (Influence)
  private @Nullable List<String> influenceTargets = null;
  // rules 15.2, 15.4: the nation a warlord Aligns with on a successful influence roll (CCP, or the
  // Dadao Government for Japan)
  @Getter private @Nullable String influenceAlignsWith = null;
  // rules 15.2, 15.4: the nation a warlord Aligns with when the roll is the die's highest (KMT)
  @Getter private @Nullable String influenceBackfiresTo = null;
  // rule 15.4: land zones of the Minor Powers the player Controls count as its own for influence
  // rolls ("Japan Controls/Possesses")
  @Getter private boolean influenceCountsControlled = false;
  // rule 4.11: the player surrenders once, and others are created from it: "key=value" entries
  // (NationFall)
  private @Nullable List<String> fall = null;
  // rule 4.11, recorded: the round the player fell in, also once it is resurrected
  @Getter private int fallenRound = 0;
  // rule 4.11.1, recorded: the conqueror's units without movement left that may still move into
  // the surrounded capital, by id
  private @Nullable List<String> fallEntrants = null;
  // rule 10.10.3: where the player moves its Capital when it is captured (Capitals): land zones,
  // "homeCountry" for any of its Home Country, "possessed" for any it possesses
  private @Nullable List<String> capitalMoves = null;
  // rule 10.10.3: where the player's Capital was before it moved (recorded by the game)
  @Getter private @Nullable String capitalOriginally = null;
  // rule 10.10.3: the land zone its moved Capital added to its Home Country (recorded by the
  // game)
  @Getter private @Nullable String capitalHomeAdded = null;
  // rule 3.3: once-per-game objective placements done, "objective#placeN" (recorded by the game)
  private @Nullable List<String> objectivesPlaced = null;
  // rule 3.3: objective units given to place at a factory this turn (recorded by the game)
  private @Nullable List<String> objectivesHanded = null;
  // rule 3.3: a strategic objective, "key=value" fields joined by ";" (Objectives)
  private @Nullable List<String> objective = null;
  // chapter 15: a national special ability, "key=value" fields joined by ";" (Abilities)
  private @Nullable List<String> ability = null;
  // chapter 15: what the player's special abilities have done, "key=value" (recorded by the game)
  private @Nullable List<String> abilitiesUsed = null;
  // rule 3.3: the strategic objectives completed now (recorded by the game)
  private @Nullable List<String> objectivesMet = null;
  // rule 3.3: objectives whose kept points cannot be taken away (recorded by the game)
  private @Nullable List<String> objectivesKept = null;
  // rule 3.3: objectives lost for good (recorded by the game)
  private @Nullable List<String> objectivesLost = null;
  // rule 3.3: the round of the nation's last turn start (recorded by the game)
  @Getter private int objectivesRound = 0;
  // rule 4.11.3: when the player collects income, the one that Controls it may take it instead
  @Getter private boolean incomeToController = false;
  // rule 15.5 Operation Catapult: the player may attack these players' ships in port without
  // being at war with them
  private @Nullable List<String> portAttacksWithoutWar = null;
  // rule 4.11.2: the player may send these players Lend-lease that advances one of their ships
  // on the build queue
  private @Nullable List<String> lendLeaseAdvances = null;
  // rule 15.7 Low Morale: the unit types that, attacking, go back to the land zone they
  // attacked from on a die of lowMoraleRoll or more, until the player is a Major Power
  private @Nullable List<String> lowMorale = null;
  // rule 15.7: the die (1 to the dice sides) at or above which a lowMorale unit goes back
  @Getter private int lowMoraleRoll = 0;
  // rules 14.3, 15.2 (the user's reading): the player ceases to exist when it has no units,
  // until it is a Major Power; its land zones and facilities pass to this player
  @Getter private @Nullable String ceasesWithoutUnits = null;
  // rule 15.6 International Red Aid: the recipients the player may deliver airDeliveryCargo
  // to by one of its airDeliveryUnits that has not moved this turn
  private @Nullable List<String> airDeliveryTo = null;
  // rule 15.6: the unit types that deliver by air
  private @Nullable List<String> airDeliveryUnits = null;
  // rule 15.6: the unit types delivered by air
  private @Nullable List<String> airDeliveryCargo = null;
  // rule 15.6: nations at peace whose land zones the delivery may fly over
  private @Nullable List<String> airDeliveryOver = null;
  // rule 15.6, recorded at the end of the non-combat movement: the airDeliveryUnits that did
  // not move this turn, by id
  private @Nullable List<String> airDeliveryReady = null;
  // rule 15.6, recorded: the round of airDeliveryReady
  @Getter private int airDeliveryRound = 0;
  // rule 15.6: "recipient:canal:nation": the player's Lend-lease to the recipient may go
  // through the canal while the nation, neutral and not Controlled, possesses its land zones
  private @Nullable List<String> lendLeaseCanals = null;
  // rule 15.4: with influenceCountsControlled, the Minor Powers the player plays from the start
  // (Siam, the Dadao Government), whose land zones and units count as its own as do those of the
  // nations it Controls in play
  private @Nullable List<String> influenceControlled = null;
  // rules 15.2, 15.4: the round in which influenceZones was recorded (recorded by the game)
  @Getter private int influenceRound = 0;
  // rules 15.2, 15.4: the land zones that held the player's units at the beginning of its Player
  // Turn (recorded by the game), for Influencing Zones (glossary 0.2)
  private @Nullable List<String> influenceZones = null;
  // rule 4.9: for a nation in chinaExempt, the land zones it possessed at the start of the step
  // player's Combat Move (recorded by the game): attacks on them do not count as attacks on China
  private @Nullable List<String> zonesAtCombatStart = null;
  // rules 15.2, 15.4: the round of the player's last influence roll (recorded by the game): one
  // roll per Place Units Phase
  @Getter private int influenceRolledRound = 0;
  // rule 14.1: a side of a civil war (CivilWar); the war ends when one side possesses all
  // these land zones (the 6 continental Spanish land zones)
  private @Nullable List<String> civilWarZones = null;
  // rule 14.1: the other side of its civil war
  @Getter private @Nullable String civilWarOpponent = null;
  // rule 4.10: the Major Power that controls it after it wins its civil war: it gets its
  // volunteers and uses its naval facilities
  @Getter private @Nullable String civilWarController = null;
  // rule 14.1: it has won its civil war (recorded by the game)
  @Getter private boolean civilWarWon = false;
  // rule 4.10: after it wins, the unit types its controller gets free in each of its Place
  // Units Phases (the Blue Division, the International Brigade)
  private @Nullable List<String> civilWarVolunteers = null;
  // rule 4.10: where the volunteers are placed, besides the controller's capital (Madrid)
  private @Nullable List<String> civilWarVolunteersIn = null;
  // rule 4.10: no more volunteers: a land zone of civilWarVolunteersIn has been captured by an
  // Enemy (recorded by the game)
  @Getter private boolean civilWarVolunteersEnded = false;
  // rule 15.1: recruitment rolls it makes besides its own in its next Place Units Phase (the
  // Spanish Republicans' when the Condor Legion is created; recorded by the game)
  @Getter private int extraRecruitmentRolls = 0;
  // rule 15.1: the side of a civil war it may send the Condor Legion to (Germany: the Spanish
  // Nationalists), once a game while the war goes on
  @Getter private @Nullable String condorLegion = null;
  // rule 15.1: the unit types that may become the Condor Legion (fighter)
  private @Nullable List<String> condorLegionUnits = null;
  // rule 15.1: what creating the Condor Legion costs, in PUs
  @Getter private int condorLegionCost = 0;
  // rule 15.1: who gets an extra recruitment roll when the Condor Legion is created
  @Getter private @Nullable String condorLegionExtraRollFor = null;
  // rule 15.1: the Condor Legion's unit id, from its creation until it is recalled (recorded by
  // the game)
  @Getter private @Nullable String condorLegionUnit = null;
  // rule 15.1: the Condor Legion has been created (recorded by the game)
  @Getter private boolean condorLegionCreated = false;
  // rule 5.7: the player surrenders by its surrendersWith, surrendersWithout or
  // surrendersWithoutLandZones (Surrender)
  @Getter private boolean surrenders = false;
  // it surrenders when this player does
  @Getter private @Nullable String surrendersWith = null;
  // it surrenders when it possesses no land zones
  @Getter private boolean surrendersWithoutLandZones = false;
  // it has surrendered (recorded by the game; Surrender)
  @Getter private boolean surrendered = false;
  // rule 10.5.2: "Nation:Zone+Zone[:Declarer:Nation]": the player may attack the nation's units in
  // those land zones, at peace, from its land zones beside them, once the declarer has declared war
  // on that nation (BorderClashes)
  private @Nullable List<String> borderClash = null;
  // rule 5.5: the Monroe Doctrine: the nations whose units the player may attack at peace near
  // the Americas, and those whose attacks there declare war on it (MonroeDoctrine)
  private @Nullable List<String> monroeAgainst = null;
  //
  private @Nullable List<String> monroeDeclaredBy = null;
  // the USA's income-determined ship movement (ShipLimits): its ships do not move below this
  // income; below shipsFreeFrom they end beside its land zones, keep out of the canal
  // shipsKeepOutOf and escort only in sea zones whose names start escortSeas near its Home Country
  @Getter private int shipsMoveFrom = 0;
  //
  @Getter private int shipsFreeFrom = 0;
  //
  @Getter private @Nullable String shipsKeepOutOf = null;
  // the AI's purchase profile (e.g. Global War 1936 milestone 8): "land:air:naval" shares of its
  // spending in percent, at peace and at war, and the technologies to roll for first
  // ("Name:Name"), see ProPurchaseProfile
  @Getter private @Nullable String aiPurchasePeace = null;
  @Getter private @Nullable String aiPurchaseWar = null;
  @Getter private @Nullable String aiResearch = null;
  //
  @Getter private @Nullable String escortSeas = null;
  // rules 1.8, 1.13: "Passage:Nation", passages the player permits a nation (recorded by the
  // game; Passages), and "round:Passage" for each use (passageUsed)
  private @Nullable List<String> passageGranted = null;
  //
  private @Nullable List<String> passageUsed = null;
  // the player's sphere of influence: land zones it may attack without a declaration of war
  // (political actions with byCombatMoveInto); "dice:Player:Player...": an income increase for
  // the player each time one of these players captures or Aligns one of them (SphereOfInfluence)
  private @Nullable List<String> sphereOfInfluence = null;
  @Getter private @Nullable String sphereIncomeIncrease = null;
  // the zones of its sphere the players of sphereIncomeIncrease possess and have been counted
  // (recorded by the game)
  private @Nullable List<String> sphereZonesTaken = null;
  // "Controller:Attacker:Treaty": who gains Control of the player when Attacker attacks it after
  // Treaty has been signed, instead of the closest Major Power (Control)
  private @Nullable List<String> controlOverride = null;
  // no Lend-lease while the player's income is below this
  @Getter private int lendLeaseMinimumIncome = 0;
  // "recipient:n": +n Supply Path range when delivering Lend-lease to the recipient
  private @Nullable List<String> lendLeaseRangeBonus = null;
  // players in a civil war with this one (rule 12.5's prerequisite for electing to interdict)
  private @Nullable List<GamePlayer> civilWarWith = null;
  // recorded by the game: "round:recipient" for each Lend-lease the player declared
  private @Nullable List<String> lendLeaseDeclared = null;
  // recorded by the game: the senders whose Lend-lease this player attempted to interdict, and
  // those whose Lend-lease it destroyed
  private @Nullable List<GamePlayer> lendLeaseInterdictionAttempts = null;
  private @Nullable List<GamePlayer> lendLeaseInterdictions = null;

  // recorded by the game: players at war with a nation this player sent Lend-lease to at the time
  private @Nullable List<GamePlayer> lendLeaseToEnemiesOf = null;

  // Diplomacy (e.g. Global War 1936 rule 8.8; Diplomacy): a neutral Major Powers may develop
  // relationships with
  @Getter private boolean diplomacyTarget = false;
  // recorded by the game: "player:stage" for each player this one has a relationship with
  private @Nullable List<String> diplomacy = null;
  // recorded by the game: "round:player" for each diplomacy roll ("round:*" for an
  // anti-diplomacy roll)
  private @Nullable List<String> diplomacyRolled = null;

  // Convoy lines (e.g. Global War 1936 rule 1.5; ConvoyLines): "name:value:sea=sea=...", then
  // ":land=land" for the land territories the line starts or ends in. Territories by name.
  private @Nullable List<String> convoyLines = null;
  // recorded by the game: "line:PUs" for each loss to convoy raids since the end of the player's
  // last turn (ConvoyRaids)
  private @Nullable List<String> convoyLosses = null;

  // the player's Home Country (e.g. Global War 1936): where units with UnitAttachment
  // homeCountryPlacement may (inside) or may not (outside) be placed
  private @Nullable Set<Territory> homeCountry = null;

  public PlayerAttachment(final String name, final Attachable attachable, final GameData gameData) {
    super(name, attachable, gameData);
  }

  /** Convenience method. can be null */
  public static @Nullable PlayerAttachment get(final GamePlayer p) {
    // allow null
    return p.getPlayerAttachment();
  }

  static PlayerAttachment get(final GamePlayer p, final String nameOfAttachment) {
    final PlayerAttachment playerAttachment = p.getPlayerAttachment();
    if (playerAttachment == null) {
      throw new IllegalStateException(
          "No player attachment for: " + p.getName() + " with name: " + nameOfAttachment);
    }
    return playerAttachment;
  }

  /** The player's income shortfall, 0 without a player attachment. */
  public static int getIncomeShortfall(final GamePlayer p) {
    final PlayerAttachment pa = get(p);
    return pa == null ? 0 : pa.getIncomeShortfall();
  }

  /**
   * Whether the player has reached its Wartime Income (once reached, it stays so when its income
   * falls). True for players that need none.
   */
  public static boolean hasReachedWartimeIncome(final GamePlayer p) {
    final PlayerAttachment pa = get(p);
    return pa == null
        || pa.wartimeIncomeShortfall < 0
        || pa.wartimeIncomeReached
        || pa.incomeShortfall <= pa.wartimeIncomeShortfall;
  }

  /** The players that {@code p} has declared war on, empty without a player attachment. */
  public static List<GamePlayer> getDeclaredWarOn(final GamePlayer p) {
    final PlayerAttachment pa = get(p);
    return pa == null ? List.of() : pa.getDeclaredWarOn();
  }

  private void setIncomeShortfall(final int value) {
    incomeShortfall = Math.max(0, value);
  }

  private void setWartimeIncomeShortfall(final int value) {
    wartimeIncomeShortfall = value;
  }

  private void setWartimeIncomeReached(final Boolean value) {
    wartimeIncomeReached = value;
  }

  private void setTechMinimumIncome(final int value) {
    techMinimumIncome = Math.max(0, value);
  }

  @VisibleForTesting
  public void setNavalSupply(final Boolean value) {
    navalSupply = value;
  }

  @VisibleForTesting
  public void setStrategicNavalMoves(final Integer value) {
    strategicNavalMoves = Math.max(0, value);
  }

  private void setDeclaredWarOn(final String value) throws GameParseException {
    declaredWarOn = parsePlayerList(value, declaredWarOn);
  }

  private void setDeclaredWarOn(final List<GamePlayer> value) {
    declaredWarOn = value;
  }

  public List<GamePlayer> getDeclaredWarOn() {
    return getListProperty(declaredWarOn);
  }

  private void resetDeclaredWarOn() {
    declaredWarOn = null;
  }

  private void setMajorPower(final Boolean value) {
    majorPower = value;
  }

  private void setAlignsInAlliance(final Boolean value) {
    alignsInAlliance = value;
  }

  private void setSurrendersWithout(final String value) throws GameParseException {
    surrendersWithout = parseTerritories("surrendersWithout", value);
  }

  private void setSurrendersWithout(final Set<Territory> value) {
    surrendersWithout = value;
  }

  public Set<Territory> getSurrendersWithout() {
    return surrendersWithout == null ? Set.of() : surrendersWithout;
  }

  private void resetSurrendersWithout() {
    surrendersWithout = null;
  }

  private void setLendLease(final String value) throws GameParseException {
    final String[] parts = splitOnColon(value);
    if (parts.length < 2
        || (!parts[0].equals("*") && getData().getPlayerList().getPlayerId(parts[0]) == null)
        || !(parts[1].equals("yes")
            || parts[1].equals("no")
            || parts[1].equals("atWar")
            || (parts[1].equals("group") && parts.length == 3))) {
      throw new GameParseException(
          "lendLease must be recipient:yes|no|atWar|group:name, not " + value + thisErrorMsg());
    }
    if (lendLease == null) {
      lendLease = new ArrayList<>();
    }
    lendLease.add(value);
  }

  private void setControlledBy(final String value) throws GameParseException {
    final String[] parts = splitOnColon(value);
    if (parts.length < 2) {
      throw new GameParseException(
          "controlledBy must be Alliance:Major..., not " + value + thisErrorMsg());
    }
    for (int i = 1; i < parts.length; i++) {
      if (getData().getPlayerList().getPlayerId(parts[i]) == null) {
        throw new GameParseException("controlledBy: no player " + parts[i] + thisErrorMsg());
      }
    }
    if (controlledBy == null) {
      controlledBy = new ArrayList<>();
    }
    controlledBy.add(value);
  }

  private void setTreaties(final String value) throws GameParseException {
    if (treaties == null) {
      treaties = new ArrayList<>();
    }
    treaties.add(value.intern());
  }

  private void setTreaties(final List<String> value) {
    treaties = value;
  }

  public List<String> getTreaties() {
    return getListProperty(treaties);
  }

  private void resetTreaties() {
    treaties = null;
  }

  private void setAnnexed(final String value) throws GameParseException {
    if (annexed == null) {
      annexed = new ArrayList<>();
    }
    annexed.add(value.intern());
  }

  private void setAnnexed(final List<String> value) {
    annexed = value;
  }

  public List<String> getAnnexed() {
    return getListProperty(annexed);
  }

  private void resetAnnexed() {
    annexed = null;
  }

  private void setChinaNations(final String value) {
    if (chinaNations == null) {
      chinaNations = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      chinaNations.add(s.intern());
    }
  }

  private void setChinaNations(final List<String> value) {
    chinaNations = value;
  }

  public List<String> getChinaNations() {
    return getListProperty(chinaNations);
  }

  private void resetChinaNations() {
    chinaNations = null;
  }

  private void setChinaExempt(final String value) {
    if (chinaExempt == null) {
      chinaExempt = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      chinaExempt.add(s.intern());
    }
  }

  private void setChinaExempt(final List<String> value) {
    chinaExempt = value;
  }

  public List<String> getChinaExempt() {
    return getListProperty(chinaExempt);
  }

  private void resetChinaExempt() {
    chinaExempt = null;
  }

  private void setAlignsWhenChinaAttacked(final String value) {
    if (alignsWhenChinaAttacked == null) {
      alignsWhenChinaAttacked = new ArrayList<>();
    }
    alignsWhenChinaAttacked.add(value.intern());
  }

  private void setAlignsWhenChinaAttacked(final List<String> value) {
    alignsWhenChinaAttacked = value;
  }

  public List<String> getAlignsWhenChinaAttacked() {
    return getListProperty(alignsWhenChinaAttacked);
  }

  private void resetAlignsWhenChinaAttacked() {
    alignsWhenChinaAttacked = null;
  }

  private void setTreatiesOffered(final String value) {
    if (treatiesOffered == null) {
      treatiesOffered = new ArrayList<>();
    }
    treatiesOffered.add(value.intern());
  }

  private void setTreatiesOffered(final List<String> value) {
    treatiesOffered = value;
  }

  public List<String> getTreatiesOffered() {
    return getListProperty(treatiesOffered);
  }

  private void resetTreatiesOffered() {
    treatiesOffered = null;
  }

  private void setMustLeave(final String value) {
    if (mustLeave == null) {
      mustLeave = new ArrayList<>();
    }
    mustLeave.add(value.intern());
  }

  private void setMustLeave(final List<String> value) {
    mustLeave = value;
  }

  public List<String> getMustLeave() {
    return getListProperty(mustLeave);
  }

  private void resetMustLeave() {
    mustLeave = null;
  }

  private void setEliminated(final Boolean value) {
    eliminated = value;
  }

  private void setReceivesConquests(final Boolean value) {
    receivesConquests = value;
  }

  private void setExtraTechRolls(final Integer value) {
    extraTechRolls = value;
  }

  private void setSurrenders(final Boolean value) {
    surrenders = value;
  }

  private void setSurrendersWith(final String value) {
    surrendersWith = value.intern();
  }

  private void resetSurrendersWith() {
    surrendersWith = null;
  }

  private void setSurrendersWithoutLandZones(final Boolean value) {
    surrendersWithoutLandZones = value;
  }

  private void setSurrendered(final Boolean value) {
    surrendered = value;
  }

  private void setBorderClash(final String value) {
    if (borderClash == null) {
      borderClash = new ArrayList<>();
    }
    borderClash.add(value.intern());
  }

  private void setBorderClash(final List<String> value) {
    borderClash = value;
  }

  public List<String> getBorderClash() {
    return getListProperty(borderClash);
  }

  private void resetBorderClash() {
    borderClash = null;
  }

  private void setMonroeAgainst(final String value) {
    if (monroeAgainst == null) {
      monroeAgainst = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      monroeAgainst.add(s.intern());
    }
  }

  private void setMonroeAgainst(final List<String> value) {
    monroeAgainst = value;
  }

  public List<String> getMonroeAgainst() {
    return getListProperty(monroeAgainst);
  }

  private void resetMonroeAgainst() {
    monroeAgainst = null;
  }

  private void setMonroeDeclaredBy(final String value) {
    if (monroeDeclaredBy == null) {
      monroeDeclaredBy = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      monroeDeclaredBy.add(s.intern());
    }
  }

  private void setMonroeDeclaredBy(final List<String> value) {
    monroeDeclaredBy = value;
  }

  public List<String> getMonroeDeclaredBy() {
    return getListProperty(monroeDeclaredBy);
  }

  private void resetMonroeDeclaredBy() {
    monroeDeclaredBy = null;
  }

  private void setShipsMoveFrom(final Integer value) {
    shipsMoveFrom = value;
  }

  private void setShipsFreeFrom(final Integer value) {
    shipsFreeFrom = value;
  }

  private void setShipsKeepOutOf(final String value) {
    shipsKeepOutOf = value.intern();
  }

  private void resetShipsKeepOutOf() {
    shipsKeepOutOf = null;
  }

  private void setEscortSeas(final String value) {
    escortSeas = value.intern();
  }

  private void resetEscortSeas() {
    escortSeas = null;
  }

  private static String purchaseShares(final String name, final String value)
      throws GameParseException {
    final String[] s = value.split(":");
    try {
      if (s.length == 3) {
        int total = 0;
        for (final String share : s) {
          final int n = Integer.parseInt(share);
          if (n < 0) {
            throw new NumberFormatException(share);
          }
          total += n;
        }
        if (total > 0) {
          return value.intern();
        }
      }
    } catch (final NumberFormatException e) {
      // reported below
    }
    throw new GameParseException(name + " must be land:air:naval shares, got " + value);
  }

  private void setAiPurchasePeace(final String value) throws GameParseException {
    aiPurchasePeace = purchaseShares("aiPurchasePeace", value);
  }

  private void resetAiPurchasePeace() {
    aiPurchasePeace = null;
  }

  private void setAiPurchaseWar(final String value) throws GameParseException {
    aiPurchaseWar = purchaseShares("aiPurchaseWar", value);
  }

  private void resetAiPurchaseWar() {
    aiPurchaseWar = null;
  }

  private void setAiResearch(final String value) {
    aiResearch = value.intern();
  }

  private void resetAiResearch() {
    aiResearch = null;
  }

  private void setPassageGranted(final String value) {
    if (passageGranted == null) {
      passageGranted = new ArrayList<>();
    }
    passageGranted.add(value.intern());
  }

  private void setPassageGranted(final List<String> value) {
    passageGranted = value;
  }

  public List<String> getPassageGranted() {
    return getListProperty(passageGranted);
  }

  private void resetPassageGranted() {
    passageGranted = null;
  }

  private void setPassageUsed(final String value) {
    if (passageUsed == null) {
      passageUsed = new ArrayList<>();
    }
    passageUsed.add(value.intern());
  }

  private void setPassageUsed(final List<String> value) {
    passageUsed = value;
  }

  public List<String> getPassageUsed() {
    return getListProperty(passageUsed);
  }

  private void resetPassageUsed() {
    passageUsed = null;
  }

  private void setCapitalShipIncome(final String value) {
    if (capitalShipIncome == null) {
      capitalShipIncome = new ArrayList<>();
    }
    capitalShipIncome.add(value.intern());
  }

  private void setCapitalShipIncome(final List<String> value) {
    capitalShipIncome = value;
  }

  public List<String> getCapitalShipIncome() {
    return getListProperty(capitalShipIncome);
  }

  private void resetCapitalShipIncome() {
    capitalShipIncome = null;
  }

  private void setRecruits(final Boolean value) {
    recruits = value;
  }

  private void setRecruitmentUnits(final String value) {
    if (recruitmentUnits == null) {
      recruitmentUnits = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      recruitmentUnits.add(s.intern());
    }
  }

  private void setRecruitmentUnits(final List<String> value) {
    recruitmentUnits = value;
  }

  public List<String> getRecruitmentUnits() {
    return getListProperty(recruitmentUnits);
  }

  private void resetRecruitmentUnits() {
    recruitmentUnits = null;
  }

  private void setRecruitmentNeedsValue(final Boolean value) {
    recruitmentNeedsValue = value;
  }

  private void setRecruitmentCountsAllZones(final Boolean value) {
    recruitmentCountsAllZones = value;
  }

  private void setRecruitmentAtWarWith(final String value) {
    recruitmentAtWarWith = value.intern();
  }

  private void resetRecruitmentAtWarWith() {
    recruitmentAtWarWith = null;
  }

  private void setRecruitmentUnitsOnly(final Boolean value) {
    recruitmentUnitsOnly = value;
  }

  private void setCivilWarZones(final String value) {
    if (civilWarZones == null) {
      civilWarZones = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      civilWarZones.add(s.intern());
    }
  }

  private void setCivilWarZones(final List<String> value) {
    civilWarZones = value;
  }

  public List<String> getCivilWarZones() {
    return getListProperty(civilWarZones);
  }

  private void resetCivilWarZones() {
    civilWarZones = null;
  }

  private void setCivilWarOpponent(final String value) {
    civilWarOpponent = value.intern();
  }

  private void resetCivilWarOpponent() {
    civilWarOpponent = null;
  }

  private void setCivilWarController(final String value) {
    civilWarController = value.intern();
  }

  private void resetCivilWarController() {
    civilWarController = null;
  }

  private void setCivilWarWon(final Boolean value) {
    civilWarWon = value;
  }

  private void setCivilWarVolunteers(final String value) {
    if (civilWarVolunteers == null) {
      civilWarVolunteers = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      civilWarVolunteers.add(s.intern());
    }
  }

  private void setCivilWarVolunteers(final List<String> value) {
    civilWarVolunteers = value;
  }

  public List<String> getCivilWarVolunteers() {
    return getListProperty(civilWarVolunteers);
  }

  private void resetCivilWarVolunteers() {
    civilWarVolunteers = null;
  }

  private void setCivilWarVolunteersIn(final String value) {
    if (civilWarVolunteersIn == null) {
      civilWarVolunteersIn = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      civilWarVolunteersIn.add(s.intern());
    }
  }

  private void setCivilWarVolunteersIn(final List<String> value) {
    civilWarVolunteersIn = value;
  }

  public List<String> getCivilWarVolunteersIn() {
    return getListProperty(civilWarVolunteersIn);
  }

  private void resetCivilWarVolunteersIn() {
    civilWarVolunteersIn = null;
  }

  private void setCivilWarVolunteersEnded(final Boolean value) {
    civilWarVolunteersEnded = value;
  }

  private void setExtraRecruitmentRolls(final Integer value) {
    extraRecruitmentRolls = value;
  }

  private void setCondorLegion(final String value) {
    condorLegion = value.intern();
  }

  private void resetCondorLegion() {
    condorLegion = null;
  }

  private void setCondorLegionUnits(final String value) {
    if (condorLegionUnits == null) {
      condorLegionUnits = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      condorLegionUnits.add(s.intern());
    }
  }

  private void setCondorLegionUnits(final List<String> value) {
    condorLegionUnits = value;
  }

  public List<String> getCondorLegionUnits() {
    return getListProperty(condorLegionUnits);
  }

  private void resetCondorLegionUnits() {
    condorLegionUnits = null;
  }

  private void setCondorLegionCost(final Integer value) {
    condorLegionCost = value;
  }

  private void setCondorLegionExtraRollFor(final String value) {
    condorLegionExtraRollFor = value.intern();
  }

  private void resetCondorLegionExtraRollFor() {
    condorLegionExtraRollFor = null;
  }

  private void setCondorLegionUnit(final String value) {
    condorLegionUnit = value.intern();
  }

  private void resetCondorLegionUnit() {
    condorLegionUnit = null;
  }

  private void setCondorLegionCreated(final Boolean value) {
    condorLegionCreated = value;
  }

  private void setCampaignAgainst(final String value) {
    campaignAgainst = value.intern();
  }

  private void resetCampaignAgainst() {
    campaignAgainst = null;
  }

  private void setCampaignWinZones(final String value) {
    if (campaignWinZones == null) {
      campaignWinZones = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      campaignWinZones.add(s.intern());
    }
  }

  private void setCampaignWinZones(final List<String> value) {
    campaignWinZones = value;
  }

  public List<String> getCampaignWinZones() {
    return getListProperty(campaignWinZones);
  }

  private void resetCampaignWinZones() {
    campaignWinZones = null;
  }

  private void setCampaignLossZones(final String value) {
    if (campaignLossZones == null) {
      campaignLossZones = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      campaignLossZones.add(s.intern());
    }
  }

  private void setCampaignLossZones(final List<String> value) {
    campaignLossZones = value;
  }

  public List<String> getCampaignLossZones() {
    return getListProperty(campaignLossZones);
  }

  private void resetCampaignLossZones() {
    campaignLossZones = null;
  }

  private void setCampaignPeaceAttacksBy(final String value) {
    if (campaignPeaceAttacksBy == null) {
      campaignPeaceAttacksBy = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      campaignPeaceAttacksBy.add(s.intern());
    }
  }

  private void setCampaignPeaceAttacksBy(final List<String> value) {
    campaignPeaceAttacksBy = value;
  }

  public List<String> getCampaignPeaceAttacksBy() {
    return getListProperty(campaignPeaceAttacksBy);
  }

  private void resetCampaignPeaceAttacksBy() {
    campaignPeaceAttacksBy = null;
  }

  private void setCampaignPeaceAttacksIn(final String value) {
    if (campaignPeaceAttacksIn == null) {
      campaignPeaceAttacksIn = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      campaignPeaceAttacksIn.add(s.intern());
    }
  }

  private void setCampaignPeaceAttacksIn(final List<String> value) {
    campaignPeaceAttacksIn = value;
  }

  public List<String> getCampaignPeaceAttacksIn() {
    return getListProperty(campaignPeaceAttacksIn);
  }

  private void resetCampaignPeaceAttacksIn() {
    campaignPeaceAttacksIn = null;
  }

  private void setCampaignWinner(final String value) {
    campaignWinner = value.intern();
  }

  private void resetCampaignWinner() {
    campaignWinner = null;
  }

  private void setEvolvesAt(final Integer value) {
    evolvesAt = value;
  }

  private void setEvolutionFactories(final String value) {
    if (evolutionFactories == null) {
      evolutionFactories = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      evolutionFactories.add(s.intern());
    }
  }

  private void setEvolutionFactories(final List<String> value) {
    evolutionFactories = value;
  }

  public List<String> getEvolutionFactories() {
    return getListProperty(evolutionFactories);
  }

  private void resetEvolutionFactories() {
    evolutionFactories = null;
  }

  private void setEvolutionFrontier(final String value) {
    evolutionFrontier = value.intern();
  }

  private void resetEvolutionFrontier() {
    evolutionFrontier = null;
  }

  private void setEvolvedInOwnTurn(final Integer value) {
    evolvedInOwnTurn = value;
  }

  private void setDecentralizedProduction(final String value) {
    if (decentralizedProduction == null) {
      decentralizedProduction = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      decentralizedProduction.add(s.intern());
    }
  }

  private void setDecentralizedProduction(final List<String> value) {
    decentralizedProduction = value;
  }

  public List<String> getDecentralizedProduction() {
    return getListProperty(decentralizedProduction);
  }

  private void resetDecentralizedProduction() {
    decentralizedProduction = null;
  }

  private void setRailroadProduction(final String value) {
    if (railroadProduction == null) {
      railroadProduction = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      railroadProduction.add(s.intern());
    }
  }

  private void setRailroadProduction(final List<String> value) {
    railroadProduction = value;
  }

  public List<String> getRailroadProduction() {
    return getListProperty(railroadProduction);
  }

  private void resetRailroadProduction() {
    railroadProduction = null;
  }

  private void setRailroadProductionWith(final String value) {
    railroadProductionWith = value.intern();
  }

  private void resetRailroadProductionWith() {
    railroadProductionWith = null;
  }

  private void setSupplyRoads(final String value) {
    if (supplyRoads == null) {
      supplyRoads = new ArrayList<>();
    }
    supplyRoads.add(value.intern());
  }

  private void setSupplyRoads(final List<String> value) {
    supplyRoads = value;
  }

  public List<String> getSupplyRoads() {
    return getListProperty(supplyRoads);
  }

  private void resetSupplyRoads() {
    supplyRoads = null;
  }

  private void setRoadProduction(final String value) {
    if (roadProduction == null) {
      roadProduction = new ArrayList<>();
    }
    roadProduction.add(value.intern());
  }

  private void setRoadProduction(final List<String> value) {
    roadProduction = value;
  }

  public List<String> getRoadProduction() {
    return getListProperty(roadProduction);
  }

  private void resetRoadProduction() {
    roadProduction = null;
  }

  private void setInfluenceTargets(final String value) {
    if (influenceTargets == null) {
      influenceTargets = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      influenceTargets.add(s.intern());
    }
  }

  private void setInfluenceTargets(final List<String> value) {
    influenceTargets = value;
  }

  public List<String> getInfluenceTargets() {
    return getListProperty(influenceTargets);
  }

  private void resetInfluenceTargets() {
    influenceTargets = null;
  }

  private void setInfluenceAlignsWith(final String value) {
    influenceAlignsWith = value.intern();
  }

  private void resetInfluenceAlignsWith() {
    influenceAlignsWith = null;
  }

  private void setInfluenceBackfiresTo(final String value) {
    influenceBackfiresTo = value.intern();
  }

  private void resetInfluenceBackfiresTo() {
    influenceBackfiresTo = null;
  }

  private void setInfluenceCountsControlled(final Boolean value) {
    influenceCountsControlled = value;
  }

  private void setInfluenceRound(final Integer value) {
    influenceRound = value;
  }

  private void setInfluenceZones(final String value) {
    if (influenceZones == null) {
      influenceZones = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      influenceZones.add(s.intern());
    }
  }

  private void setInfluenceZones(final List<String> value) {
    influenceZones = value;
  }

  public List<String> getInfluenceZones() {
    return getListProperty(influenceZones);
  }

  private void resetInfluenceZones() {
    influenceZones = null;
  }

  private void setZonesAtCombatStart(final String value) {
    if (zonesAtCombatStart == null) {
      zonesAtCombatStart = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      zonesAtCombatStart.add(s.intern());
    }
  }

  private void setZonesAtCombatStart(final List<String> value) {
    zonesAtCombatStart = value;
  }

  public List<String> getZonesAtCombatStart() {
    return getListProperty(zonesAtCombatStart);
  }

  private void resetZonesAtCombatStart() {
    zonesAtCombatStart = null;
  }

  private void setInfluenceRolledRound(final Integer value) {
    influenceRolledRound = value;
  }

  private void setInfluenceControlled(final String value) {
    if (influenceControlled == null) {
      influenceControlled = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      influenceControlled.add(s.intern());
    }
  }

  private void setInfluenceControlled(final List<String> value) {
    influenceControlled = value;
  }

  public List<String> getInfluenceControlled() {
    return getListProperty(influenceControlled);
  }

  private void resetInfluenceControlled() {
    influenceControlled = null;
  }

  private void setLowMorale(final String value) {
    if (lowMorale == null) {
      lowMorale = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      lowMorale.add(s.intern());
    }
  }

  private void setLowMorale(final List<String> value) {
    lowMorale = value;
  }

  public List<String> getLowMorale() {
    return getListProperty(lowMorale);
  }

  private void resetLowMorale() {
    lowMorale = null;
  }

  private void setLowMoraleRoll(final Integer value) {
    lowMoraleRoll = value;
  }

  private void setCeasesWithoutUnits(final String value) {
    ceasesWithoutUnits = value.intern();
  }

  private void resetCeasesWithoutUnits() {
    ceasesWithoutUnits = null;
  }

  private void setAirDeliveryTo(final String value) {
    if (airDeliveryTo == null) {
      airDeliveryTo = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      airDeliveryTo.add(s.intern());
    }
  }

  private void setAirDeliveryTo(final List<String> value) {
    airDeliveryTo = value;
  }

  public List<String> getAirDeliveryTo() {
    return getListProperty(airDeliveryTo);
  }

  private void resetAirDeliveryTo() {
    airDeliveryTo = null;
  }

  private void setAirDeliveryUnits(final String value) {
    if (airDeliveryUnits == null) {
      airDeliveryUnits = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      airDeliveryUnits.add(s.intern());
    }
  }

  private void setAirDeliveryUnits(final List<String> value) {
    airDeliveryUnits = value;
  }

  public List<String> getAirDeliveryUnits() {
    return getListProperty(airDeliveryUnits);
  }

  private void resetAirDeliveryUnits() {
    airDeliveryUnits = null;
  }

  private void setAirDeliveryCargo(final String value) {
    if (airDeliveryCargo == null) {
      airDeliveryCargo = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      airDeliveryCargo.add(s.intern());
    }
  }

  private void setAirDeliveryCargo(final List<String> value) {
    airDeliveryCargo = value;
  }

  public List<String> getAirDeliveryCargo() {
    return getListProperty(airDeliveryCargo);
  }

  private void resetAirDeliveryCargo() {
    airDeliveryCargo = null;
  }

  private void setAirDeliveryOver(final String value) {
    if (airDeliveryOver == null) {
      airDeliveryOver = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      airDeliveryOver.add(s.intern());
    }
  }

  private void setAirDeliveryOver(final List<String> value) {
    airDeliveryOver = value;
  }

  public List<String> getAirDeliveryOver() {
    return getListProperty(airDeliveryOver);
  }

  private void resetAirDeliveryOver() {
    airDeliveryOver = null;
  }

  private void setAirDeliveryReady(final String value) {
    if (airDeliveryReady == null) {
      airDeliveryReady = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      airDeliveryReady.add(s.intern());
    }
  }

  private void setAirDeliveryReady(final List<String> value) {
    airDeliveryReady = value;
  }

  public List<String> getAirDeliveryReady() {
    return getListProperty(airDeliveryReady);
  }

  private void resetAirDeliveryReady() {
    airDeliveryReady = null;
  }

  private void setAirDeliveryRound(final Integer value) {
    airDeliveryRound = value;
  }

  private void setLendLeaseCanals(final String value) {
    if (lendLeaseCanals == null) {
      lendLeaseCanals = new ArrayList<>();
    }
    lendLeaseCanals.add(value.intern());
  }

  private void setLendLeaseCanals(final List<String> value) {
    lendLeaseCanals = value;
  }

  public List<String> getLendLeaseCanals() {
    return getListProperty(lendLeaseCanals);
  }

  private void resetLendLeaseCanals() {
    lendLeaseCanals = null;
  }

  private void setFall(final String value) {
    if (fall == null) {
      fall = new ArrayList<>();
    }
    fall.add(value.intern());
  }

  private void setFall(final List<String> value) {
    fall = value;
  }

  public List<String> getFall() {
    return getListProperty(fall);
  }

  private void resetFall() {
    fall = null;
  }

  private void setFallenRound(final Integer value) {
    fallenRound = value;
  }

  private void setFallEntrants(final String value) {
    if (fallEntrants == null) {
      fallEntrants = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      fallEntrants.add(s.intern());
    }
  }

  private void setFallEntrants(final List<String> value) {
    fallEntrants = value;
  }

  public List<String> getFallEntrants() {
    return getListProperty(fallEntrants);
  }

  private void resetFallEntrants() {
    fallEntrants = null;
  }

  private void setIncomeToController(final Boolean value) {
    incomeToController = value;
  }

  private void setPortAttacksWithoutWar(final String value) {
    if (portAttacksWithoutWar == null) {
      portAttacksWithoutWar = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      portAttacksWithoutWar.add(s.intern());
    }
  }

  private void setPortAttacksWithoutWar(final List<String> value) {
    portAttacksWithoutWar = value;
  }

  public List<String> getPortAttacksWithoutWar() {
    return getListProperty(portAttacksWithoutWar);
  }

  private void resetPortAttacksWithoutWar() {
    portAttacksWithoutWar = null;
  }

  private void setLendLeaseAdvances(final String value) {
    if (lendLeaseAdvances == null) {
      lendLeaseAdvances = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      lendLeaseAdvances.add(s.intern());
    }
  }

  private void setLendLeaseAdvances(final List<String> value) {
    lendLeaseAdvances = value;
  }

  public List<String> getLendLeaseAdvances() {
    return getListProperty(lendLeaseAdvances);
  }

  private void resetLendLeaseAdvances() {
    lendLeaseAdvances = null;
  }

  private void setCapitalMoves(final String value) {
    if (capitalMoves == null) {
      capitalMoves = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      capitalMoves.add(s.intern());
    }
  }

  private void setCapitalMoves(final List<String> value) {
    capitalMoves = value;
  }

  public List<String> getCapitalMoves() {
    return getListProperty(capitalMoves);
  }

  private void resetCapitalMoves() {
    capitalMoves = null;
  }

  private void setCapitalOriginally(final String value) {
    capitalOriginally = value.intern();
  }

  private void resetCapitalOriginally() {
    capitalOriginally = null;
  }

  private void setObjective(final String value) {
    if (objective == null) {
      objective = new ArrayList<>();
    }
    objective.add(value.intern());
  }

  private void setObjective(final List<String> value) {
    objective = value;
  }

  public List<String> getObjective() {
    return getListProperty(objective);
  }

  private void resetObjective() {
    objective = null;
  }

  private void setAbility(final String value) {
    if (ability == null) {
      ability = new ArrayList<>();
    }
    ability.add(value.intern());
  }

  private void setAbility(final List<String> value) {
    ability = value;
  }

  public List<String> getAbility() {
    return getListProperty(ability);
  }

  private void resetAbility() {
    ability = null;
  }

  private void setAbilitiesUsed(final String value) {
    if (abilitiesUsed == null) {
      abilitiesUsed = new ArrayList<>();
    }
    abilitiesUsed.add(value.intern());
  }

  private void setAbilitiesUsed(final List<String> value) {
    abilitiesUsed = value;
  }

  public List<String> getAbilitiesUsed() {
    return getListProperty(abilitiesUsed);
  }

  private void resetAbilitiesUsed() {
    abilitiesUsed = null;
  }

  private void setObjectivesMet(final String value) {
    if (objectivesMet == null) {
      objectivesMet = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      objectivesMet.add(s.intern());
    }
  }

  private void setObjectivesMet(final List<String> value) {
    objectivesMet = value;
  }

  public List<String> getObjectivesMet() {
    return getListProperty(objectivesMet);
  }

  private void resetObjectivesMet() {
    objectivesMet = null;
  }

  private void setObjectivesKept(final String value) {
    if (objectivesKept == null) {
      objectivesKept = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      objectivesKept.add(s.intern());
    }
  }

  private void setObjectivesKept(final List<String> value) {
    objectivesKept = value;
  }

  public List<String> getObjectivesKept() {
    return getListProperty(objectivesKept);
  }

  private void resetObjectivesKept() {
    objectivesKept = null;
  }

  private void setObjectivesLost(final String value) {
    if (objectivesLost == null) {
      objectivesLost = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      objectivesLost.add(s.intern());
    }
  }

  private void setObjectivesLost(final List<String> value) {
    objectivesLost = value;
  }

  public List<String> getObjectivesLost() {
    return getListProperty(objectivesLost);
  }

  private void resetObjectivesLost() {
    objectivesLost = null;
  }

  private void setObjectivesRound(final Integer value) {
    objectivesRound = value;
  }

  private void setObjectivesPlaced(final String value) {
    if (objectivesPlaced == null) {
      objectivesPlaced = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      objectivesPlaced.add(s.intern());
    }
  }

  private void setObjectivesPlaced(final List<String> value) {
    objectivesPlaced = value;
  }

  public List<String> getObjectivesPlaced() {
    return getListProperty(objectivesPlaced);
  }

  private void resetObjectivesPlaced() {
    objectivesPlaced = null;
  }

  private void setObjectivesHanded(final String value) {
    if (objectivesHanded == null) {
      objectivesHanded = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      objectivesHanded.add(s.intern());
    }
  }

  private void setObjectivesHanded(final List<String> value) {
    objectivesHanded = value;
  }

  public List<String> getObjectivesHanded() {
    return getListProperty(objectivesHanded);
  }

  private void resetObjectivesHanded() {
    objectivesHanded = null;
  }

  private void setCapitalHomeAdded(final String value) {
    capitalHomeAdded = value.intern();
  }

  private void resetCapitalHomeAdded() {
    capitalHomeAdded = null;
  }

  private void setRecruitmentInHomeCountry(final Boolean value) {
    recruitmentInHomeCountry = value;
  }

  private void setGameEndRolls(final String value) {
    if (gameEndRolls == null) {
      gameEndRolls = new ArrayList<>();
    }
    gameEndRolls.add(value.intern());
  }

  private void setGameEndRolls(final List<String> value) {
    gameEndRolls = value;
  }

  public List<String> getGameEndRolls() {
    return getListProperty(gameEndRolls);
  }

  private void resetGameEndRolls() {
    gameEndRolls = null;
  }

  private void setSphereOfInfluence(final String value) throws GameParseException {
    if (sphereOfInfluence == null) {
      sphereOfInfluence = new ArrayList<>();
    }
    sphereOfInfluence.add(value.intern());
  }

  private void setSphereOfInfluence(final List<String> value) {
    sphereOfInfluence = value;
  }

  public List<String> getSphereOfInfluence() {
    return getListProperty(sphereOfInfluence);
  }

  private void resetSphereOfInfluence() {
    sphereOfInfluence = null;
  }

  private void setSphereIncomeIncrease(final String value) {
    sphereIncomeIncrease = value.intern();
  }

  private void resetSphereIncomeIncrease() {
    sphereIncomeIncrease = null;
  }

  private void setSphereZonesTaken(final String value) throws GameParseException {
    if (sphereZonesTaken == null) {
      sphereZonesTaken = new ArrayList<>();
    }
    sphereZonesTaken.add(value.intern());
  }

  private void setSphereZonesTaken(final List<String> value) {
    sphereZonesTaken = value;
  }

  public List<String> getSphereZonesTaken() {
    return getListProperty(sphereZonesTaken);
  }

  private void resetSphereZonesTaken() {
    sphereZonesTaken = null;
  }

  private void setControlOverride(final String value) throws GameParseException {
    final String[] parts = splitOnColon(value);
    if (parts.length != 3
        || getData().getPlayerList().getPlayerId(parts[0]) == null
        || getData().getPlayerList().getPlayerId(parts[1]) == null) {
      throw new GameParseException(
          "controlOverride must be Controller:Attacker:Treaty, not " + value + thisErrorMsg());
    }
    if (controlOverride == null) {
      controlOverride = new ArrayList<>();
    }
    controlOverride.add(value.intern());
  }

  private void setControlOverride(final List<String> value) {
    controlOverride = value;
  }

  public List<String> getControlOverride() {
    return getListProperty(controlOverride);
  }

  private void resetControlOverride() {
    controlOverride = null;
  }

  /** The treaties {@code player} has signed, also those since ended. */
  public static List<String> getTreaties(final GamePlayer player) {
    final PlayerAttachment pa = get(player);
    return pa == null ? List.of() : pa.getTreaties();
  }

  /** The land zones {@code player} has Annexed. */
  public static List<String> getAnnexedZones(final GamePlayer player) {
    final PlayerAttachment pa = get(player);
    return pa == null ? List.of() : pa.getAnnexed();
  }

  private void setAlignsWith(final String value) throws GameParseException {
    final String[] parts = splitOnColon(value);
    if (parts.length < 2
        || (!parts[0].equals("*") && getData().getPlayerList().getPlayerId(parts[0]) == null)) {
      throw new GameParseException(
          "alignsWith must be Major:condition:args..., not " + value + thisErrorMsg());
    }
    if (alignsWith == null) {
      alignsWith = new ArrayList<>();
    }
    alignsWith.add(value);
  }

  private void setAlignsWith(final List<String> value) {
    alignsWith = value;
  }

  public List<String> getAlignsWith() {
    return getListProperty(alignsWith);
  }

  private void resetAlignsWith() {
    alignsWith = null;
  }

  private void setAlignmentPhases(final Integer value) {
    alignmentPhases = value;
  }

  private void setControlledBy(final List<String> value) {
    controlledBy = value;
  }

  public List<String> getControlledBy() {
    return getListProperty(controlledBy);
  }

  private void resetControlledBy() {
    controlledBy = null;
  }

  private void setLendLease(final List<String> value) {
    lendLease = value;
  }

  public List<String> getLendLease() {
    return getListProperty(lendLease);
  }

  private void resetLendLease() {
    lendLease = null;
  }

  private void setLendLeaseMinimumIncome(final int value) {
    lendLeaseMinimumIncome = Math.max(0, value);
  }

  private void setLendLeaseRangeBonus(final String value) throws GameParseException {
    final String[] parts = splitOnColon(value);
    if (parts.length != 2 || getData().getPlayerList().getPlayerId(parts[0]) == null) {
      throw new GameParseException(
          "lendLeaseRangeBonus must be recipient:n, not " + value + thisErrorMsg());
    }
    getInt(parts[1]);
    if (lendLeaseRangeBonus == null) {
      lendLeaseRangeBonus = new ArrayList<>();
    }
    lendLeaseRangeBonus.add(value);
  }

  private void setLendLeaseRangeBonus(final List<String> value) {
    lendLeaseRangeBonus = value;
  }

  public List<String> getLendLeaseRangeBonus() {
    return getListProperty(lendLeaseRangeBonus);
  }

  private void resetLendLeaseRangeBonus() {
    lendLeaseRangeBonus = null;
  }

  /** The extra Supply Path range when delivering Lend-lease to {@code recipient}. */
  public int getLendLeaseRangeBonus(final GamePlayer recipient) {
    int bonus = 0;
    for (final String entry : getLendLeaseRangeBonus()) {
      final String[] parts = splitOnColon(entry);
      if (parts[0].equals(recipient.getName())) {
        bonus += Integer.parseInt(parts[1]);
      }
    }
    return bonus;
  }

  private void setCivilWarWith(final String value) throws GameParseException {
    civilWarWith = parsePlayerList(value, civilWarWith);
  }

  private void setCivilWarWith(final List<GamePlayer> value) {
    civilWarWith = value;
  }

  public List<GamePlayer> getCivilWarWith() {
    return getListProperty(civilWarWith);
  }

  private void resetCivilWarWith() {
    civilWarWith = null;
  }

  private void setDiplomacyTarget(final Boolean value) {
    diplomacyTarget = value;
  }

  private void setDiplomacy(final String value) {
    if (diplomacy == null) {
      diplomacy = new ArrayList<>();
    }
    diplomacy.add(value);
  }

  private void setDiplomacy(final List<String> value) {
    diplomacy = value;
  }

  public List<String> getDiplomacy() {
    return getListProperty(diplomacy);
  }

  private void resetDiplomacy() {
    diplomacy = null;
  }

  private void setDiplomacyRolled(final String value) {
    if (diplomacyRolled == null) {
      diplomacyRolled = new ArrayList<>();
    }
    diplomacyRolled.add(value);
  }

  private void setDiplomacyRolled(final List<String> value) {
    diplomacyRolled = value;
  }

  public List<String> getDiplomacyRolled() {
    return getListProperty(diplomacyRolled);
  }

  private void resetDiplomacyRolled() {
    diplomacyRolled = null;
  }

  private void setConvoyLosses(final String value) {
    if (convoyLosses == null) {
      convoyLosses = new ArrayList<>();
    }
    convoyLosses.add(value);
  }

  private void setConvoyLosses(final List<String> value) {
    convoyLosses = value;
  }

  public List<String> getConvoyLosses() {
    return getListProperty(convoyLosses);
  }

  private void resetConvoyLosses() {
    convoyLosses = null;
  }

  private void setConvoyLines(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length < 3 || s.length > 4) {
      throw new GameParseException(
          "convoyLine must be name:value:seas or name:value:seas:ends, not "
              + value
              + thisErrorMsg());
    }
    if (getInt(s[1]) < 0) {
      throw new GameParseException("convoyLine value must not be negative" + thisErrorMsg());
    }
    for (int i = 2; i < s.length; i++) {
      for (final String name : s[i].split("=")) {
        final Territory t = getData().getMap().getTerritoryOrNull(name);
        if (t == null || t.isWater() != (i == 2)) {
          throw new GameParseException(
              "convoyLine: no such " + (i == 2 ? "sea zone: " : "land: ") + name + thisErrorMsg());
        }
      }
    }
    if (convoyLines == null) {
      convoyLines = new ArrayList<>();
    }
    convoyLines.add(value);
  }

  private void setConvoyLines(final List<String> value) {
    convoyLines = value;
  }

  public List<String> getConvoyLines() {
    return getListProperty(convoyLines);
  }

  private void resetConvoyLines() {
    convoyLines = null;
  }

  private void setLendLeaseDeclared(final String value) {
    if (lendLeaseDeclared == null) {
      lendLeaseDeclared = new ArrayList<>();
    }
    lendLeaseDeclared.add(value);
  }

  private void setLendLeaseDeclared(final List<String> value) {
    lendLeaseDeclared = value;
  }

  public List<String> getLendLeaseDeclared() {
    return getListProperty(lendLeaseDeclared);
  }

  private void resetLendLeaseDeclared() {
    lendLeaseDeclared = null;
  }

  private void setLendLeaseInterdictionAttempts(final String value) throws GameParseException {
    lendLeaseInterdictionAttempts = parsePlayerList(value, lendLeaseInterdictionAttempts);
  }

  private void setLendLeaseInterdictionAttempts(final List<GamePlayer> value) {
    lendLeaseInterdictionAttempts = value;
  }

  public List<GamePlayer> getLendLeaseInterdictionAttempts() {
    return getListProperty(lendLeaseInterdictionAttempts);
  }

  private void resetLendLeaseInterdictionAttempts() {
    lendLeaseInterdictionAttempts = null;
  }

  private void setLendLeaseInterdictions(final String value) throws GameParseException {
    lendLeaseInterdictions = parsePlayerList(value, lendLeaseInterdictions);
  }

  private void setLendLeaseInterdictions(final List<GamePlayer> value) {
    lendLeaseInterdictions = value;
  }

  public List<GamePlayer> getLendLeaseInterdictions() {
    return getListProperty(lendLeaseInterdictions);
  }

  private void resetLendLeaseInterdictions() {
    lendLeaseInterdictions = null;
  }

  private void setLendLeaseToEnemiesOf(final String value) throws GameParseException {
    lendLeaseToEnemiesOf = parsePlayerList(value, lendLeaseToEnemiesOf);
  }

  private void setLendLeaseToEnemiesOf(final List<GamePlayer> value) {
    lendLeaseToEnemiesOf = value;
  }

  public List<GamePlayer> getLendLeaseToEnemiesOf() {
    return getListProperty(lendLeaseToEnemiesOf);
  }

  private void resetLendLeaseToEnemiesOf() {
    lendLeaseToEnemiesOf = null;
  }

  /** Whether {@code t} is in {@code p}'s Home Country; false without a player attachment. */
  public static boolean isHomeCountry(final GamePlayer p, final Territory t) {
    final PlayerAttachment pa = get(p);
    return pa != null && pa.getHomeCountry().contains(t);
  }

  private void setHomeCountry(final String value) throws GameParseException {
    homeCountry = parseTerritories("homeCountry", value);
  }

  private Set<Territory> parseTerritories(final String option, final String value)
      throws GameParseException {
    final Set<Territory> territories = new HashSet<>();
    for (final String name : splitOnColon(value)) {
      final Territory t = getData().getMap().getTerritoryOrNull(name);
      if (t == null) {
        throw new GameParseException(option + ": no territory called " + name + thisErrorMsg());
      }
      territories.add(t);
    }
    return territories;
  }

  private void setHomeCountry(final Set<Territory> value) {
    homeCountry = value;
  }

  public Set<Territory> getHomeCountry() {
    return homeCountry == null ? Set.of() : homeCountry;
  }

  private void resetHomeCountry() {
    homeCountry = null;
  }

  private void setPlacementLimit(final String value) throws GameParseException {
    if (placementLimit == null) {
      placementLimit = new HashSet<>();
    }
    placementLimit.add(parseUnitLimit("placementLimit", value));
  }

  private void setPlacementLimit(final Set<Triple<Integer, String, Set<UnitType>>> value) {
    placementLimit = value;
  }

  public Set<Triple<Integer, String, Set<UnitType>>> getPlacementLimit() {
    return getSetProperty(placementLimit);
  }

  private void resetPlacementLimit() {
    placementLimit = null;
  }

  private void setMovementLimit(final String value) throws GameParseException {
    if (movementLimit == null) {
      movementLimit = new HashSet<>();
    }
    movementLimit.add(parseUnitLimit("movementLimit", value));
  }

  private void setMovementLimit(final Set<Triple<Integer, String, Set<UnitType>>> value) {
    movementLimit = value;
  }

  public Set<Triple<Integer, String, Set<UnitType>>> getMovementLimit() {
    return getSetProperty(movementLimit);
  }

  private void resetMovementLimit() {
    movementLimit = null;
  }

  private void setAttackingLimit(final String value) throws GameParseException {
    if (attackingLimit == null) {
      attackingLimit = new HashSet<>();
    }
    attackingLimit.add(parseUnitLimit("attackingLimit", value));
  }

  private void setAttackingLimit(final Set<Triple<Integer, String, Set<UnitType>>> value) {
    attackingLimit = value;
  }

  public Set<Triple<Integer, String, Set<UnitType>>> getAttackingLimit() {
    return getSetProperty(attackingLimit);
  }

  private void resetAttackingLimit() {
    attackingLimit = null;
  }

  private Triple<Integer, String, Set<UnitType>> parseUnitLimit(
      final String type, final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length < 3) {
      throw new GameParseException(
          type + " must have 3 parts: count, type, unit list" + thisErrorMsg());
    }
    final int max = getInt(s[0]);
    if (max < 0) {
      throw new GameParseException(type + " count must have a positive number" + thisErrorMsg());
    }
    if (!(s[1].equals("owned") || s[1].equals("allied") || s[1].equals("total"))) {
      throw new GameParseException(
          type + " type must be: owned, allied, or total" + thisErrorMsg());
    }
    final Set<UnitType> types = new HashSet<>();
    if (s[2].equalsIgnoreCase("all")) {
      types.addAll(getData().getUnitTypeList().getAllUnitTypes());
    } else {
      for (int i = 2; i < s.length; i++) {
        types.add(getUnitTypeOrThrow(s[i]));
      }
    }
    return Triple.of(max, s[1].intern(), types);
  }

  private void setSuicideAttackTargets(final String value) throws GameParseException {
    suicideAttackTargets = parseUnitTypes("suicideAttackTargets", value, suicideAttackTargets);
  }

  private void setSuicideAttackTargets(final Set<UnitType> value) {
    suicideAttackTargets = value;
  }

  public Set<UnitType> getSuicideAttackTargets() {
    return getSetProperty(suicideAttackTargets);
  }

  private void resetSuicideAttackTargets() {
    suicideAttackTargets = null;
  }

  private void setSuicideAttackResources(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length != 2) {
      throw new GameParseException(
          "suicideAttackResources must have exactly 2 fields" + thisErrorMsg());
    }
    final int attackValue = getInt(s[0]);
    if (attackValue < 0) {
      throw new GameParseException(
          "suicideAttackResources attack value must be positive" + thisErrorMsg());
    }
    final Resource r = getResourceOrThrowGameParseException(s[1]);
    if (suicideAttackResources == null) {
      suicideAttackResources = new IntegerMap<>();
    }
    suicideAttackResources.put(r, attackValue);
  }

  private void setSuicideAttackResources(final IntegerMap<Resource> value) {
    suicideAttackResources = value;
  }

  public IntegerMap<Resource> getSuicideAttackResources() {
    return getIntegerMapProperty(suicideAttackResources);
  }

  private void resetSuicideAttackResources() {
    suicideAttackResources = null;
  }

  private void setVps(final int value) {
    vps = value;
  }

  private void setCaptureVps(final String value) {
    captureVps = getInt(value);
  }

  private void setCaptureVps(final Integer value) {
    captureVps = value;
  }

  private void resetCaptureVps() {
    captureVps = 0;
  }

  private void setRetainCapitalNumber(final String value) {
    retainCapitalNumber = getInt(value);
  }

  private void setRetainCapitalNumber(final Integer value) {
    retainCapitalNumber = value;
  }

  private void resetRetainCapitalNumber() {
    retainCapitalNumber = 1;
  }

  private void setRetainCapitalProduceNumber(final String value) {
    retainCapitalProduceNumber = getInt(value);
  }

  private void setRetainCapitalProduceNumber(final Integer value) {
    retainCapitalProduceNumber = value;
  }

  private void resetRetainCapitalProduceNumber() {
    retainCapitalProduceNumber = 1;
  }

  private void setGiveUnitControl(final String value) throws GameParseException {
    giveUnitControl = parsePlayerList(value, giveUnitControl);
  }

  private void setGiveUnitControl(final List<GamePlayer> value) {
    giveUnitControl = value;
  }

  public List<GamePlayer> getGiveUnitControl() {
    return getListProperty(giveUnitControl);
  }

  private void resetGiveUnitControl() {
    giveUnitControl = null;
  }

  private void setGiveUnitControlInAllTerritories(final boolean value) {
    giveUnitControlInAllTerritories = value;
  }

  public boolean getGiveUnitControlInAllTerritories() {
    return giveUnitControlInAllTerritories;
  }

  private void setCaptureUnitOnEnteringBy(final String value) throws GameParseException {
    captureUnitOnEnteringBy = parsePlayerList(value, captureUnitOnEnteringBy);
  }

  private void setCaptureUnitOnEnteringBy(final List<GamePlayer> value) {
    captureUnitOnEnteringBy = value;
  }

  public List<GamePlayer> getCaptureUnitOnEnteringBy() {
    return getListProperty(captureUnitOnEnteringBy);
  }

  private void resetCaptureUnitOnEnteringBy() {
    captureUnitOnEnteringBy = null;
  }

  private void setShareTechnology(final String value) throws GameParseException {
    shareTechnology = parsePlayerList(value, shareTechnology);
  }

  private void setShareTechnology(final List<GamePlayer> value) {
    shareTechnology = value;
  }

  public List<GamePlayer> getShareTechnology() {
    return getListProperty(shareTechnology);
  }

  private void resetShareTechnology() {
    shareTechnology = null;
  }

  private void setHelpPayTechCost(final String value) throws GameParseException {
    helpPayTechCost = parsePlayerList(value, helpPayTechCost);
  }

  private void setHelpPayTechCost(final List<GamePlayer> value) {
    helpPayTechCost = value;
  }

  public List<GamePlayer> getHelpPayTechCost() {
    return getListProperty(helpPayTechCost);
  }

  private void resetHelpPayTechCost() {
    helpPayTechCost = null;
  }

  private void setDestroysPUs(final String value) {
    destroysPus = getBool(value);
  }

  private void setDestroysPUs(final Boolean value) {
    destroysPus = value;
  }

  public boolean getDestroysPUs() {
    return destroysPus;
  }

  private void resetDestroysPUs() {
    destroysPus = false;
  }

  private void setImmuneToBlockade(final String value) {
    immuneToBlockade = getBool(value);
  }

  private void setImmuneToBlockade(final Boolean value) {
    immuneToBlockade = value;
  }

  public boolean getImmuneToBlockade() {
    return immuneToBlockade;
  }

  private void resetImmuneToBlockade() {
    immuneToBlockade = false;
  }

  @Override
  public void validate(final GameState data) {}

  @Override
  public Optional<MutableProperty<?>> getPropertyOrEmpty(final @NonNls String propertyName) {
    return switch (propertyName) {
      case "vps" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt, this::setVps, this::getVps, () -> 0));
      case "captureVps" ->
          Optional.of(
              MutableProperty.of(
                  this::setCaptureVps,
                  this::setCaptureVps,
                  this::getCaptureVps,
                  this::resetCaptureVps));
      case "retainCapitalNumber" ->
          Optional.of(
              MutableProperty.of(
                  this::setRetainCapitalNumber,
                  this::setRetainCapitalNumber,
                  this::getRetainCapitalNumber,
                  this::resetRetainCapitalNumber));
      case "retainCapitalProduceNumber" ->
          Optional.of(
              MutableProperty.of(
                  this::setRetainCapitalProduceNumber,
                  this::setRetainCapitalProduceNumber,
                  this::getRetainCapitalProduceNumber,
                  this::resetRetainCapitalProduceNumber));
      case "giveUnitControl" ->
          Optional.of(
              MutableProperty.of(
                  this::setGiveUnitControl,
                  this::setGiveUnitControl,
                  this::getGiveUnitControl,
                  this::resetGiveUnitControl));
      case "giveUnitControlInAllTerritories" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setGiveUnitControlInAllTerritories,
                  this::getGiveUnitControlInAllTerritories,
                  () -> false));
      case "captureUnitOnEnteringBy" ->
          Optional.of(
              MutableProperty.of(
                  this::setCaptureUnitOnEnteringBy,
                  this::setCaptureUnitOnEnteringBy,
                  this::getCaptureUnitOnEnteringBy,
                  this::resetCaptureUnitOnEnteringBy));
      case "shareTechnology" ->
          Optional.of(
              MutableProperty.of(
                  this::setShareTechnology,
                  this::setShareTechnology,
                  this::getShareTechnology,
                  this::resetShareTechnology));
      case "helpPayTechCost" ->
          Optional.of(
              MutableProperty.of(
                  this::setHelpPayTechCost,
                  this::setHelpPayTechCost,
                  this::getHelpPayTechCost,
                  this::resetHelpPayTechCost));
      case "destroysPUs" ->
          Optional.of(
              MutableProperty.of(
                  this::setDestroysPUs,
                  this::setDestroysPUs,
                  this::getDestroysPUs,
                  this::resetDestroysPUs));
      case "immuneToBlockade" ->
          Optional.of(
              MutableProperty.of(
                  this::setImmuneToBlockade,
                  this::setImmuneToBlockade,
                  this::getImmuneToBlockade,
                  this::resetImmuneToBlockade));
      case "suicideAttackResources" ->
          Optional.of(
              MutableProperty.of(
                  this::setSuicideAttackResources,
                  this::setSuicideAttackResources,
                  this::getSuicideAttackResources,
                  this::resetSuicideAttackResources));
      case "suicideAttackTargets" ->
          Optional.of(
              MutableProperty.of(
                  this::setSuicideAttackTargets,
                  this::setSuicideAttackTargets,
                  this::getSuicideAttackTargets,
                  this::resetSuicideAttackTargets));
      case "placementLimit" ->
          Optional.of(
              MutableProperty.of(
                  this::setPlacementLimit,
                  this::setPlacementLimit,
                  this::getPlacementLimit,
                  this::resetPlacementLimit));
      case "movementLimit" ->
          Optional.of(
              MutableProperty.of(
                  this::setMovementLimit,
                  this::setMovementLimit,
                  this::getMovementLimit,
                  this::resetMovementLimit));
      case "attackingLimit" ->
          Optional.of(
              MutableProperty.of(
                  this::setAttackingLimit,
                  this::setAttackingLimit,
                  this::getAttackingLimit,
                  this::resetAttackingLimit));
      case "incomeShortfall" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setIncomeShortfall,
                  this::getIncomeShortfall,
                  () -> 0));
      case "wartimeIncomeShortfall" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setWartimeIncomeShortfall,
                  this::getWartimeIncomeShortfall,
                  () -> -1));
      case "wartimeIncomeReached" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setWartimeIncomeReached,
                  this::isWartimeIncomeReached,
                  () -> false));
      case "techMinimumIncome" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setTechMinimumIncome,
                  this::getTechMinimumIncome,
                  () -> 0));
      case "navalSupply" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setNavalSupply,
                  this::isNavalSupply,
                  () -> false));
      case "strategicNavalMoves" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setStrategicNavalMoves,
                  this::getStrategicNavalMoves,
                  () -> 0));
      case "declaredWarOn" ->
          Optional.of(
              MutableProperty.of(
                  this::setDeclaredWarOn,
                  this::setDeclaredWarOn,
                  this::getDeclaredWarOn,
                  this::resetDeclaredWarOn));
      case "majorPower" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setMajorPower,
                  this::isMajorPower,
                  () -> false));
      case "alignsInAlliance" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setAlignsInAlliance,
                  this::isAlignsInAlliance,
                  () -> false));
      case "surrendersWithout" ->
          Optional.of(
              MutableProperty.of(
                  this::setSurrendersWithout,
                  this::setSurrendersWithout,
                  this::getSurrendersWithout,
                  this::resetSurrendersWithout));
      case "treaties" ->
          Optional.of(
              MutableProperty.of(
                  this::setTreaties, this::setTreaties, this::getTreaties, this::resetTreaties));
      case "chinaNations" ->
          Optional.of(
              MutableProperty.of(
                  this::setChinaNations,
                  this::setChinaNations,
                  this::getChinaNations,
                  this::resetChinaNations));
      case "chinaExempt" ->
          Optional.of(
              MutableProperty.of(
                  this::setChinaExempt,
                  this::setChinaExempt,
                  this::getChinaExempt,
                  this::resetChinaExempt));
      case "alignsWhenChinaAttacked" ->
          Optional.of(
              MutableProperty.of(
                  this::setAlignsWhenChinaAttacked,
                  this::setAlignsWhenChinaAttacked,
                  this::getAlignsWhenChinaAttacked,
                  this::resetAlignsWhenChinaAttacked));
      case "treatiesOffered" ->
          Optional.of(
              MutableProperty.of(
                  this::setTreatiesOffered,
                  this::setTreatiesOffered,
                  this::getTreatiesOffered,
                  this::resetTreatiesOffered));
      case "mustLeave" ->
          Optional.of(
              MutableProperty.of(
                  this::setMustLeave,
                  this::setMustLeave,
                  this::getMustLeave,
                  this::resetMustLeave));
      case "eliminated" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setEliminated,
                  this::isEliminated,
                  () -> false));
      case "receivesConquests" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setReceivesConquests,
                  this::isReceivesConquests,
                  () -> false));
      case "surrenders" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setSurrenders,
                  this::isSurrenders,
                  () -> false));
      case "surrendersWith" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setSurrendersWith, this::getSurrendersWith, this::resetSurrendersWith));
      case "surrendersWithoutLandZones" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setSurrendersWithoutLandZones,
                  this::isSurrendersWithoutLandZones,
                  () -> false));
      case "surrendered" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setSurrendered,
                  this::isSurrendered,
                  () -> false));
      case "borderClash" ->
          Optional.of(
              MutableProperty.of(
                  this::setBorderClash,
                  this::setBorderClash,
                  this::getBorderClash,
                  this::resetBorderClash));
      case "monroeAgainst" ->
          Optional.of(
              MutableProperty.of(
                  this::setMonroeAgainst,
                  this::setMonroeAgainst,
                  this::getMonroeAgainst,
                  this::resetMonroeAgainst));
      case "monroeDeclaredBy" ->
          Optional.of(
              MutableProperty.of(
                  this::setMonroeDeclaredBy,
                  this::setMonroeDeclaredBy,
                  this::getMonroeDeclaredBy,
                  this::resetMonroeDeclaredBy));
      case "shipsMoveFrom" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setShipsMoveFrom,
                  this::getShipsMoveFrom,
                  () -> 0));
      case "shipsFreeFrom" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setShipsFreeFrom,
                  this::getShipsFreeFrom,
                  () -> 0));
      case "shipsKeepOutOf" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setShipsKeepOutOf, this::getShipsKeepOutOf, this::resetShipsKeepOutOf));
      case "escortSeas" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setEscortSeas, this::getEscortSeas, this::resetEscortSeas));
      case "aiPurchasePeace" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAiPurchasePeace, this::getAiPurchasePeace, this::resetAiPurchasePeace));
      case "aiPurchaseWar" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAiPurchaseWar, this::getAiPurchaseWar, this::resetAiPurchaseWar));
      case "aiResearch" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAiResearch, this::getAiResearch, this::resetAiResearch));
      case "passageGranted" ->
          Optional.of(
              MutableProperty.of(
                  this::setPassageGranted,
                  this::setPassageGranted,
                  this::getPassageGranted,
                  this::resetPassageGranted));
      case "passageUsed" ->
          Optional.of(
              MutableProperty.of(
                  this::setPassageUsed,
                  this::setPassageUsed,
                  this::getPassageUsed,
                  this::resetPassageUsed));
      case "recruits" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool, this::setRecruits, this::isRecruits, () -> false));
      case "capitalShipIncome" ->
          Optional.of(
              MutableProperty.of(
                  this::setCapitalShipIncome,
                  this::setCapitalShipIncome,
                  this::getCapitalShipIncome,
                  this::resetCapitalShipIncome));
      case "recruitmentUnits" ->
          Optional.of(
              MutableProperty.of(
                  this::setRecruitmentUnits,
                  this::setRecruitmentUnits,
                  this::getRecruitmentUnits,
                  this::resetRecruitmentUnits));
      case "recruitmentNeedsValue" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setRecruitmentNeedsValue,
                  this::isRecruitmentNeedsValue,
                  () -> false));
      case "recruitmentCountsAllZones" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setRecruitmentCountsAllZones,
                  this::isRecruitmentCountsAllZones,
                  () -> false));
      case "recruitmentAtWarWith" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setRecruitmentAtWarWith,
                  this::getRecruitmentAtWarWith,
                  this::resetRecruitmentAtWarWith));
      case "recruitmentUnitsOnly" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setRecruitmentUnitsOnly,
                  this::isRecruitmentUnitsOnly,
                  () -> false));
      case "civilWarZones" ->
          Optional.of(
              MutableProperty.of(
                  this::setCivilWarZones,
                  this::setCivilWarZones,
                  this::getCivilWarZones,
                  this::resetCivilWarZones));
      case "civilWarOpponent" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCivilWarOpponent,
                  this::getCivilWarOpponent,
                  this::resetCivilWarOpponent));
      case "civilWarController" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCivilWarController,
                  this::getCivilWarController,
                  this::resetCivilWarController));
      case "civilWarWon" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setCivilWarWon,
                  this::isCivilWarWon,
                  () -> false));
      case "civilWarVolunteers" ->
          Optional.of(
              MutableProperty.of(
                  this::setCivilWarVolunteers,
                  this::setCivilWarVolunteers,
                  this::getCivilWarVolunteers,
                  this::resetCivilWarVolunteers));
      case "civilWarVolunteersIn" ->
          Optional.of(
              MutableProperty.of(
                  this::setCivilWarVolunteersIn,
                  this::setCivilWarVolunteersIn,
                  this::getCivilWarVolunteersIn,
                  this::resetCivilWarVolunteersIn));
      case "civilWarVolunteersEnded" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setCivilWarVolunteersEnded,
                  this::isCivilWarVolunteersEnded,
                  () -> false));
      case "extraRecruitmentRolls" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setExtraRecruitmentRolls,
                  this::getExtraRecruitmentRolls,
                  () -> 0));
      case "condorLegion" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCondorLegion, this::getCondorLegion, this::resetCondorLegion));
      case "condorLegionUnits" ->
          Optional.of(
              MutableProperty.of(
                  this::setCondorLegionUnits,
                  this::setCondorLegionUnits,
                  this::getCondorLegionUnits,
                  this::resetCondorLegionUnits));
      case "condorLegionCost" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setCondorLegionCost,
                  this::getCondorLegionCost,
                  () -> 0));
      case "condorLegionExtraRollFor" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCondorLegionExtraRollFor,
                  this::getCondorLegionExtraRollFor,
                  this::resetCondorLegionExtraRollFor));
      case "condorLegionUnit" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCondorLegionUnit,
                  this::getCondorLegionUnit,
                  this::resetCondorLegionUnit));
      case "condorLegionCreated" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setCondorLegionCreated,
                  this::isCondorLegionCreated,
                  () -> false));
      case "campaignAgainst" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCampaignAgainst, this::getCampaignAgainst, this::resetCampaignAgainst));
      case "campaignWinZones" ->
          Optional.of(
              MutableProperty.of(
                  this::setCampaignWinZones,
                  this::setCampaignWinZones,
                  this::getCampaignWinZones,
                  this::resetCampaignWinZones));
      case "campaignLossZones" ->
          Optional.of(
              MutableProperty.of(
                  this::setCampaignLossZones,
                  this::setCampaignLossZones,
                  this::getCampaignLossZones,
                  this::resetCampaignLossZones));
      case "campaignPeaceAttacksBy" ->
          Optional.of(
              MutableProperty.of(
                  this::setCampaignPeaceAttacksBy,
                  this::setCampaignPeaceAttacksBy,
                  this::getCampaignPeaceAttacksBy,
                  this::resetCampaignPeaceAttacksBy));
      case "campaignPeaceAttacksIn" ->
          Optional.of(
              MutableProperty.of(
                  this::setCampaignPeaceAttacksIn,
                  this::setCampaignPeaceAttacksIn,
                  this::getCampaignPeaceAttacksIn,
                  this::resetCampaignPeaceAttacksIn));
      case "campaignWinner" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCampaignWinner, this::getCampaignWinner, this::resetCampaignWinner));
      case "evolvesAt" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt, this::setEvolvesAt, this::getEvolvesAt, () -> 0));
      case "evolutionFactories" ->
          Optional.of(
              MutableProperty.of(
                  this::setEvolutionFactories,
                  this::setEvolutionFactories,
                  this::getEvolutionFactories,
                  this::resetEvolutionFactories));
      case "evolutionFrontier" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setEvolutionFrontier,
                  this::getEvolutionFrontier,
                  this::resetEvolutionFrontier));
      case "evolvedInOwnTurn" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setEvolvedInOwnTurn,
                  this::getEvolvedInOwnTurn,
                  () -> 0));
      case "decentralizedProduction" ->
          Optional.of(
              MutableProperty.of(
                  this::setDecentralizedProduction,
                  this::setDecentralizedProduction,
                  this::getDecentralizedProduction,
                  this::resetDecentralizedProduction));
      case "railroadProduction" ->
          Optional.of(
              MutableProperty.of(
                  this::setRailroadProduction,
                  this::setRailroadProduction,
                  this::getRailroadProduction,
                  this::resetRailroadProduction));
      case "railroadProductionWith" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setRailroadProductionWith,
                  this::getRailroadProductionWith,
                  this::resetRailroadProductionWith));
      case "supplyRoads" ->
          Optional.of(
              MutableProperty.of(
                  this::setSupplyRoads,
                  this::setSupplyRoads,
                  this::getSupplyRoads,
                  this::resetSupplyRoads));
      case "roadProduction" ->
          Optional.of(
              MutableProperty.of(
                  this::setRoadProduction,
                  this::setRoadProduction,
                  this::getRoadProduction,
                  this::resetRoadProduction));
      case "influenceTargets" ->
          Optional.of(
              MutableProperty.of(
                  this::setInfluenceTargets,
                  this::setInfluenceTargets,
                  this::getInfluenceTargets,
                  this::resetInfluenceTargets));
      case "influenceAlignsWith" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setInfluenceAlignsWith,
                  this::getInfluenceAlignsWith,
                  this::resetInfluenceAlignsWith));
      case "influenceBackfiresTo" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setInfluenceBackfiresTo,
                  this::getInfluenceBackfiresTo,
                  this::resetInfluenceBackfiresTo));
      case "influenceCountsControlled" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setInfluenceCountsControlled,
                  this::isInfluenceCountsControlled,
                  () -> false));
      case "influenceRound" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setInfluenceRound,
                  this::getInfluenceRound,
                  () -> 0));
      case "influenceZones" ->
          Optional.of(
              MutableProperty.of(
                  this::setInfluenceZones,
                  this::setInfluenceZones,
                  this::getInfluenceZones,
                  this::resetInfluenceZones));
      case "zonesAtCombatStart" ->
          Optional.of(
              MutableProperty.of(
                  this::setZonesAtCombatStart,
                  this::setZonesAtCombatStart,
                  this::getZonesAtCombatStart,
                  this::resetZonesAtCombatStart));
      case "influenceRolledRound" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setInfluenceRolledRound,
                  this::getInfluenceRolledRound,
                  () -> 0));
      case "influenceControlled" ->
          Optional.of(
              MutableProperty.of(
                  this::setInfluenceControlled,
                  this::setInfluenceControlled,
                  this::getInfluenceControlled,
                  this::resetInfluenceControlled));
      case "lowMorale" ->
          Optional.of(
              MutableProperty.of(
                  this::setLowMorale,
                  this::setLowMorale,
                  this::getLowMorale,
                  this::resetLowMorale));
      case "lowMoraleRoll" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setLowMoraleRoll,
                  this::getLowMoraleRoll,
                  () -> 0));
      case "ceasesWithoutUnits" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCeasesWithoutUnits,
                  this::getCeasesWithoutUnits,
                  this::resetCeasesWithoutUnits));
      case "airDeliveryTo" ->
          Optional.of(
              MutableProperty.of(
                  this::setAirDeliveryTo,
                  this::setAirDeliveryTo,
                  this::getAirDeliveryTo,
                  this::resetAirDeliveryTo));
      case "airDeliveryUnits" ->
          Optional.of(
              MutableProperty.of(
                  this::setAirDeliveryUnits,
                  this::setAirDeliveryUnits,
                  this::getAirDeliveryUnits,
                  this::resetAirDeliveryUnits));
      case "airDeliveryCargo" ->
          Optional.of(
              MutableProperty.of(
                  this::setAirDeliveryCargo,
                  this::setAirDeliveryCargo,
                  this::getAirDeliveryCargo,
                  this::resetAirDeliveryCargo));
      case "airDeliveryOver" ->
          Optional.of(
              MutableProperty.of(
                  this::setAirDeliveryOver,
                  this::setAirDeliveryOver,
                  this::getAirDeliveryOver,
                  this::resetAirDeliveryOver));
      case "airDeliveryReady" ->
          Optional.of(
              MutableProperty.of(
                  this::setAirDeliveryReady,
                  this::setAirDeliveryReady,
                  this::getAirDeliveryReady,
                  this::resetAirDeliveryReady));
      case "airDeliveryRound" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setAirDeliveryRound,
                  this::getAirDeliveryRound,
                  () -> 0));
      case "lendLeaseCanals" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLeaseCanals,
                  this::setLendLeaseCanals,
                  this::getLendLeaseCanals,
                  this::resetLendLeaseCanals));
      case "fall" ->
          Optional.of(
              MutableProperty.of(this::setFall, this::setFall, this::getFall, this::resetFall));
      case "fallenRound" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt, this::setFallenRound, this::getFallenRound, () -> 0));
      case "fallEntrants" ->
          Optional.of(
              MutableProperty.of(
                  this::setFallEntrants,
                  this::setFallEntrants,
                  this::getFallEntrants,
                  this::resetFallEntrants));
      case "incomeToController" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setIncomeToController,
                  this::isIncomeToController,
                  () -> false));
      case "portAttacksWithoutWar" ->
          Optional.of(
              MutableProperty.of(
                  this::setPortAttacksWithoutWar,
                  this::setPortAttacksWithoutWar,
                  this::getPortAttacksWithoutWar,
                  this::resetPortAttacksWithoutWar));
      case "lendLeaseAdvances" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLeaseAdvances,
                  this::setLendLeaseAdvances,
                  this::getLendLeaseAdvances,
                  this::resetLendLeaseAdvances));
      case "capitalMoves" ->
          Optional.of(
              MutableProperty.of(
                  this::setCapitalMoves,
                  this::setCapitalMoves,
                  this::getCapitalMoves,
                  this::resetCapitalMoves));
      case "capitalOriginally" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCapitalOriginally,
                  this::getCapitalOriginally,
                  this::resetCapitalOriginally));
      case "objective" ->
          Optional.of(
              MutableProperty.of(
                  this::setObjective,
                  this::setObjective,
                  this::getObjective,
                  this::resetObjective));
      case "ability" ->
          Optional.of(
              MutableProperty.of(
                  this::setAbility, this::setAbility, this::getAbility, this::resetAbility));
      case "abilitiesUsed" ->
          Optional.of(
              MutableProperty.of(
                  this::setAbilitiesUsed,
                  this::setAbilitiesUsed,
                  this::getAbilitiesUsed,
                  this::resetAbilitiesUsed));
      case "objectivesMet" ->
          Optional.of(
              MutableProperty.of(
                  this::setObjectivesMet,
                  this::setObjectivesMet,
                  this::getObjectivesMet,
                  this::resetObjectivesMet));
      case "objectivesKept" ->
          Optional.of(
              MutableProperty.of(
                  this::setObjectivesKept,
                  this::setObjectivesKept,
                  this::getObjectivesKept,
                  this::resetObjectivesKept));
      case "objectivesLost" ->
          Optional.of(
              MutableProperty.of(
                  this::setObjectivesLost,
                  this::setObjectivesLost,
                  this::getObjectivesLost,
                  this::resetObjectivesLost));
      case "objectivesRound" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setObjectivesRound,
                  this::getObjectivesRound,
                  () -> 0));
      case "objectivesPlaced" ->
          Optional.of(
              MutableProperty.of(
                  this::setObjectivesPlaced,
                  this::setObjectivesPlaced,
                  this::getObjectivesPlaced,
                  this::resetObjectivesPlaced));
      case "objectivesHanded" ->
          Optional.of(
              MutableProperty.of(
                  this::setObjectivesHanded,
                  this::setObjectivesHanded,
                  this::getObjectivesHanded,
                  this::resetObjectivesHanded));
      case "capitalHomeAdded" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCapitalHomeAdded,
                  this::getCapitalHomeAdded,
                  this::resetCapitalHomeAdded));
      case "recruitmentInHomeCountry" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setRecruitmentInHomeCountry,
                  this::isRecruitmentInHomeCountry,
                  () -> false));
      case "gameEndRolls" ->
          Optional.of(
              MutableProperty.of(
                  this::setGameEndRolls,
                  this::setGameEndRolls,
                  this::getGameEndRolls,
                  this::resetGameEndRolls));
      case "annexed" ->
          Optional.of(
              MutableProperty.of(
                  this::setAnnexed, this::setAnnexed, this::getAnnexed, this::resetAnnexed));
      case "extraTechRolls" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setExtraTechRolls,
                  this::getExtraTechRolls,
                  () -> 0));
      case "sphereOfInfluence" ->
          Optional.of(
              MutableProperty.of(
                  this::setSphereOfInfluence,
                  this::setSphereOfInfluence,
                  this::getSphereOfInfluence,
                  this::resetSphereOfInfluence));
      case "sphereIncomeIncrease" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setSphereIncomeIncrease,
                  this::getSphereIncomeIncrease,
                  this::resetSphereIncomeIncrease));
      case "sphereZonesTaken" ->
          Optional.of(
              MutableProperty.of(
                  this::setSphereZonesTaken,
                  this::setSphereZonesTaken,
                  this::getSphereZonesTaken,
                  this::resetSphereZonesTaken));
      case "controlOverride" ->
          Optional.of(
              MutableProperty.of(
                  this::setControlOverride,
                  this::setControlOverride,
                  this::getControlOverride,
                  this::resetControlOverride));
      case "alignsWith" ->
          Optional.of(
              MutableProperty.of(
                  this::setAlignsWith,
                  this::setAlignsWith,
                  this::getAlignsWith,
                  this::resetAlignsWith));
      case "alignmentPhases" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setAlignmentPhases,
                  this::getAlignmentPhases,
                  () -> 0));
      case "controlledBy" ->
          Optional.of(
              MutableProperty.of(
                  this::setControlledBy,
                  this::setControlledBy,
                  this::getControlledBy,
                  this::resetControlledBy));
      case "lendLease" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLease,
                  this::setLendLease,
                  this::getLendLease,
                  this::resetLendLease));
      case "lendLeaseMinimumIncome" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setLendLeaseMinimumIncome,
                  this::getLendLeaseMinimumIncome,
                  () -> 0));
      case "lendLeaseRangeBonus" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLeaseRangeBonus,
                  this::setLendLeaseRangeBonus,
                  this::getLendLeaseRangeBonus,
                  this::resetLendLeaseRangeBonus));
      case "civilWarWith" ->
          Optional.of(
              MutableProperty.of(
                  this::setCivilWarWith,
                  this::setCivilWarWith,
                  this::getCivilWarWith,
                  this::resetCivilWarWith));
      case "lendLeaseDeclared" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLeaseDeclared,
                  this::setLendLeaseDeclared,
                  this::getLendLeaseDeclared,
                  this::resetLendLeaseDeclared));
      case "lendLeaseInterdictionAttempts" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLeaseInterdictionAttempts,
                  this::setLendLeaseInterdictionAttempts,
                  this::getLendLeaseInterdictionAttempts,
                  this::resetLendLeaseInterdictionAttempts));
      case "lendLeaseToEnemiesOf" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLeaseToEnemiesOf,
                  this::setLendLeaseToEnemiesOf,
                  this::getLendLeaseToEnemiesOf,
                  this::resetLendLeaseToEnemiesOf));
      case "lendLeaseInterdictions" ->
          Optional.of(
              MutableProperty.of(
                  this::setLendLeaseInterdictions,
                  this::setLendLeaseInterdictions,
                  this::getLendLeaseInterdictions,
                  this::resetLendLeaseInterdictions));
      case "diplomacyTarget" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setDiplomacyTarget,
                  this::isDiplomacyTarget,
                  () -> false));
      case "diplomacy" ->
          Optional.of(
              MutableProperty.of(
                  this::setDiplomacy,
                  this::setDiplomacy,
                  this::getDiplomacy,
                  this::resetDiplomacy));
      case "diplomacyRolled" ->
          Optional.of(
              MutableProperty.of(
                  this::setDiplomacyRolled,
                  this::setDiplomacyRolled,
                  this::getDiplomacyRolled,
                  this::resetDiplomacyRolled));
      case "convoyLosses" ->
          Optional.of(
              MutableProperty.of(
                  this::setConvoyLosses,
                  this::setConvoyLosses,
                  this::getConvoyLosses,
                  this::resetConvoyLosses));
      case "convoyLine" ->
          Optional.of(
              MutableProperty.of(
                  this::setConvoyLines,
                  this::setConvoyLines,
                  this::getConvoyLines,
                  this::resetConvoyLines));
      case "homeCountry" ->
          Optional.of(
              MutableProperty.of(
                  this::setHomeCountry,
                  this::setHomeCountry,
                  this::getHomeCountry,
                  this::resetHomeCountry));
      default -> Optional.empty();
    };
  }
}
