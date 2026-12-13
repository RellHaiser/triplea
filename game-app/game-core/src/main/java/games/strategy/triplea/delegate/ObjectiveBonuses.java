package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.ProductionFrontier;
import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.Objectives.Objective;
import games.strategy.triplea.delegate.data.RecruitmentOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Strategic objective bonuses other than placements and strategic moves (e.g. Global War 1936 rule
 * 3.3), each while the objective is completed:
 *
 * <ul>
 *   <li>"cheaper" n with "cheaperRules": the nation's production rules named there are swapped for
 *       their twins "&lt;rule&gt;_less&lt;n&gt;" at the start of its purchase step ({@link
 *       #syncCheaperRules}), and back once it is no longer completed (Kido Butai's Capital Ships
 *       for -1 IPP per stage).
 *   <li>"techRolls": more technology rolls each turn, whatever the income ({@link
 *       StagedTechnology#rolls}).
 *   <li>"techStages" n with "techFrom": once per game, n different technologies of techFrom up one
 *       stage, chosen by the nation ({@link Player#chooseObjectiveTechnology}) at the end of its
 *       place step. A technology that is complete or whose next stage may not be rolled for yet
 *       cannot be chosen; the stages that cannot be taken wait for a later turn. Recorded in
 *       objectivesPlaced as "name#tech:technology".
 *   <li>"placeBought" n with "placeBoughtAt": at the start of the nation's place step it may place
 *       n of its purchased land units or aircraft at a factory placeBoughtAt possesses in its Home
 *       Country (not under construction, able to produce), outside that factory's capacity.
 *   <li>"airPath" n with "airPathBases" and "airPathBlockedBy": the nation's Supply Paths also go
 *       by air ({@link #airHops}); permanent once completed (recorded in objectivesPlaced as
 *       "name#airPath").
 * </ul>
 */
@UtilityClass
public final class ObjectiveBonuses {

  private static boolean due(final Objective o) {
    return Objectives.isMet(o) && !Objectives.isLost(o);
  }

  // --- cheaper units ---------------------------------------------------------------------------

  /**
   * Start of {@code player}'s purchase step: its production frontier has the cheaper rules of its
   * completed objectives, and the full-price ones of the others.
   */
  public static void syncCheaperRules(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final ProductionFrontier frontier = player.getProductionFrontier();
    if (frontier == null) {
      return;
    }
    final CompositeChange change = new CompositeChange();
    final List<String> cheaper = new ArrayList<>();
    final List<String> full = new ArrayList<>();
    for (final Objective o : Objectives.of(player)) {
      final int n = o.integer("cheaper");
      if (n <= 0) {
        continue;
      }
      final boolean now = due(o);
      boolean swapped = false;
      for (final String name : o.list("cheaperRules")) {
        final ProductionRule rule = data.getProductionRuleList().getProductionRule(name);
        final ProductionRule twin =
            data.getProductionRuleList().getProductionRule(name + "_less" + n);
        if (rule == null || twin == null) {
          continue;
        }
        final ProductionRule out = now ? rule : twin;
        final ProductionRule in = now ? twin : rule;
        final List<ProductionRule> rules = frontier.getRules();
        if (rules.contains(out)) {
          change.add(ChangeFactory.removeProductionRule(out, frontier));
          if (!rules.contains(in)) {
            change.add(ChangeFactory.addProductionRule(in, frontier));
          }
          swapped = true;
        }
      }
      if (swapped) {
        (now ? cheaper : full).add(o.name() + " (" + n + " IPP)");
      }
    }
    if (change.isEmpty()) {
      return;
    }
    bridge.addChange(change);
    if (!cheaper.isEmpty()) {
      bridge
          .getHistoryWriter()
          .startEvent(
              player.getName()
                  + " builds for less per stage by its strategic objective "
                  + String.join(", ", cheaper));
    }
    if (!full.isEmpty()) {
      bridge
          .getHistoryWriter()
          .startEvent(
              player.getName()
                  + " builds at full price again: its strategic objective "
                  + String.join(", ", full)
                  + " is no longer completed");
    }
  }

  // --- technology ------------------------------------------------------------------------------

  /** How many more technology rolls {@code player}'s completed objectives give each turn. */
  public static int techRolls(final GamePlayer player) {
    return Objectives.of(player).stream()
        .filter(ObjectiveBonuses::due)
        .mapToInt(o -> o.integer("techRolls"))
        .sum();
  }

  /**
   * End of {@code player}'s place step: the technology stages of its completed objectives not yet
   * given, as far as they can be taken now.
   */
  public static void moveTechnologies(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || !StagedTechnology.inUse(data) || GameStepPropertiesHelper.isBid(data)) {
      return;
    }
    final List<String> placed = new ArrayList<>(pa.getObjectivesPlaced());
    for (final Objective o : Objectives.of(player)) {
      final int n = o.integer("techStages");
      if (n <= 0 || !due(o)) {
        continue;
      }
      final String prefix = o.name() + "#tech:";
      final List<String> given = new ArrayList<>();
      placed.stream()
          .filter(s -> s.startsWith(prefix))
          .forEach(s -> given.add(s.substring(prefix.length())));
      while (given.size() < n) {
        final List<StagedTechnology.Option> options =
            StagedTechnology.options(data, player).stream()
                .filter(t -> o.list("techFrom").contains(t.getName()))
                .filter(t -> !given.contains(t.getName()))
                .filter(t -> !t.isComplete() && t.available())
                .toList();
        if (options.isEmpty()) {
          break;
        }
        final List<String> names = options.stream().map(StagedTechnology.Option::getName).toList();
        final Player remote = bridge.getRemotePlayer(player);
        int pick =
            options.size() == 1 || remote == null
                ? 0
                : remote.chooseObjectiveTechnology(
                    player,
                    (o.isAbility() ? "Special ability " : "Strategic objective ")
                        + o.name()
                        + ": which technology does "
                        + player.getName()
                        + " move up one stage?",
                    names);
        if (pick < 0 || pick >= options.size()) {
          pick = 0;
        }
        final StagedTechnology.Option chosen = options.get(pick);
        bridge
            .getHistoryWriter()
            .startEvent(
                player.getName()
                    + " moves "
                    + chosen.getName()
                    + " up one stage from its "
                    + o.what()
                    + " "
                    + o.name()
                    + ": gains "
                    + chosen.next().getName());
        StagedTechnology.grant(bridge, player, chosen.next());
        given.add(chosen.getName());
        placed.add(prefix + chosen.getName());
      }
    }
    if (!placed.equals(pa.getObjectivesPlaced())) {
      bridge.addChange(
          ChangeFactory.attachmentPropertyChange(pa, new ArrayList<>(placed), "objectivesPlaced"));
    }
  }

  // --- purchased units placed at another nation's factories -------------------------------------

  /** Units in hand that may be placed at another nation's factory: land units and aircraft. */
  static Predicate<Unit> placedBought() {
    return u -> {
      final UnitAttachment ua = u.getUnitAttachment();
      return (Matches.unitIsLand().test(u) || Matches.unitIsAir().test(u))
          && !ua.isInfrastructure()
          && ua.getNextBuildStage() == null
          && ua.getBuildStageAdvance() == null
          && ua.getUpgradesTo() == null
          && !u.isLendLeased();
    };
  }

  /** The land zones of {@code at}'s Home Country where it possesses a factory that can produce. */
  static List<Territory> factoryZones(final GameState data, final GamePlayer at) {
    final PlayerAttachment pa = PlayerAttachment.get(at);
    if (pa == null) {
      return List.of();
    }
    final List<Territory> out = new ArrayList<>();
    for (final Territory t : pa.getHomeCountry()) {
      if (t.isWater() || !t.isOwnedBy(at)) {
        continue;
      }
      if (t.getUnitCollection()
          .anyMatch(
              u ->
                  u.isOwnedBy(at)
                      && u.getUnitAttachment().canProduceUnits()
                      && u.getUnitAttachment().getNextBuildStage() == null
                      && UnitUtils.getHowMuchCanUnitProduce(u, t, true, true) > 0)) {
        out.add(t);
      }
    }
    return out;
  }

  /**
   * Start of {@code player}'s place step: it may place purchased units at another nation's
   * factories, by its completed objectives.
   */
  public static void placeBought(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    if (GameStepPropertiesHelper.isBid(data)) {
      return;
    }
    for (final Objective o : Objectives.of(player)) {
      final int n = o.integer("placeBought");
      if (n <= 0 || !due(o) || o.get("placeBoughtAt") == null) {
        continue;
      }
      final GamePlayer at = data.getPlayerList().getPlayerId(o.get("placeBoughtAt"));
      if (at == null) {
        continue;
      }
      final List<Territory> zones = factoryZones(data, at);
      if (zones.isEmpty()) {
        continue;
      }
      for (int i = 0; i < n; i++) {
        final Set<UnitType> types = new LinkedHashSet<>();
        player.getUnitCollection().getMatches(placedBought()).forEach(u -> types.add(u.getType()));
        if (types.isEmpty()) {
          break;
        }
        final List<RecruitmentOption> options =
            types.stream().map(t -> RecruitmentOption.units(t, 1, zones)).toList();
        final Player remote = bridge.getRemotePlayer(player);
        final @Nullable RecruitmentOption answer =
            remote == null
                ? null
                : remote.chooseObjectivePlacement(
                    player,
                    "Strategic objective "
                        + o.name()
                        + ": place one of "
                        + player.getName()
                        + "'s purchased units at a factory in "
                        + at.getName()
                        + "'s Home Country?",
                    options);
        final RecruitmentOption option =
            options.stream().filter(x -> x.sameChoiceAs(answer)).findFirst().orElse(null);
        if (answer == null || option == null) {
          break;
        }
        final Territory where =
            !answer.getZones().isEmpty() && zones.contains(answer.getZones().get(0))
                ? answer.getZones().get(0)
                : zones.get(0);
        final Unit unit =
            player
                .getUnitCollection()
                .getMatches(placedBought().and(u -> u.getType().equals(option.getUnitType())))
                .get(0);
        final CompositeChange change = new CompositeChange();
        change.add(ChangeFactory.removeUnits(player, List.of(unit)));
        change.add(ChangeFactory.addUnits(where, List.of(unit)));
        bridge
            .getHistoryWriter()
            .startEvent(
                player.getName()
                    + " places 1 "
                    + unit.getType().getName()
                    + " in "
                    + where.getName()
                    + ", at a factory of "
                    + at.getName()
                    + ", from its strategic objective "
                    + o.name(),
                List.of(unit));
        bridge.addChange(change);
      }
    }
  }

  // --- Supply Paths by air ---------------------------------------------------------------------

  /** A player's Supply Paths by air: how far, from and to which bases, blocked by what. */
  record AirPath(int range, Set<String> bases, Set<String> blockedBy) {}

  /** {@code player}'s Supply Paths by air, null without. */
  static @Nullable AirPath airPath(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null) {
      return null;
    }
    int range = 0;
    final Set<String> bases = new LinkedHashSet<>();
    final Set<String> blockedBy = new LinkedHashSet<>();
    for (final Objective o : Objectives.of(player)) {
      final int n = o.integer("airPath");
      if (n <= 0 || !(due(o) || pa.getObjectivesPlaced().contains(o.name() + "#airPath"))) {
        continue;
      }
      range = Math.max(range, n);
      bases.addAll(o.list("airPathBases"));
      blockedBy.addAll(o.list("airPathBlockedBy"));
    }
    return range <= 0 ? null : new AirPath(range, bases, blockedBy);
  }

  /** The record that makes the air path of {@code o} permanent, or null if it has none. */
  static @Nullable String permanentRecord(final Objective o) {
    return o.integer("airPath") > 0 ? o.name() + "#airPath" : null;
  }

  /**
   * {@code land} and the land zones Supply Paths reach from it by air: from a usable base (in a
   * zone reached, of the player or an ally, undamaged) to another in a land zone that is {@code
   * held}, at most the range away; every zone on the way, both ends included, free of the blocking
   * units of players at war with the player, and no land zone on the way neutral to it (neither its
   * own, an ally's, a Controlled nation's nor an Enemy's). From where it lands the path goes on by
   * land ({@code byLand}); the hops may chain.
   */
  static Set<Territory> airHops(
      final GameData data,
      final GamePlayer player,
      final Set<Territory> land,
      final Predicate<Territory> held,
      final Function<Territory, Set<Territory>> byLand) {
    final AirPath path = airPath(player);
    if (path == null) {
      return land;
    }
    final Predicate<Territory> blocked =
        t ->
            t.getUnitCollection()
                .anyMatch(
                    u ->
                        path.blockedBy().contains(u.getType().getName())
                            && data.getRelationshipTracker().isAtWar(u.getOwner(), player));
    final Predicate<Territory> passable =
        t -> {
          if (t.isWater()) {
            return true;
          }
          final GamePlayer owner = t.getOwner();
          if (owner == null
              || owner.isNull()
              || TerritoryAttachment.get(t)
                  .map(TerritoryAttachment::getIsImpassable)
                  .orElse(false)) {
            return false;
          }
          return owner.equals(player)
              || data.getRelationshipTracker().isAllied(owner, player)
              || Control.controls(data, player, owner)
              || data.getRelationshipTracker().isAtWar(owner, player);
        };
    final Predicate<Territory> hasBase =
        t ->
            !t.isWater()
                && t.getUnitCollection()
                    .anyMatch(
                        u ->
                            path.bases().contains(u.getType().getName())
                                && (u.isOwnedBy(player)
                                    || data.getRelationshipTracker().isAllied(u.getOwner(), player))
                                && u.getUnitDamage() == 0
                                && Matches.unitIsNotDisabled().test(u));
    final Set<Territory> out = new LinkedHashSet<>(land);
    final Deque<Territory> queue = new ArrayDeque<>();
    final Set<Territory> tried = new LinkedHashSet<>();
    for (final Territory t : land) {
      if (hasBase.test(t)) {
        queue.add(t);
      }
    }
    while (!queue.isEmpty()) {
      final Territory from = queue.poll();
      if (!tried.add(from) || blocked.test(from)) {
        continue;
      }
      // breadth first, up to the range
      final Map<Territory, Integer> depth = new LinkedHashMap<>();
      depth.put(from, 0);
      final Deque<Territory> search = new ArrayDeque<>();
      search.add(from);
      while (!search.isEmpty()) {
        final Territory t = search.poll();
        final int d = depth.get(t);
        if (d > 0 && held.test(t) && hasBase.test(t) && !out.contains(t)) {
          // byLand includes t itself
          for (final Territory reached : byLand.apply(t)) {
            if (out.add(reached) && hasBase.test(reached)) {
              queue.add(reached);
            }
          }
        }
        if (d >= path.range()) {
          continue;
        }
        for (final Territory next : data.getMap().getNeighbors(t)) {
          if (!depth.containsKey(next) && passable.test(next) && !blocked.test(next)) {
            depth.put(next, d + 1);
            search.add(next);
          }
        }
      }
    }
    return out;
  }
}
