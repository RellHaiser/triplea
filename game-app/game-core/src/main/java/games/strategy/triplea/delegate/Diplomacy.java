package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Diplomacy (e.g. Global War 1936 rule 8.8), on with the properties "Diplomacy Hit" (above 0) and
 * "Supply Paths": Major Powers (PlayerAttachment majorPower) develop relationships, in stages, with
 * neutral players (PlayerAttachment diplomacyTarget, in no alliance).
 *
 * <ul>
 *   <li>In its purchase step ({@link #roll}), a Major Power at war with another Major Power rolls
 *       one die for each of its undamaged units with UnitAttachment diplomacyRolls (Major
 *       Factories), each for a different neutral it is not at war with and has a Supply Path to the
 *       Home Country of, at most once a round for a neutral. A roll of "Diplomacy Hit" or less
 *       moves the relationship a stage up. It may have as many relationships as such units, damaged
 *       or not; it may recall diplomats (back to stage 0) first, and must when it has too many.
 *   <li>Benefits, with a Supply Path to the neutral's Home Country: from "Diplomacy Supply Stage",
 *       the Major Power's Supply Paths pass through the neutral's land zones and use its naval
 *       facilities ({@link #supplies}); from "Diplomacy Income Stage", it collects "Diplomacy
 *       Income" each turn ({@link #income}).
 *   <li>A Major Power at war with a neutral has no relationship with it (its diplomats are
 *       recalled).
 *   <li>Anti-diplomacy (TechAbilityAttachment antiDiplomacyRolls): rolls a turn, each against one
 *       relationship of another Major Power, which drops to stage 0 on a hit.
 * </ul>
 */
@UtilityClass
public final class Diplomacy {

  /** A player's diplomacy for its turn: diplomats recalled, neutrals rolled for, anti-diplomacy. */
  public record Orders(
      List<GamePlayer> recalls,
      List<GamePlayer> targets,
      @Nullable GamePlayer antiMajor,
      @Nullable GamePlayer antiNeutral)
      implements Serializable {
    @Serial private static final long serialVersionUID = 1L;

    public static Orders none() {
      return new Orders(List.of(), List.of(), null, null);
    }

    public boolean isEmpty() {
      return recalls.isEmpty() && targets.isEmpty() && antiMajor == null;
    }
  }

  /** Another Major Power's relationship an anti-diplomacy roll may be made against. */
  public record AntiTarget(GamePlayer major, GamePlayer neutral, int stage) {}

  public static boolean inUse(final GameState data) {
    return Properties.getDiplomacyHit(data.getProperties()) > 0 && SupplyPaths.inUse(data);
  }

  /** The highest stage. */
  public static int maxStage(final GameState data) {
    return Math.max(
        Properties.getDiplomacySupplyStage(data.getProperties()),
        Properties.getDiplomacyIncomeStage(data.getProperties()));
  }

  /** Whether {@code neutral} is a neutral {@code player} may have a relationship with now. */
  public static boolean isNeutralTo(
      final GameState data, final GamePlayer neutral, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(neutral);
    return pa != null
        && pa.isDiplomacyTarget()
        && !neutral.equals(player)
        // in no alliance: TripleA then names the player's own as its alliance
        && data.getAllianceTracker().getAlliancesPlayerIsIn(neutral).stream()
            .allMatch(a -> a.equals(neutral.getName()))
        && !data.getRelationshipTracker().isAtWar(neutral, player);
  }

  /** {@code player}'s relationship stage with {@code neutral}; 0 if none, or no longer neutral. */
  public static int stage(final GameState data, final GamePlayer player, final GamePlayer neutral) {
    if (!inUse(data) || !isNeutralTo(data, neutral, player)) {
      return 0;
    }
    return recorded(data, player).getInt(neutral);
  }

  /** {@code player}'s relationships, by neutral, as recorded (ignoring wars since). */
  private static IntegerMap<GamePlayer> recorded(final GameState data, final GamePlayer player) {
    final IntegerMap<GamePlayer> out = new IntegerMap<>();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null) {
      return out;
    }
    for (final String entry : pa.getDiplomacy()) {
      final String[] parts = entry.split(":", 2);
      final GamePlayer neutral = data.getPlayerList().getPlayerId(parts[0]);
      if (neutral != null) {
        out.put(neutral, Integer.parseInt(parts[1]));
      }
    }
    return out;
  }

  /** {@code player}'s relationships now (stage 1 or more), by neutral. */
  public static Map<GamePlayer, Integer> relationships(
      final GameState data, final GamePlayer player) {
    final Map<GamePlayer, Integer> out = new LinkedHashMap<>();
    if (!inUse(data)) {
      return out;
    }
    for (final GamePlayer neutral : recorded(data, player).keySet()) {
      final int stage = stage(data, player, neutral);
      if (stage > 0) {
        out.put(neutral, stage);
      }
    }
    return out;
  }

  /** How many relationships {@code player} may have: its units with diplomacyRolls. */
  public static int capacity(final GameState data, final GamePlayer player) {
    return sources(data, player, false);
  }

  /** How many diplomacy rolls {@code player} has: its undamaged units with diplomacyRolls. */
  public static int rolls(final GameState data, final GamePlayer player) {
    return sources(data, player, true);
  }

  private static int sources(
      final GameState data, final GamePlayer player, final boolean undamaged) {
    int n = 0;
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (u.isOwnedBy(player) && (!undamaged || u.getUnitDamage() == 0)) {
          n += u.getUnitAttachment().getDiplomacyRolls();
        }
      }
    }
    return n;
  }

  /** Whether {@code player} may make diplomacy rolls: a Major Power at war with another. */
  public static boolean mayRoll(final GameState data, final GamePlayer player) {
    if (!inUse(data) || !isMajorPower(player)) {
      return false;
    }
    return data.getPlayerList().getPlayers().stream()
        .anyMatch(
            q ->
                !q.equals(player)
                    && isMajorPower(q)
                    && data.getRelationshipTracker().isAtWar(player, q));
  }

  /**
   * The neutrals {@code player} may roll for now: not yet at the last stage, not rolled for this
   * round, with a Supply Path to their Home Country. Ignores how many rolls and relationships it
   * has left.
   */
  public static List<GamePlayer> targets(final GameData data, final GamePlayer player) {
    final List<GamePlayer> out = new ArrayList<>();
    if (!mayRoll(data, player)) {
      return out;
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final int round = data.getSequence().getRound();
    for (final GamePlayer neutral : data.getPlayerList().getPlayers()) {
      if (isNeutralTo(data, neutral, player)
          && stage(data, player, neutral) < maxStage(data)
          && !pa.getDiplomacyRolled().contains(round + ":" + neutral.getName())
          && supplied(data, player, neutral)) {
        out.add(neutral);
      }
    }
    return out;
  }

  /** Whether {@code player} has a Supply Path to {@code neutral}'s Home Country. */
  public static boolean supplied(
      final GameData data, final GamePlayer player, final GamePlayer neutral) {
    return SupplyPaths.lendLeaseRoute(data, player, neutral, false, 0, t -> 0, (a, b) -> 0)
        .isPresent();
  }

  /** The other Major Powers' relationships {@code player} may make anti-diplomacy rolls against. */
  public static List<AntiTarget> antiTargets(final GameData data, final GamePlayer player) {
    final List<AntiTarget> out = new ArrayList<>();
    if (!inUse(data) || antiRollsLeft(data, player) == 0) {
      return out;
    }
    for (final GamePlayer major : data.getPlayerList().getPlayers()) {
      if (!major.equals(player) && isMajorPower(major)) {
        relationships(data, major)
            .forEach((neutral, stage) -> out.add(new AntiTarget(major, neutral, stage)));
      }
    }
    return out;
  }

  private static int antiRollsLeft(final GameData data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null) {
      return 0;
    }
    final String mark = data.getSequence().getRound() + ":*";
    final long used = pa.getDiplomacyRolled().stream().filter(mark::equals).count();
    return (int) Math.max(0, data.getTechTracker().getAntiDiplomacyRolls(player) - used);
  }

  /** How many diplomats {@code player} must recall: relationships beyond its capacity. */
  public static int mustRecall(final GameState data, final GamePlayer player) {
    return Math.max(0, relationships(data, player).size() - capacity(data, player));
  }

  /**
   * Makes {@code player}'s diplomacy for its turn: recalls, then rolls, then an anti-diplomacy
   * roll. An error, and nothing done, if the orders break a rule.
   */
  public static Optional<String> roll(
      final IDelegateBridge bridge, final GamePlayer player, final Orders orders) {
    final GameData data = bridge.getData();
    if (!inUse(data)) {
      return orders.isEmpty() ? Optional.empty() : Optional.of("No diplomacy in this game");
    }
    final Map<GamePlayer, Integer> now = relationships(data, player);
    final Set<GamePlayer> recalls = new HashSet<>(orders.recalls());
    if (recalls.size() != orders.recalls().size() || !now.keySet().containsAll(recalls)) {
      return Optional.of("Recall only diplomats " + player.getName() + " has");
    }
    final int kept = now.size() - recalls.size();
    final int capacity = capacity(data, player);
    if (kept > capacity) {
      return Optional.of(
          player.getName()
              + " has "
              + now.size()
              + " diplomatic relationships and "
              + capacity
              + " Major Factories: recall "
              + (kept - capacity));
    }
    if (!orders.targets().isEmpty()) {
      if (!mayRoll(data, player)) {
        return Optional.of(
            player.getName() + " makes diplomacy rolls once at war with a Major Power");
      }
      final Set<GamePlayer> targets = new HashSet<>(orders.targets());
      if (targets.size() != orders.targets().size()) {
        return Optional.of("One diplomacy roll for a nation a Calendar Turn");
      }
      if (!targets(data, player).containsAll(targets)) {
        return Optional.of(
            "Diplomacy rolls only for neutral nations with a Supply Path to their Home Country,"
                + " once a Calendar Turn");
      }
      if (targets.size() > rolls(data, player)) {
        return Optional.of(
            player.getName()
                + " has "
                + rolls(data, player)
                + " diplomacy rolls, one for each undamaged Major Factory");
      }
      final long fresh =
          targets.stream().filter(n -> recalls.contains(n) || !now.containsKey(n)).count();
      if (kept + fresh > capacity) {
        return Optional.of(
            player.getName()
                + " may have "
                + capacity
                + " diplomatic relationships, one for each Major Factory");
      }
    }
    if (orders.antiMajor() != null
        && antiTargets(data, player).stream()
            .noneMatch(
                a ->
                    a.major().equals(orders.antiMajor())
                        && a.neutral().equals(orders.antiNeutral()))) {
      return Optional.of("No anti-diplomacy roll against that");
    }

    final IntegerMap<GamePlayer> stages = new IntegerMap<>();
    now.forEach(stages::put);
    for (final GamePlayer n : orders.recalls()) {
      stages.removeKey(n);
      bridge
          .getHistoryWriter()
          .startEvent(player.getName() + " recalls its diplomats from " + n.getName());
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final List<String> rolled = new ArrayList<>(pa.getDiplomacyRolled());
    final int round = data.getSequence().getRound();
    final int hit = Properties.getDiplomacyHit(data.getProperties());
    if (!orders.targets().isEmpty()) {
      final int[] dice =
          bridge.getRandom(
              data.getDiceSides(),
              orders.targets().size(),
              player,
              DiceType.NONCOMBAT,
              player.getName() + " diplomacy rolls");
      for (int i = 0; i < dice.length; i++) {
        final GamePlayer n = orders.targets().get(i);
        final int die = dice[i] + 1;
        rolled.add(round + ":" + n.getName());
        if (die <= hit) {
          stages.put(n, stages.getInt(n) + 1);
          bridge
              .getHistoryWriter()
              .startEvent(
                  player.getName()
                      + " rolls "
                      + die
                      + " for diplomacy with "
                      + n.getName()
                      + ": stage "
                      + stages.getInt(n));
        } else {
          bridge
              .getHistoryWriter()
              .startEvent(
                  player.getName()
                      + " rolls "
                      + die
                      + " for diplomacy with "
                      + n.getName()
                      + ": no change (needs "
                      + hit
                      + " or less)");
        }
      }
    }
    final CompositeChange change = new CompositeChange();
    if (orders.antiMajor() != null) {
      final int die =
          bridge
                  .getRandom(
                      data.getDiceSides(),
                      1,
                      player,
                      DiceType.NONCOMBAT,
                      player.getName() + " anti-diplomacy roll")[0]
              + 1;
      rolled.add(round + ":*");
      final String against =
          orders.antiMajor().getName() + "'s diplomacy with " + orders.antiNeutral().getName();
      if (die <= hit) {
        final IntegerMap<GamePlayer> theirs = new IntegerMap<>();
        relationships(data, orders.antiMajor()).forEach(theirs::put);
        theirs.removeKey(orders.antiNeutral());
        change.add(record(orders.antiMajor(), theirs));
        bridge
            .getHistoryWriter()
            .startEvent(
                player.getName()
                    + " rolls "
                    + die
                    + " for anti-diplomacy: "
                    + against
                    + " drops to stage 0");
      } else {
        bridge
            .getHistoryWriter()
            .startEvent(
                player.getName() + " rolls " + die + " for anti-diplomacy against " + against);
      }
    }
    change.add(record(player, stages));
    change.add(ChangeFactory.attachmentPropertyChange(pa, rolled, "diplomacyRolled"));
    bridge.addChange(change);
    return Optional.empty();
  }

  /**
   * End of the purchase step: recalls diplomats {@code player} still must (fewest stages first),
   * and drops relationships that have ended.
   */
  public static void enforce(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    if (!inUse(data) || PlayerAttachment.get(player) == null) {
      return;
    }
    final Map<GamePlayer, Integer> now = relationships(data, player);
    final List<GamePlayer> recalls = new ArrayList<>();
    final int excess = mustRecall(data, player);
    now.entrySet().stream()
        .sorted(
            Map.Entry.<GamePlayer, Integer>comparingByValue()
                .thenComparing(e -> e.getKey().getName()))
        .limit(excess)
        .forEach(e -> recalls.add(e.getKey()));
    if (!recalls.isEmpty() || now.size() != PlayerAttachment.get(player).getDiplomacy().size()) {
      roll(bridge, player, new Orders(recalls, List.of(), null, null));
    }
  }

  private static CompositeChange record(final GamePlayer player, final IntegerMap<GamePlayer> map) {
    final List<String> entries = new ArrayList<>();
    map.keySet().stream()
        .sorted(Comparator.comparing(GamePlayer::getName))
        .filter(n -> map.getInt(n) > 0)
        .forEach(n -> entries.add(n.getName() + ":" + map.getInt(n)));
    return new CompositeChange(
        ChangeFactory.attachmentPropertyChange(PlayerAttachment.get(player), entries, "diplomacy"));
  }

  /**
   * Whether {@code player} traces Supply Paths through {@code owner}'s land zones and via its naval
   * facilities: its relationship with the neutral has reached "Diplomacy Supply Stage".
   */
  public static boolean supplies(
      final GameState data, final GamePlayer owner, final GamePlayer player) {
    if (!inUse(data)) {
      return false;
    }
    final int supplyStage = Properties.getDiplomacySupplyStage(data.getProperties());
    return supplyStage > 0 && stage(data, player, owner) >= supplyStage;
  }

  /**
   * The income {@code player}'s relationships give it this turn: "Diplomacy Income" for each at
   * "Diplomacy Income Stage" with a Supply Path to the neutral's Home Country.
   */
  public static int income(final GameData data, final GamePlayer player) {
    if (!inUse(data)) {
      return 0;
    }
    final int incomeStage = Properties.getDiplomacyIncomeStage(data.getProperties());
    if (incomeStage <= 0) {
      return 0;
    }
    int total = 0;
    for (final Map.Entry<GamePlayer, Integer> e : relationships(data, player).entrySet()) {
      if (e.getValue() >= incomeStage && supplied(data, player, e.getKey())) {
        total += Properties.getDiplomacyIncome(data.getProperties());
      }
    }
    return total;
  }

  private static boolean isMajorPower(final GamePlayer p) {
    final PlayerAttachment pa = PlayerAttachment.get(p);
    return pa != null && pa.isMajorPower();
  }
}
