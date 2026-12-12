package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.RelationshipTracker;
import games.strategy.engine.data.RelationshipTracker.RelatedPlayers;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.ICondition;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment.RelationshipChange;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.ui.ObjectiveDummyDelegateBridge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.triplea.java.collections.IntegerMap;

/**
 * War declared by moving in (e.g. Global War 1936 rule 5.1: war on a Minor Power comes "only by
 * means of a land unit combat movement against that nation"). A political action with byCombatMove
 * is not offered in the politics step; instead a combat move that takes a land unit into a
 * territory of one of the players it starts a war with makes it part of the move:
 *
 * <ul>
 *   <li>The move is validated as if they were at war already, if the action's conditions hold and
 *       its cost can be paid.
 *   <li>Undoing the move takes the declaration back; moves made since that enter or pass the new
 *       enemies' territories or units must be undone first.
 *   <li>Immediate triggers (TriggerAttachment) follow at the end of the step, when the moves can no
 *       longer be undone.
 * </ul>
 *
 * Land units that move with aircraft declare war only where they arrive, not where they fly over.
 *
 * <p>Actions with byCombatMoveInto apply only to moves into those territories, and are preferred
 * there (rule 4.8: the Soviet sphere of influence); with declaresWar false they are not recorded as
 * declarations. Such an action also applies to one of its territories that a Major Power at peace
 * with the mover now possesses through the Alignment of the action's nation: the territory is the
 * nation's again for the attack, and the Major Power's units there take no part (rule 0.3).
 *
 * <p>Actions with annexes Annex instead (rule 5.6): the territory, still its nation's, becomes the
 * mover's, without war or combat; the nation's units there are removed or become the mover's (its
 * facilities become the mover's either way). Each Annexation uses an attempt of the action.
 */
public final class WarByMove {
  private WarByMove() {}

  private static List<PoliticalActionAttachment> actions(final GamePlayer player) {
    return player.isNull()
        ? List.of()
        : PoliticalActionAttachment.getPoliticalActionAttachments(player).stream()
            .filter(PoliticalActionAttachment::isByCombatMove)
            .toList();
  }

  /** The players {@code action} puts {@code player} at war with. */
  public static Set<GamePlayer> enemies(
      final PoliticalActionAttachment action, final GamePlayer player) {
    final Set<GamePlayer> enemies = new LinkedHashSet<>();
    for (final RelationshipChange c : action.getRelationshipChanges()) {
      if (Matches.relationshipTypeIsAtWar().test(c.relationshipType)) {
        if (c.player1.equals(player)) {
          enemies.add(c.player2);
        } else if (c.player2.equals(player)) {
          enemies.add(c.player1);
        }
      }
    }
    return enemies;
  }

  /** Whether {@code action} Annexes rather than declares war. */
  public static boolean annexes(final PoliticalActionAttachment action) {
    return !action.getAnnexes().isEmpty();
  }

  /** The wars {@code player} could declare now by moving in, and pay for, Annexations included. */
  public static List<PoliticalActionAttachment> available(
      final GameData data, final GamePlayer player) {
    if (!Properties.getUsePolitics(data.getProperties())) {
      return List.of();
    }
    return actions(player).stream()
        .filter(
            a ->
                conditionsHold(data, a)
                    && player.getResources().has(a.getCostResources())
                    && (!annexes(a) || a.hasAttemptsLeft()))
        .toList();
  }

  private static boolean conditionsHold(
      final GameData data, final PoliticalActionAttachment action) {
    final Map<ICondition, Boolean> tested =
        RulesAttachment.testAllConditionsRecursive(
            RulesAttachment.getAllConditionsRecursive(new HashSet<>(Set.of(action)), null),
            null,
            new ObjectiveDummyDelegateBridge(data));
    return action.canPerform(tested);
  }

