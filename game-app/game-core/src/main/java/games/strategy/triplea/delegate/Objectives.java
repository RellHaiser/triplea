package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Strategic objectives (e.g. Global War 1936 rule 3.3): conditions a nation completes, each worth
 * victory points to its Alliance while completed and giving a bonus. On when a player has
 * PlayerAttachment objective entries: "key=value" fields joined by ";", lists by ":".
 *
 * <ul>
 *   <li>Every objective has a name, its points and a condition; "kept" points cannot be taken away
 *       once it has been completed ("keptAfter=liberated": only once the nation has been
 *       resurrected, {@link NationFall}). "by" names the nations whose possession counts (default
 *       the nation).
 *   <li>Conditions: possess (all of "zones", or "count" of them; "when=turnStart": as at the start
 *       of the nation's Player Turn; "untilEnemyPossesses": once completed, lost only when an Enemy
 *       Alliance possesses all of these), land_units (a land unit of the nation in each of "zones"
 *       at the end of its non-combat movement), civil_war ("winner" has won its civil war and is
 *       not Aligned with another Major Power; lost for good once an Enemy Alliance possesses
 *       "lostIfEnemyPossesses" after the war), at_war (a Major Power at war with a Major Power of
 *       "alliance"), evolved (an evolved Major Power, {@link Evolution}), possess_none ("player"
 *       possesses none of "zones"), fleet (undamaged "ships" weighted "unit*n" in the sea zones
 *       whose names start with "sea", and in port beside them, more than "moreThan" times or at
 *       least "atLeast" times those of "against"; "atWarWithMajorOf"), incomes (at war with a Major
 *       Power, and "incomes" together more than "moreThan" times "over"), technologies (all of
 *       "technologies" complete, {@link StagedTechnology}) and rail_link ("from" and "to" joined by
 *       railroad through land zones "by" possesses).
 *   <li>Conditions are checked at the start and end of every step ({@link #update}), so an
 *       objective counts as soon as the step in which it is met ends. The records: objectivesMet,
 *       objectivesKept, objectivesLost and objectivesRound.
 *   <li>Bonuses while completed: "naval" more Strategic Naval Movements ({@link StrategicNaval}),
 *       "rail" more Strategic Rail Movements in every region or in "railRegion" ({@link
 *       StrategicRail}); "placeEach" and "placeN": units and facilities to place ({@link
 *       ObjectivePlacements}); cheaper units, technology rolls and stages, purchased units placed
 *       at another nation's factories and Supply Paths by air ({@link ObjectiveBonuses}).
 * </ul>
 */
@UtilityClass
public final class Objectives {
  private static final Set<String> KEYS =
      Set.of(
          "name",
          "points",
          "condition",
          "kept",
          "keptAfter",
          "by",
          "zones",
          "count",
          "when",
          "untilEnemyPossesses",
          "winner",
          "lostIfEnemyPossesses",
          "alliance",
          "player",
          "sea",
          "ships",
          "against",
          "moreThan",
          "atLeast",
          "atWarWithMajorOf",
          "incomes",
          "over",
          "technologies",
          "from",
          "to",
          "naval",
          "rail",
          "railRegion",
          "placeEach",
          "cheaper",
          "cheaperRules",
          "techRolls",
          "techStages",
          "techFrom",
          "placeBought",
          "placeBoughtAt",
          "airPath",
          "airPathBases",
          "airPathBlockedBy",
          "ability",
          "atWarAlso");
  private static final Set<String> CONDITIONS =
      Set.of(
          "possess",
          "land_units",
          "civil_war",
          "at_war",
          "evolved",
          "possess_none",
          "fleet",
          "incomes",
          "technologies",
          "rail_link");

  /** One strategic objective of {@code nation}. */
  public record Objective(GamePlayer nation, Map<String, String> fields) {
    public String name() {
      return fields.get("name");
    }

    public String condition() {
      return fields.get("condition");
    }

    public int points() {
      return integer("points");
    }

    /**
     * Whether it is a special ability (chapter 15) played as an objective: no victory points, and
     * so worded (e.g. Global War 1936 rule 15.5, Call to Arms).
     */
    public boolean isAbility() {
      return "true".equals(fields.get("ability"));
    }

    /** "special ability" or "strategic objective", for messages. */
    public String what() {
      return isAbility() ? "special ability" : "strategic objective";
    }

    public int kept() {
      return integer("kept");
    }

    @Nullable
    String get(final String key) {
      return fields.get(key);
    }

    int integer(final String key) {
      final String value = fields.get(key);
      return value == null ? 0 : Integer.parseInt(value);
    }

    List<String> list(final String key) {
      final String value = fields.get(key);
      return value == null || value.isEmpty() ? List.of() : List.of(value.split(":"));
    }
  }

  /** Parses one PlayerAttachment objective entry. */
  public static Objective parse(final GamePlayer nation, final String value) {
    final Map<String, String> fields = new LinkedHashMap<>();
    for (final String part : value.split(";")) {
      final String[] kv = part.split("=", 2);
      if (kv.length != 2 || !(KEYS.contains(kv[0].trim()) || kv[0].trim().matches("place[0-9]+"))) {
        throw new IllegalStateException(
            "objective of " + nation.getName() + ": bad field " + part + " in " + value);
      }
      fields.put(kv[0].trim(), kv[1].trim());
    }
    if (fields.get("name") == null || !CONDITIONS.contains(fields.get("condition"))) {
      throw new IllegalStateException(
          "objective of " + nation.getName() + ": needs a name and a condition: " + value);
    }
    return new Objective(nation, fields);
  }

  /** {@code nation}'s strategic objectives. */
  public static List<Objective> of(final @Nullable GamePlayer nation) {
    final PlayerAttachment pa = attachment(nation);
    if (pa == null) {
      return List.of();
    }
    return pa.getObjective().stream().map(v -> parse(nation, v)).toList();
  }

  /** Every nation's strategic objectives. */
  public static List<Objective> all(final GameState data) {
    final List<Objective> out = new ArrayList<>();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      out.addAll(of(p));
    }
    return out;
  }

  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream()
        .map(Objectives::attachment)
        .anyMatch(pa -> pa != null && !pa.getObjective().isEmpty());
  }

  private static @Nullable PlayerAttachment attachment(final @Nullable GamePlayer player) {
    return player == null || player.isNull() ? null : PlayerAttachment.get(player);
  }

  /** Whether {@code o} is completed now. */
  public static boolean isMet(final Objective o) {
    final PlayerAttachment pa = attachment(o.nation());
    return pa != null && pa.getObjectivesMet().contains(o.name());
  }

  /** Whether {@code o} has been lost for good. */
  public static boolean isLost(final Objective o) {
    final PlayerAttachment pa = attachment(o.nation());
    return pa != null && pa.getObjectivesLost().contains(o.name());
  }

  /** The victory points {@code o} is worth now. */
  public static int points(final Objective o) {
    if (isLost(o)) {
      return 0;
    }
    if (isMet(o)) {
      return o.points();
    }
    final PlayerAttachment pa = attachment(o.nation());
    return pa != null && pa.getObjectivesKept().contains(o.name()) ? o.kept() : 0;
  }

  /** The victory points {@code player}'s strategic objectives are worth now. */
  public static int points(final GamePlayer player) {
    return of(player).stream().mapToInt(Objectives::points).sum();
  }

  /** How many more Strategic Naval Movements {@code player}'s completed objectives give. */
  public static int navalBonus(final GamePlayer player) {
    return of(player).stream()
        .filter(o -> isMet(o) && !isLost(o))
        .mapToInt(o -> o.integer("naval"))
        .sum();
  }

  /** How many more Strategic Rail Movements in {@code region} the completed objectives give. */
  public static int railBonus(final GamePlayer player, final String region) {
    return of(player).stream()
        .filter(o -> isMet(o) && !isLost(o))
        .filter(o -> o.get("railRegion") == null || region.equals(o.get("railRegion")))
        .mapToInt(o -> o.integer("rail"))
        .sum();
  }

  /**
   * Checks every objective at the start ({@code atEnd} false) or end of a step, and records those
   * completed, no longer completed, kept and lost.
   */
  public static void update(final IDelegateBridge bridge, final boolean atEnd) {
    final GameData data = bridge.getData();
    if (!inUse(data)) {
      return;
    }
    final GameStep step = data.getSequence().getStep();
    final GamePlayer current = step == null ? null : step.getPlayerId();
    final int round = data.getSequence().getRound();
    final CompositeChange change = new CompositeChange();
    for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
      final List<Objective> objectives = of(nation);
      if (objectives.isEmpty()) {
        continue;
      }
      final PlayerAttachment pa = PlayerAttachment.get(nation);
      final boolean turnStart =
          !atEnd && nation.equals(current) && pa.getObjectivesRound() != round;
      if (turnStart) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, round, "objectivesRound"));
      }
      final boolean endOfNonCombat =
          atEnd
              && nation.equals(current)
              && step.isNonCombat()
              && GameStepPropertiesHelper.isNonCombatMove(data, true);
      final List<String> met = new ArrayList<>(pa.getObjectivesMet());
      final List<String> kept = new ArrayList<>(pa.getObjectivesKept());
      final List<String> lost = new ArrayList<>(pa.getObjectivesLost());
      final List<String> placed = new ArrayList<>(pa.getObjectivesPlaced());
      for (final Objective o : objectives) {
        if (lost.contains(o.name())) {
          continue;
        }
        final boolean was = met.contains(o.name());
        if (lostForGood(data, o)) {
          lost.add(o.name());
          met.remove(o.name());
          bridge
              .getHistoryWriter()
              .startEvent(
                  nation.getName()
                      + " loses its strategic objective "
                      + o.name()
                      + " for good: an Enemy Alliance possesses "
                      + o.get("lostIfEnemyPossesses"));
          continue;
        }
        final boolean now = isMetNow(data, o, was, turnStart, endOfNonCombat);
        if (now != was) {
          if (now) {
            met.add(o.name());
          } else {
            met.remove(o.name());
          }
          bridge
              .getHistoryWriter()
              .startEvent(
                  o.isAbility()
                      ? nation.getName()
                          + (now ? " may use" : " may no longer use")
                          + " its special ability "
                          + o.name()
                      : nation.getName()
                          + (now ? " completes" : " no longer holds")
                          + " its strategic objective "
                          + o.name()
                          + " ("
                          + o.points()
                          + (o.points() == 1 ? " victory point)" : " victory points)"));
        }
        // a permanent bonus ({@link ObjectiveBonuses}: the air path) stays once completed
        final String permanent = ObjectiveBonuses.permanentRecord(o);
        if (now && permanent != null && !placed.contains(permanent)) {
          placed.add(permanent);
        }
        if (now && o.kept() > 0 && !kept.contains(o.name()) && keeps(o)) {
          kept.add(o.name());
          bridge
              .getHistoryWriter()
              .startEvent(
                  nation.getName()
                      + " keeps "
                      + o.kept()
                      + (o.kept() == 1 ? " victory point" : " victory points")
                      + " of its strategic objective "
                      + o.name()
                      + " for the rest of the game");
        }
      }
      if (!met.equals(pa.getObjectivesMet())) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, met, "objectivesMet"));
      }
      if (!kept.equals(pa.getObjectivesKept())) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, kept, "objectivesKept"));
      }
      if (!lost.equals(pa.getObjectivesLost())) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, lost, "objectivesLost"));
      }
      if (!placed.equals(pa.getObjectivesPlaced())) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, placed, "objectivesPlaced"));
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  /** Whether the kept points are secured now (France's only once Paris has been liberated). */
  private static boolean keeps(final Objective o) {
    if (!"liberated".equals(o.get("keptAfter"))) {
      return true;
    }
    final PlayerAttachment pa = attachment(o.nation());
    return pa != null && pa.getFallenRound() > 0 && !pa.isSurrendered();
  }

  private static boolean isMetNow(
      final GameData data,
      final Objective o,
      final boolean was,
      final boolean turnStart,
      final boolean endOfNonCombat) {
    final GamePlayer nation = o.nation();
    return switch (o.condition()) {
      case "possess" -> {
        if ("turnStart".equals(o.get("when")) && !turnStart) {
          yield was;
        }
        if (was && !o.list("untilEnemyPossesses").isEmpty()) {
          yield !enemyPossessesAll(data, nation, o.list("untilEnemyPossesses"));
        }
        final int count = o.integer("count");
        final List<Territory> zones = zones(data, o.list("zones"));
        final Set<GamePlayer> by = holders(data, o);
        final long held = zones.stream().filter(t -> by.contains(t.getOwner())).count();
        yield held >= (count > 0 ? count : zones.size());
      }
      case "land_units" ->
          endOfNonCombat
              ? zones(data, o.list("zones")).stream()
                  .allMatch(
                      t -> t.anyUnitsMatch(Matches.unitIsOwnedBy(nation).and(Matches.unitIsLand())))
              : was;
      case "civil_war" -> {
        final GamePlayer winner = player(data, o.get("winner"));
        yield winner != null
            && CivilWar.won(winner)
            && data.getPlayerList().getPlayers().stream()
                .filter(p -> !p.equals(nation) && !p.equals(winner) && isMajorPower(p))
                .noneMatch(p -> isAligned(data, winner, p));
      }
      case "at_war" ->
          isMajorPower(nation)
              && (atWarWithMajorOf(data, nation, o.get("alliance"))
                  || players(data, o.list("atWarAlso")).stream()
                      .anyMatch(p -> atWarWithMajorOf(data, p, o.get("alliance"))));
      case "evolved" -> {
        final PlayerAttachment pa = attachment(nation);
        yield pa != null && pa.getEvolvesAt() > 0 && pa.isMajorPower();
      }
      case "possess_none" -> {
        final GamePlayer player = player(data, o.get("player"));
        yield player == null
            || zones(data, o.list("zones")).stream().noneMatch(t -> t.isOwnedBy(player));
      }
      case "fleet" -> fleet(data, o);
      case "incomes" -> incomes(data, o);
      case "technologies" -> {
        final Set<String> complete = new HashSet<>();
        for (final StagedTechnology.Option t : StagedTechnology.options(data, nation)) {
          if (t.isComplete()) {
            complete.add(t.getName());
          }
        }
        yield complete.containsAll(o.list("technologies"));
      }
      case "rail_link" -> railLink(data, o);
      default -> false;
    };
  }

  private static boolean lostForGood(final GameState data, final Objective o) {
    final String zone = o.get("lostIfEnemyPossesses");
    final GamePlayer winner = player(data, o.get("winner"));
    if (zone == null || winner == null || !CivilWar.over(data, winner)) {
      return false;
    }
    final Territory t = data.getMap().getTerritoryOrNull(zone);
    return t != null && isEnemyAlliance(data, o.nation(), t.getOwner());
  }

  /** Whether {@code other} is in an Alliance and shares none with {@code nation}. */
  private static boolean isEnemyAlliance(
      final GameState data, final GamePlayer nation, final @Nullable GamePlayer other) {
    if (other == null || other.isNull()) {
      return false;
    }
    final Collection<String> theirs = data.getAllianceTracker().getAlliancesPlayerIsIn(other);
    final Collection<String> ours = data.getAllianceTracker().getAlliancesPlayerIsIn(nation);
    return !theirs.isEmpty() && theirs.stream().noneMatch(ours::contains);
  }

  private static boolean enemyPossessesAll(
      final GameState data, final GamePlayer nation, final List<String> names) {
    final List<Territory> zones = zones(data, names);
    return !zones.isEmpty()
        && zones.stream().allMatch(t -> isEnemyAlliance(data, nation, t.getOwner()));
  }

  /** Whether {@code nation} is Aligned with {@code major} (rule 4.6). */
  private static boolean isAligned(
      final GameState data, final GamePlayer nation, final GamePlayer major) {
    return data.getRelationshipTracker()
        .getRelationshipType(nation, major)
        .equals(Alignment.alliedType(data));
  }

  private static boolean isMajorPower(final GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    return pa != null && pa.isMajorPower() && !Alignment.hasSurrendered(player);
  }

  private static boolean atWarWithMajorOf(
      final GameState data, final GamePlayer nation, final @Nullable String alliance) {
    final Collection<GamePlayer> others =
        alliance == null
            ? data.getPlayerList().getPlayers()
            : data.getAllianceTracker().getPlayersInAlliance(alliance);
    return others.stream().anyMatch(p -> !p.equals(nation) && isMajorPower(p) && nation.isAtWar(p));
  }

  private static @Nullable GamePlayer player(final GameState data, final @Nullable String name) {
    return name == null ? null : data.getPlayerList().getPlayerId(name);
  }

  /** Players by name, or the members of an Alliance for "@Alliance". */
  private static Set<GamePlayer> players(final GameState data, final List<String> names) {
    final Set<GamePlayer> out = new LinkedHashSet<>();
    for (final String name : names) {
      if (name.startsWith("@")) {
        out.addAll(data.getAllianceTracker().getPlayersInAlliance(name.substring(1)));
      } else {
        final GamePlayer p = player(data, name);
        if (p != null) {
          out.add(p);
        }
      }
    }
    return out;
  }

  /** The nations whose possession counts for {@code o}: "by", or the nation. */
  static Set<GamePlayer> holders(final GameState data, final Objective o) {
    final List<String> by = o.list("by");
    return by.isEmpty() ? Set.of(o.nation()) : players(data, by);
  }

  /**
   * The land zones {@code o} asks its nation to possess (possess), occupy (land_units) or take from
   * another (possess_none), for the AI; empty for other conditions.
   */
  public static List<Territory> aimZones(final GameState data, final Objective o) {
    return switch (o.condition()) {
      case "possess", "land_units", "possess_none" -> zones(data, o.list("zones"));
      default -> List.of();
    };
  }

  /** How many of {@link #aimZones} {@code o} needs: its "count" for possess, else all. */
  public static int aimCount(final GameState data, final Objective o) {
    final int count = "possess".equals(o.condition()) ? o.integer("count") : 0;
    return count > 0 ? count : aimZones(data, o).size();
  }

  private static List<Territory> zones(final GameState data, final List<String> names) {
    final List<Territory> out = new ArrayList<>();
    for (final String name : names) {
      final Territory t = data.getMap().getTerritoryOrNull(name);
      if (t != null) {
        out.add(t);
      }
    }
    return out;
  }

  private static boolean fleet(final GameData data, final Objective o) {
    final String war = o.get("atWarWithMajorOf");
    if (war != null && !atWarWithMajorOf(data, o.nation(), war)) {
      return false;
    }
    final Map<String, Integer> weights = new LinkedHashMap<>();
    for (final String s : o.list("ships")) {
      final String[] parts = s.split("\\*");
      weights.put(parts[0], parts.length > 1 ? Integer.parseInt(parts[1]) : 1);
    }
    final String sea = o.get("sea") == null ? "" : o.get("sea");
    final int ours = ships(data, Set.of(o.nation()), weights, sea);
    final int theirs = ships(data, players(data, o.list("against")), weights, sea);
    final int moreThan = o.integer("moreThan");
    return moreThan > 0
        ? ours > moreThan * theirs
        : ours > 0 && ours >= o.integer("atLeast") * theirs;
  }

  /** The weighted count of undamaged ships of {@code owners} in the sea or in port beside it. */
  static int ships(
      final GameState data,
      final Set<GamePlayer> owners,
      final Map<String, Integer> weights,
      final String sea) {
    int total = 0;
    for (final Territory t : data.getMap().getTerritories()) {
      final boolean inSea = t.isWater() && t.getName().startsWith(sea);
      final boolean beside =
          !t.isWater()
              && data.getMap().getNeighbors(t).stream()
                  .anyMatch(n -> n.isWater() && n.getName().startsWith(sea));
      if (!inSea && !beside) {
        continue;
      }
      for (final Unit u : t.getUnits()) {
        final Integer weight = weights.get(u.getType().getName());
        if (weight != null
            && owners.contains(u.getOwner())
            && u.getHits() == 0
            && (inSea || InPort.isInPort(u))) {
          total += weight;
        }
      }
    }
    return total;
  }

  private static boolean incomes(final GameData data, final Objective o) {
    if (!atWarWithMajorOf(data, o.nation(), null)) {
      return false;
    }
    final int ours = players(data, o.list("incomes")).stream().mapToInt(p -> income(data, p)).sum();
    final int theirs = players(data, o.list("over")).stream().mapToInt(p -> income(data, p)).sum();
    return ours > o.integer("moreThan") * theirs;
  }

  /** Income with its bonuses: land zones (less any shortfall), diplomacy and Wartime Bonus. */
  static int income(final GameData data, final GamePlayer player) {
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    return AbstractEndTurnDelegate.findEstimatedIncome(player, data).getInt(pus);
  }

  private static boolean railLink(final GameState data, final Objective o) {
    final Territory from = data.getMap().getTerritoryOrNull(o.get("from"));
    final Territory to = data.getMap().getTerritoryOrNull(o.get("to"));
    final Set<GamePlayer> by = holders(data, o);
    if (from == null || to == null || !by.contains(from.getOwner())) {
      return false;
    }
    final Set<Territory> seen = new HashSet<>(List.of(from));
    final Deque<Territory> todo = new ArrayDeque<>(List.of(from));
    while (!todo.isEmpty()) {
      final Territory t = todo.pop();
      if (t.equals(to)) {
        return true;
      }
      final TerritoryAttachment ta = TerritoryAttachment.get(t).orElse(null);
      if (ta == null) {
        continue;
      }
      for (final Territory n : ta.getRailroads()) {
        if (!n.isWater() && by.contains(n.getOwner()) && seen.add(n)) {
          todo.add(n);
        }
      }
    }
    return false;
  }
}
