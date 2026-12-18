package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.ICondition;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.ui.ObjectiveDummyDelegateBridge;
import games.strategy.triplea.util.TuvCostsCalculator;
import games.strategy.triplea.util.TuvUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The AI's war plans (PoliticalActionAttachment aiWarPlan, e.g. Global War 1936's
 * data/rules/war_plans.toml): a player with a plan goes to war only as its plan says, each war
 * within a window around its round.
 *
 * <ul>
 *   <li>Before the earliest round: no war. From it until the plan's round: only when clearly
 *       stronger. From the plan's round until the latest: when not outmatched. From the latest:
 *       unless badly outmatched. A plan without strength goes to war from its earliest round.
 *   <li>The plan's aiWarPlanAfter condition must hold first, until its orFrom round (0: always).
 *   <li>Strength, for a war in the politics step: the value of the player's units within {@link
 *       #REACH} territories of the enemies' territories against the value of the enemies' units
 *       within that of the player's own. For a war by combat move, the estimate of the attack
 *       ({@link #neededEstimate}).
 *   <li>Neutral nations the plan does not list: from round {@link #UNPLANNED_FROM} only.
 * </ul>
 */
public final class ProWarPlans {
  static final int REACH = 2;
  static final double CLEARLY_STRONGER = 1.5;
  static final double NOT_OUTMATCHED = .8;
  static final double BADLY_OUTMATCHED = .5;

  /**
   * The estimate a war by combat move needs from its plan's round: as strong as the defenders. A
   * war that waits for more lets the defender build up behind the border (Germany's war on the Low
   * Countries waited until rounds 11 to 13, too late for Blitzkrieg against France).
   */
  static final double EVEN = 50;

  /** How many rounds before a planned war's window the AI starts gathering on its targets. */
  static final int GATHER_ROUNDS = 2;

  /** The first round in which a planned player may attack a neutral its plan does not list. */
  public static final int UNPLANNED_FROM = 13;

  private ProWarPlans() {}

  /** A war of a plan. */
  public record Plan(
      int round, int earliest, int latest, int orFrom, boolean strength, @Nullable String after) {}

  /** The plan for {@code action}, if it has one. */
  public static Optional<Plan> of(final PoliticalActionAttachment action) {
    final String value = action.getAiWarPlan();
    if (value == null) {
      return Optional.empty();
    }
    final String[] s = value.split(":");
    return Optional.of(
        new Plan(
            Integer.parseInt(s[0]),
            Integer.parseInt(s[1]),
            Integer.parseInt(s[2]),
            Integer.parseInt(s[3]),
            Boolean.parseBoolean(s[4]),
            action.getAiWarPlanAfter()));
  }

  /** Whether {@code player} has a war plan: then it goes to war only as the plan says. */
  public static boolean hasPlan(final GamePlayer player) {
    return PoliticalActionAttachment.getPoliticalActionAttachments(player).stream()
        .anyMatch(a -> a.getAiWarPlan() != null);
  }

  /** Whether the plan's conditions hold in {@code round}. */
  static boolean afterHolds(
      final GameData data, final GamePlayer player, final Plan plan, final int round) {
    if (plan.after() == null || (plan.orFrom() > 0 && round >= plan.orFrom())) {
      return true;
    }
    if (!(player.getAttachment(plan.after()) instanceof RulesAttachment condition)) {
      return false;
    }
    final Map<ICondition, Boolean> tested =
        RulesAttachment.testAllConditionsRecursive(
            RulesAttachment.getAllConditionsRecursive(new HashSet<>(Set.of(condition)), null),
            null,
            new ObjectiveDummyDelegateBridge(data));
    return condition.isSatisfied(tested);
  }

  /**
   * The least strength ratio with which the plan's war is due now; empty when it is not due (too
   * early, or waiting for its conditions). 0 for a plan without strength.
   */
  static Optional<Double> neededRatio(
      final GameData data, final GamePlayer player, final Plan plan) {
    final int round = data.getSequence().getRound();
    if (round < plan.earliest() || !afterHolds(data, player, plan, round)) {
      return Optional.empty();
    }
    if (!plan.strength()) {
      return Optional.of(0.0);
    }
    if (round < plan.round()) {
      return Optional.of(CLEARLY_STRONGER);
    }
    return Optional.of(round < plan.latest() ? NOT_OUTMATCHED : BADLY_OUTMATCHED);
  }

  /**
   * The least estimate (ProBattleUtils.estimateStrengthDifference, 50 even) an attack that opens a
   * planned war by combat move needs now; empty when the war is not due. Before the plan's round 90
   * (clearly stronger), from it {@link #EVEN}.
   */
  public static Optional<Double> neededEstimate(
      final GameData data, final GamePlayer player, final PoliticalActionAttachment action) {
    return of(action)
        .flatMap(plan -> neededRatio(data, player, plan))
        .map(ratio -> ratio >= CLEARLY_STRONGER ? 90.0 : EVEN);
  }

  /** Whether {@code action}, a war in the politics step, is due by {@code player}'s plan. */
  public static boolean due(
      final GameData data, final GamePlayer player, final PoliticalActionAttachment action) {
    return of(action)
        .flatMap(plan -> neededRatio(data, player, plan))
        .map(
            needed ->
                needed <= 0 || strength(data, player, enemies(data, player, action)) >= needed)
        .orElse(false);
  }

  /**
   * Whether a war {@code player} plans on {@code other} is due (ignoring the treaty that stands in
   * its way): a war in the politics step by {@link #due}, one by combat move once its window and
   * conditions allow.
   */
  public static boolean wantsWarWith(
      final GameData data, final GamePlayer player, final GamePlayer other) {
    return PoliticalActionAttachment.getPoliticalActionAttachments(player).stream()
        .filter(a -> a.getAiWarPlan() != null)
        .filter(a -> enemies(data, player, a).contains(other))
        .anyMatch(
            a ->
                a.isByCombatMove()
                    ? neededEstimate(data, player, a).isPresent()
                    : due(data, player, a));
  }

  /**
   * Whether a war {@code player} plans on {@code other} may come within {@code rounds} rounds: its
   * window opens by then and its conditions hold now (or its or-from round comes by then), whatever
   * the strength.
   */
  public static boolean warSoon(
      final GameData data, final GamePlayer player, final GamePlayer other, final int rounds) {
    final int round = data.getSequence().getRound() + rounds;
    return PoliticalActionAttachment.getPoliticalActionAttachments(player).stream()
        .filter(a -> a.getAiWarPlan() != null)
        .filter(a -> enemies(data, player, a).contains(other))
        .anyMatch(
            a ->
                of(a)
                    .map(p -> round >= p.earliest() && afterHolds(data, player, p, round))
                    .orElse(false));
  }

  /**
   * Whether {@code other}, which an AI plays by a war plan, stays at peace with {@code player} for
   * the next {@code rounds} rounds by both nations' plans: they are not at war, and no war between
   * them comes within that by either's plan (whatever the strength). Then {@code player}'s AI
   * neither defends against it nor values its land as an enemy's (milestone 8 step 6: Germany kept
   * its army at home against the USSR's). A person, or a nation without a plan, may go to war at
   * any time.
   */
  public static boolean peaceHolds(
      final GameData data, final GamePlayer player, final GamePlayer other, final int rounds) {
    return !player.isAtWar(other)
        && hasPlan(other)
        && !ProUtils.isHuman(other)
        && !warSoon(data, other, player, rounds)
        && !warSoon(data, player, other, rounds);
  }

  /**
   * The targets (aiWarPlanTargets) of {@code player}'s planned wars that are on (it is at war with
   * a nation the declaration is on) or due by window and conditions, whatever the strength.
   */
  public static Set<Territory> targets(final GameData data, final GamePlayer player) {
    final Set<Territory> out = new HashSet<>();
    for (final PoliticalActionAttachment a :
        PoliticalActionAttachment.getPoliticalActionAttachments(player)) {
      if (a.getAiWarPlanTargets() == null || a.getAiWarPlan() == null) {
        continue;
      }
      if (isOn(player, a) || of(a).flatMap(plan -> neededRatio(data, player, plan)).isPresent()) {
        out.addAll(targetsOf(data, a));
      }
    }
    return out;
  }

  /**
   * The land targets of {@code player}'s planned wars that are not on yet but near, where it
   * gathers its land units before the war: from {@link #GATHER_ROUNDS} rounds before the plan's
   * window opens, once its conditions hold (or that many rounds before its orFrom round).
   */
  public static Set<Territory> gatherTargets(final GameData data, final GamePlayer player) {
    final int round = data.getSequence().getRound();
    final Set<Territory> out = new HashSet<>();
    for (final PoliticalActionAttachment a :
        PoliticalActionAttachment.getPoliticalActionAttachments(player)) {
      if (a.getAiWarPlanTargets() == null || isOn(player, a)) {
        continue;
      }
      final Optional<Plan> plan = of(a);
      if (plan.isPresent()
          && round >= plan.get().earliest() - GATHER_ROUNDS
          && afterHolds(data, player, plan.get(), round + GATHER_ROUNDS)) {
        targetsOf(data, a).stream()
            .filter(t -> !t.isWater() && !t.isOwnedBy(player) && !player.isAllied(t.getOwner()))
            .forEach(out::add);
      }
    }
    return out;
  }

  /** Whether {@code player} is at war with a nation {@code action} declares war on. */
  private static boolean isOn(final GamePlayer player, final PoliticalActionAttachment action) {
    return action.getRelationshipChanges().stream()
        .anyMatch(
            c ->
                (c.player1.equals(player) && player.isAtWar(c.player2))
                    || (c.player2.equals(player) && player.isAtWar(c.player1)));
  }

  private static List<Territory> targetsOf(
      final GameData data, final PoliticalActionAttachment action) {
    final List<Territory> out = new ArrayList<>();
    if (action.getAiWarPlanTargets() == null) {
      return out;
    }
    for (final String name : action.getAiWarPlanTargets().split(":")) {
      final Territory t = data.getMap().getTerritoryOrNull(name);
      if (t != null) {
        out.add(t);
      }
    }
    return out;
  }

  /** The players {@code action} would put {@code player} at war with. */
  public static List<GamePlayer> enemies(
      final GameData data, final GamePlayer player, final PoliticalActionAttachment action) {
    final List<GamePlayer> out = new ArrayList<>();
    for (final PoliticalActionAttachment.RelationshipChange c : action.getRelationshipChanges()) {
      final RelationshipType old =
          data.getRelationshipTracker().getRelationshipType(c.player1, c.player2);
      if (Matches.relationshipTypeIsAtWar().test(c.relationshipType)
          && !Matches.relationshipTypeIsAtWar().test(old)) {
        if (c.player1.equals(player) && !out.contains(c.player2)) {
          out.add(c.player2);
        } else if (c.player2.equals(player) && !out.contains(c.player1)) {
          out.add(c.player1);
        }
      }
    }
    return out;
  }

  /**
   * The value of {@code player}'s units near {@code enemies}' territories against the value of
   * theirs near its own (see the class description).
   */
  static double strength(
      final GameData data, final GamePlayer player, final List<GamePlayer> enemies) {
    if (enemies.isEmpty()) {
      return Double.MAX_VALUE;
    }
    final TuvCostsCalculator costs = new TuvCostsCalculator();
    final Set<Territory> nearEnemies = near(data, enemies);
    final Set<Territory> nearOwn = near(data, List.of(player));
    final int own =
        TuvUtils.getTuv(units(nearEnemies, List.of(player)), costs.getCostsForTuv(player));
    int theirs = 0;
    for (final GamePlayer e : enemies) {
      theirs += TuvUtils.getTuv(units(nearOwn, List.of(e)), costs.getCostsForTuv(e));
    }
    return own / Math.max(1.0, theirs);
  }

  private static List<Unit> units(final Set<Territory> where, final List<GamePlayer> owners) {
    final List<Unit> out = new ArrayList<>();
    for (final Territory t : where) {
      out.addAll(
          t.getMatches(Matches.unitIsOwnedByAnyOf(owners).and(Matches.unitIsNotInfrastructure())));
    }
    return out;
  }

  /** The territories within {@link #REACH} of a land territory {@code owners} own. */
  private static Set<Territory> near(final GameData data, final List<GamePlayer> owners) {
    Set<Territory> frontier = new HashSet<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isWater() && owners.contains(t.getOwner())) {
        frontier.add(t);
      }
    }
    final Set<Territory> seen = new HashSet<>(frontier);
    for (int i = 0; i < REACH; i++) {
      final Set<Territory> next = new HashSet<>();
      for (final Territory t : frontier) {
        for (final Territory n : data.getMap().getNeighbors(t)) {
          if (seen.add(n)) {
            next.add(n);
          }
        }
      }
      frontier = next;
    }
    return seen;
  }
}