  /**
   * The land territories that land units among {@code units} enter along {@code route} in a combat
   * move, with their owners, where those are at peace with {@code player}.
   */
  private static Map<Territory, GamePlayer> entered(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    if (units.stream().noneMatch(Matches.unitIsLand())
        || !GameStepPropertiesHelper.isCombatMove(data, true)
        || EditDelegate.getEditMode(data.getProperties())) {
      return Map.of();
    }
    final List<Territory> steps =
        units.stream().anyMatch(Matches.unitIsAir()) ? List.of(route.getEnd()) : route.getSteps();
    final Map<Territory, GamePlayer> out = new LinkedHashMap<>();
    for (final Territory t : steps) {
      final GamePlayer o = t.getOwner();
      if (!t.isWater()
          && !o.isNull()
          && !o.equals(player)
          && !o.isAllied(player)
          && !o.isAtWar(player)) {
        out.put(t, o);
      }
    }
    return out;
  }

  /**
   * Whether one of {@code player}'s Annexations (rule 5.6), now or later, takes land zones {@code
   * nation} holds (for the AI, which Annexes those rather than declaring war).
   */
  public static boolean annexable(
      final GameData data, final GamePlayer player, final GamePlayer nation) {
    return actions(player).stream()
        .filter(a -> annexes(a) && enemies(a, player).contains(nation))
        .flatMap(a -> a.getAnnexes().stream())
        .map(data.getMap()::getTerritoryOrNull)
        .anyMatch(t -> t != null && nation.equals(t.getOwner()));
  }

  /** What a move into a territory does: the action, and the nation it is against. */
  public record Entry(PoliticalActionAttachment action, GamePlayer target) {}

  /**
   * What a combat move by {@code player} into {@code t}, at peace with it, would make now; empty if
   * nothing would (for the AI; the cost and a treaty's forbidden zones are not checked).
   */
  public static Optional<Entry> into(
      final GameData data, final GamePlayer player, final Territory t) {
    final GamePlayer o = t.getOwner();
    if (t.isWater() || o.isNull() || o.equals(player) || o.isAllied(player) || o.isAtWar(player)) {
      return Optional.empty();
    }
    return entry(data, player, t, o);
  }

  /** The action a combat move into {@code t}, owned by {@code owner}, makes; empty if none. */
  private static Optional<Entry> entry(
      final GameData data, final GamePlayer player, final Territory t, final GamePlayer owner) {
    final List<PoliticalActionAttachment> all = actions(player);
    // an Annexation
    for (final PoliticalActionAttachment a : all) {
      if (annexes(a)
          && a.getAnnexes().contains(t.getName())
          && enemies(a, player).contains(owner)
          && a.hasAttemptsLeft()
          && conditionsHold(data, a)) {
        return Optional.of(new Entry(a, owner));
      }
    }
    // a war on the nation in its own territories (a sphere of influence), or on the nation whose
    // territory it was before it Aligned with the owner
    final GamePlayer original = OriginalOwnerTracker.getOriginalOwner(t).orElse(owner);
    for (final PoliticalActionAttachment a : all) {
      if (annexes(a)
          || !a.getByCombatMoveInto().contains(t.getName())
          || !conditionsHold(data, a)) {
        continue;
      }
      if (enemies(a, player).contains(owner)) {
        return Optional.of(new Entry(a, owner));
      }
      if (!original.equals(owner)
          && enemies(a, player).contains(original)
          && original.isAllied(owner)
          && MinorAlignments.incorporated(data, original)) {
        return Optional.of(new Entry(a, original));
      }
    }
    // a declaration of war
    return all.stream()
        .filter(
            a ->
                !annexes(a)
                    && a.getByCombatMoveInto().isEmpty()
                    && enemies(a, player).contains(owner))
        .findFirst()
        .map(a -> new Entry(a, owner));
  }

  /** What a combat move makes in each territory it enters. */
  private static Map<Territory, Entry> plan(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final Map<Territory, Entry> out = new LinkedHashMap<>();
    for (final Map.Entry<Territory, GamePlayer> e :
        entered(data, player, units, route).entrySet()) {
      entry(data, player, e.getKey(), e.getValue()).ifPresent(x -> out.put(e.getKey(), x));
    }
    return out;
  }

