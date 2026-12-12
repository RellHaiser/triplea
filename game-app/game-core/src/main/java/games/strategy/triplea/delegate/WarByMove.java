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

  /** The wars {@code player} could declare now by moving in, and pay for. */
  public static List<PoliticalActionAttachment> available(
      final GameData data, final GamePlayer player) {
    if (!Properties.getUsePolitics(data.getProperties())) {
      return List.of();
    }
    return actions(player).stream()
        .filter(a -> conditionsHold(data, a) && player.getResources().has(a.getCostResources()))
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
   * The owners at peace with {@code player} of the territories that land units among {@code units}
   * enter along {@code route} in a combat move.
   */
  private static Set<GamePlayer> entered(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    if (units.stream().noneMatch(Matches.unitIsLand())
        || !GameStepPropertiesHelper.isCombatMove(data, true)
        || EditDelegate.getEditMode(data.getProperties())) {
      return Set.of();
    }
    final List<Territory> steps =
        units.stream().anyMatch(Matches.unitIsAir()) ? List.of(route.getEnd()) : route.getSteps();
    return steps.stream()
        .filter(Matches.territoryIsLand())
        .map(Territory::getOwner)
        .filter(o -> !o.isNull() && !o.equals(player) && !o.isAllied(player) && !o.isAtWar(player))
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  private static Optional<PoliticalActionAttachment> against(
      final GamePlayer player, final GamePlayer enemy) {
    return actions(player).stream().filter(a -> enemies(a, player).contains(enemy)).findFirst();
  }

  /**
   * The declarations of war that this combat move makes; none if it makes none, or if one of those
   * it needs may not be made.
   */
  public static List<PoliticalActionAttachment> declarations(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final Set<PoliticalActionAttachment> needed = new LinkedHashSet<>();
    for (final GamePlayer owner : entered(data, player, units, route)) {
      final Optional<PoliticalActionAttachment> action = against(player, owner);
      if (action.isEmpty()) {
        return List.of();
      }
      needed.add(action.get());
    }
    return needed.isEmpty() || whyNot(data, player, needed) != null
        ? List.of()
        : new ArrayList<>(needed);
  }

  /** Why this combat move may not declare the war it would need; null if that is not the case. */
  public static @Nullable String error(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final Set<PoliticalActionAttachment> needed = new LinkedHashSet<>();
    for (final GamePlayer owner : entered(data, player, units, route)) {
      against(player, owner).ifPresent(needed::add);
    }
    return needed.isEmpty() ? null : whyNot(data, player, needed);
  }

  private static @Nullable String whyNot(
      final GameData data,
      final GamePlayer player,
      final Collection<PoliticalActionAttachment> needed) {
    if (!Properties.getUsePolitics(data.getProperties())) {
      return "Politics is turned off";
    }
    for (final PoliticalActionAttachment action : needed) {
      if (!conditionsHold(data, action)) {
        return player.getName() + " may not declare war on " + names(action, player) + " now";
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

  /** What {@code actions} do, for the player to confirm. */
  public static String describe(
      final GamePlayer player, final Collection<PoliticalActionAttachment> actions) {
    final IntegerMap<Resource> cost = cost(actions);
    return "This move declares war on "
        + actions.stream().map(a -> names(a, player)).collect(Collectors.joining(" and "))
        + "."
        + (cost.isEmpty() ? "" : " It costs " + text(cost) + ".");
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
    for (final PoliticalActionAttachment action : actions) {
      for (final RelationshipChange c : action.getRelationshipChanges()) {
        wars.put(new RelatedPlayers(c.player1, c.player2), c.relationshipType);
      }
    }
    return data.getRelationshipTracker().supposing(wars, test);
  }

  /**
   * {@code player} takes {@code actions}, pays for them, and is remembered to have declared war.
   */
  public static Change declare(
      final GameData data,
      final GamePlayer player,
      final Collection<PoliticalActionAttachment> actions) {
    final RelationshipTracker tracker = data.getRelationshipTracker();
    final CompositeChange change = new CompositeChange();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final Set<GamePlayer> declared =
        new LinkedHashSet<>(pa == null ? List.of() : pa.getDeclaredWarOn());
    for (final PoliticalActionAttachment action : actions) {
      for (final RelationshipChange c : action.getRelationshipChanges()) {
        final RelationshipType old = tracker.getRelationshipType(c.player1, c.player2);
        if (old.equals(c.relationshipType)) {
          continue;
        }
        change.add(ChangeFactory.relationshipChange(c.player1, c.player2, old, c.relationshipType));
        if (Matches.relationshipTypeIsAtWar().test(c.relationshipType)) {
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

  /**
   * Remembers the new wars, about to be declared, for this turn: transports may still load beside
   * ships that are enemies only since then. Nothing needs to forget them when the move is undone.
   */
  static void remember(final GameData data, final Collection<PoliticalActionAttachment> actions) {
    for (final PoliticalActionAttachment action : actions) {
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

  /** What happened, for the history. */
  static String history(
      final GamePlayer player, final Collection<PoliticalActionAttachment> actions) {
    final IntegerMap<Resource> cost = cost(actions);
    return player.getName()
        + " declares war on "
        + actions.stream().map(a -> names(a, player)).collect(Collectors.joining(" and "))
        + (cost.isEmpty() ? "" : " for " + text(cost));
  }
}