  /**
   * The declarations of war (and Annexations) that this combat move makes; none if it makes none,
   * or if one of those it needs may not be made.
   */
  public static List<PoliticalActionAttachment> declarations(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final Map<Territory, GamePlayer> entered = entered(data, player, units, route);
    final Map<Territory, Entry> plan = plan(data, player, units, route);
    if (plan.size() < entered.size()) {
      return List.of();
    }
    final List<PoliticalActionAttachment> needed = needed(plan);
    return needed.isEmpty() || whyNot(data, player, plan) != null ? List.of() : needed;
  }

  private static List<PoliticalActionAttachment> needed(final Map<Territory, Entry> plan) {
    return plan.values().stream()
        .map(Entry::action)
        .distinct()
        .collect(Collectors.toCollection(ArrayList::new));
  }

  /** Why this combat move may not declare the war it would need; null if that is not the case. */
  public static @Nullable String error(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final Map<Territory, Entry> plan = plan(data, player, units, route);
    return plan.isEmpty() ? null : whyNot(data, player, plan);
  }

  private static @Nullable String whyNot(
      final GameData data, final GamePlayer player, final Map<Territory, Entry> plan) {
    if (!Properties.getUsePolitics(data.getProperties())) {
      return "Politics is turned off";
    }
    final List<PoliticalActionAttachment> needed = needed(plan);
    for (final PoliticalActionAttachment action : needed) {
      if (!conditionsHold(data, action)) {
        return player.getName() + " may not declare war on " + names(action, player) + " now";
      }
      if (annexes(action)) {
        final long n = plan.values().stream().filter(e -> e.action().equals(action)).count();
        if (n > action.getAttemptsLeftThisTurn()) {
          return player.getName()
              + " may Annex only "
              + action.getAttemptsLeftThisTurn()
              + " of these this turn";
        }
      }
    }
    final IntegerMap<Resource> cost = cost(needed);
    return player.getResources().has(cost)
        ? null
        : "Declaring war on "
            + needed.stream().map(a -> names(a, player)).collect(Collectors.joining(" and "))
            + " costs "
            + text(cost);
  }

  private static IntegerMap<Resource> cost(final Collection<PoliticalActionAttachment> actions) {
    final IntegerMap<Resource> cost = new IntegerMap<>();
    actions.forEach(a -> cost.add(a.getCostResources()));
    return cost;
  }

  private static String text(final IntegerMap<Resource> cost) {
    return cost.keySet().stream()
        .map(r -> cost.getInt(r) + " " + r.getName())
        .collect(Collectors.joining(", "));
  }

  private static String names(final PoliticalActionAttachment action, final GamePlayer player) {
    return enemies(action, player).stream()
        .map(p -> p.getName().replace('_', ' '))
        .collect(Collectors.joining(", "));
  }

  private static String zones(final PoliticalActionAttachment action) {
    return String.join(", ", action.getAnnexes());
  }

  /** What {@code actions} do, for the player to confirm. */
  public static String describe(
      final GamePlayer player, final Collection<PoliticalActionAttachment> actions) {
    final List<String> parts = new ArrayList<>();
    final List<PoliticalActionAttachment> wars =
        actions.stream().filter(a -> !annexes(a) && a.isDeclaresWar()).toList();
    final List<PoliticalActionAttachment> attacks =
        actions.stream().filter(a -> !annexes(a) && !a.isDeclaresWar()).toList();
    final List<PoliticalActionAttachment> annexations =
        actions.stream().filter(WarByMove::annexes).toList();
    if (!wars.isEmpty()) {
      parts.add(
          "This move declares war on "
              + wars.stream().map(a -> names(a, player)).collect(Collectors.joining(" and "))
              + ".");
    }
    if (!attacks.isEmpty()) {
      parts.add(
          "This move attacks "
              + attacks.stream().map(a -> names(a, player)).collect(Collectors.joining(" and "))
              + " without a declaration of war.");
    }
    if (!annexations.isEmpty()) {
      parts.add(
          "This move Annexes a land zone of "
              + annexations.stream().map(a -> names(a, player)).collect(Collectors.joining(" and "))
              + " ("
              + annexations.stream().map(WarByMove::zones).collect(Collectors.joining("; "))
              + ").");
    }
    final IntegerMap<Resource> cost = cost(actions);
    if (!cost.isEmpty()) {
      parts.add("It costs " + text(cost) + ".");
    }
    return String.join(" ", parts);
  }

  /** The question to confirm {@code actions}, and its title. */
  public static String question(final Collection<PoliticalActionAttachment> actions) {
    return actions.stream().anyMatch(a -> !annexes(a) && a.isDeclaresWar())
        ? "Declare war?"
        : actions.stream().allMatch(WarByMove::annexes) ? "Annex?" : "Attack?";
  }

  /** {@code test} as if {@code actions} had been taken; as things are if there are none. */
  public static <T> T supposing(
      final GameData data,
      final Collection<PoliticalActionAttachment> actions,
      final Supplier<T> test) {
    if (actions.isEmpty()) {
      return test.get();
    }
    final Map<RelatedPlayers, RelationshipType> wars = new HashMap<>();
    final RelationshipType war =
        actions.stream()
            .flatMap(a -> a.getRelationshipChanges().stream())
            .map(c -> c.relationshipType)
            .filter(Matches.relationshipTypeIsAtWar())
            .findFirst()
            .orElse(null);
    for (final PoliticalActionAttachment action : actions) {
      for (final RelationshipChange c : action.getRelationshipChanges()) {
        wars.put(new RelatedPlayers(c.player1, c.player2), c.relationshipType);
      }
      // territories that are the nation's again for the attack: their owner too, for the moment
      if (war != null && action.getAttachedTo() instanceof GamePlayer player) {
        final Set<GamePlayer> enemies = enemies(action, player);
        for (final String name : action.getByCombatMoveInto()) {
          final Territory t = data.getMap().getTerritoryOrNull(name);
          if (t != null
              && !enemies.contains(t.getOwner())
              && !t.getOwner().isNull()
              && !t.getOwner().equals(player)
              && !t.getOwner().isAllied(player)
              && !t.getOwner().isAtWar(player)
              && OriginalOwnerTracker.getOriginalOwner(t).filter(enemies::contains).isPresent()) {
            wars.put(new RelatedPlayers(player, t.getOwner()), war);
          }
        }
      }
    }
    return data.getRelationshipTracker().supposing(wars, test);
  }

  /**
   * {@code player}'s combat move of {@code units} along {@code route} takes {@code actions}: it
   * pays for them, Annexes, gives back territories to their nation for the attack, and is
   * remembered to have declared war.
   */
  public static Change declare(
      final GameData data,
      final GamePlayer player,
      final Collection<PoliticalActionAttachment> actions,
      final Collection<Unit> units,
      final Route route) {
    final RelationshipTracker tracker = data.getRelationshipTracker();
    final CompositeChange change = new CompositeChange();
    final Map<Territory, Entry> plan = plan(data, player, units, route);
    plan.values().removeIf(e -> !actions.contains(e.action()));
    // Annexations, and territories that are their nation's again
    final Map<PoliticalActionAttachment, Integer> annexed = new HashMap<>();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final List<String> annexedZones = new ArrayList<>(pa == null ? List.of() : pa.getAnnexed());
    for (final Map.Entry<Territory, Entry> e : plan.entrySet()) {
      final Territory t = e.getKey();
      final PoliticalActionAttachment action = e.getValue().action();
      if (annexes(action)) {
        change.add(annex(data, player, t, action));
        annexed.merge(action, 1, Integer::sum);
        annexedZones.add(t.getName());
      } else if (!t.getOwner().equals(e.getValue().target())) {
        change.add(ChangeFactory.changeOwner(t, e.getValue().target()));
      }
    }
    annexed.forEach(
        (action, n) ->
            change.add(
                ChangeFactory.attachmentPropertyChange(
                    action, action.getAttemptsLeftThisTurn() - n, "attemptsLeftThisTurn")));
    if (pa != null && !annexed.isEmpty()) {
      change.add(ChangeFactory.attachmentPropertyChange(pa, annexedZones, "annexed"));
    }
    // wars
    final Set<GamePlayer> declared =
        new LinkedHashSet<>(pa == null ? List.of() : pa.getDeclaredWarOn());
    for (final PoliticalActionAttachment action : actions) {
      if (annexes(action)) {
        continue;
      }
      for (final RelationshipChange c : action.getRelationshipChanges()) {
        final RelationshipType old = tracker.getRelationshipType(c.player1, c.player2);
        if (old.equals(c.relationshipType)) {
          continue;
        }
        change.add(ChangeFactory.relationshipChange(c.player1, c.player2, old, c.relationshipType));
        if (Matches.relationshipTypeIsAtWar().test(c.relationshipType) && action.isDeclaresWar()) {
          if (c.player1.equals(player)) {
            declared.add(c.player2);
          } else if (c.player2.equals(player)) {
            declared.add(c.player1);
          }
        }
      }
    }
    if (pa != null) {
      change.add(
          ChangeFactory.attachmentPropertyChange(pa, new ArrayList<>(declared), "declaredWarOn"));
    }
    final IntegerMap<Resource> cost = cost(actions);
    for (final Resource r : cost.keySet()) {
      change.add(ChangeFactory.changeResourcesChange(player, r, -cost.getInt(r)));
    }
    return change;
  }

  /** {@code player} Annexes {@code t} with {@code action}. */
  private static Change annex(
      final GameData data,
      final GamePlayer player,
      final Territory t,
      final PoliticalActionAttachment action) {
    final CompositeChange change = new CompositeChange();
    final GamePlayer nation = t.getOwner();
    // facilities pass to the annexer as in a capture; the other units are removed or replaced
    final boolean replace = "replace".equals(action.getAnnexedUnits());
    final List<Unit> kept =
        t.getMatches(
            Matches.unitIsOwnedBy(nation)
                .and(u -> replace || Matches.unitIsInfrastructure().test(u)));
    final List<Unit> removed =
        t.getMatches(Matches.unitIsOwnedBy(nation).and(u -> !kept.contains(u)));
    if (!kept.isEmpty()) {
      change.add(ChangeFactory.changeOwner(kept, player, t));
    }
    if (!removed.isEmpty()) {
      change.add(ChangeFactory.removeUnits(t, removed));
    }
    change.add(ChangeFactory.changeOwner(t, player));
    final GamePlayer controller =
        action.getAnnexedThenControlledBy() == null
            ? null
            : data.getPlayerList().getPlayerId(action.getAnnexedThenControlledBy());
    if (controller != null) {
      change.add(Control.change(data, nation, controller));
    }
    return change;
  }

  /**
   * Remembers the new wars, about to be declared, for this turn: transports may still load beside
   * ships that are enemies only since then. Nothing needs to forget them when the move is undone.
   */
  static void remember(final GameData data, final Collection<PoliticalActionAttachment> actions) {
    for (final PoliticalActionAttachment action : actions) {
      if (annexes(action)) {
        continue;
      }
      for (final RelationshipChange c : action.getRelationshipChanges()) {
        AbstractMoveDelegate.getBattleTracker(data)
            .addRelationshipChangesThisTurn(
                c.player1,
                c.player2,
                data.getRelationshipTracker().getRelationshipType(c.player1, c.player2),
                c.relationshipType);
      }
    }
  }

  /** The players {@code actions} put {@code player} at war with (Annexations aside). */
  public static Set<GamePlayer> newEnemies(
      final GamePlayer player, final Collection<PoliticalActionAttachment> actions) {
    return actions.stream()
        .filter(a -> !annexes(a))
        .flatMap(a -> enemies(a, player).stream())
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  /** What happened, for the history. */
  static String history(
      final GamePlayer player, final Collection<PoliticalActionAttachment> actions) {
    return player.getName()
        + " "
        + describe(player, actions)
            .replace("This move declares", "declares")
            .replace("This move attacks", "attacks")
            .replace("This move Annexes", "Annexes")
            .replace(". It costs", " for")
            .replace(". ", "; ")
            .replaceAll("\\.$", "");
  }
}
