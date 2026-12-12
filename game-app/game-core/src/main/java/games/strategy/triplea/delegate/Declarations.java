package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegate;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.ICondition;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment.RelationshipChange;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.delegate.battle.BattleDelegate;
import games.strategy.triplea.delegate.battle.IBattle;
import games.strategy.triplea.delegate.battle.MustFightBattle;
import games.strategy.triplea.delegate.move.validation.MoveValidator;
import games.strategy.triplea.ui.ObjectiveDummyDelegateBridge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * Declarations of war at any time (e.g. Global War 1936 rules 0.3, 5.1 and 9.1), in games with a
 * {@link DiplomacyDelegate}:
 *
 * <ul>
 *   <li>Any player may ask for a declaration of war at any time ({@link DiplomacyDelegate}). It is
 *       made at the next safe point: the start and end of every step, after every move, and before
 *       every battle. First the player whose turn it is and the members of its Alliance, in turn
 *       order, are told and may declare war themselves, then the request is made if it still may
 *       be.
 *   <li>Ships that enter a sea zone with units of a nation of another Alliance at peace with them,
 *       or pass a narrow crossing where it has coastal artillery, must do it in combat movement.
 *       Their player may then declare war on it, and if not, it may declare war on their player. A
 *       land attack on a zone with units of a nation at peace with the attacker asks the same.
 *       Ships stop where they meet a new enemy they could not pass, and the move cannot be undone.
 *   <li>A war declared before the battles lets the new enemy's units defend in the pending battles
 *       where they are; once the battles are on, only those of an Alliance already defending there.
 * </ul>
 *
 * Declarations on players a combat move declares war on ({@link WarByMove}) are not made here.
 */
public final class Declarations {
  public static final String DELEGATE_NAME = "diplomacy";

  private Declarations() {}

  /** Whether the game has declarations at any time. */
  public static boolean inUse(final GameData data) {
    return data.getDelegateOptional(DELEGATE_NAME).orElse(null) instanceof DiplomacyDelegate;
  }

  /** The declarations of war {@code player} could make now. */
  public static List<PoliticalActionAttachment> available(
      final GameData data, final GamePlayer player) {
    if (!Properties.getUsePolitics(data.getProperties()) || player.isNull()) {
      return List.of();
    }
    final List<PoliticalActionAttachment> actions =
        PoliticalActionAttachment.getPoliticalActionAttachments(player).stream()
            .filter(a -> !a.isByCombatMove() && startsWar(a))
            .toList();
    if (actions.isEmpty()) {
      return List.of();
    }
    final Map<ICondition, Boolean> tested =
        RulesAttachment.testAllConditionsRecursive(
            RulesAttachment.getAllConditionsRecursive(new HashSet<>(actions), null),
            null,
            new ObjectiveDummyDelegateBridge(data));
    return actions.stream()
        .filter(
            a ->
                a.hasAttemptsLeft()
                    && a.canPerform(tested)
                    && player.getResources().has(a.getCostResources()))
        .toList();
  }

  private static boolean startsWar(final PoliticalActionAttachment action) {
    return action.getRelationshipChanges().stream()
        .anyMatch(
            c ->
                Matches.relationshipTypeIsAtWar().test(c.relationshipType)
                    && !c.player1.isAtWar(c.player2));
  }

  /** "Germany: war on USSR", or with the cost. */
  public static String label(final PoliticalActionAttachment action, final GamePlayer player) {
    final StringBuilder text =
        new StringBuilder(player.getName().replace('_', ' '))
            .append(": war on ")
            .append(
                WarByMove.enemies(action, player).stream()
                    .map(p -> p.getName().replace('_', ' '))
                    .collect(Collectors.joining(", ")));
    final var cost = action.getCostResources();
    cost.keySet()
        .forEach(
            r ->
                text.append(" (")
                    .append(cost.getInt(r))
                    .append(' ')
                    .append(r.getName())
                    .append(')'));
    return text.toString();
  }

  /** {@code by} makes declaration {@code action} now. */
  public static void declare(
      final IDelegateBridge bridge, final GamePlayer by, final PoliticalActionAttachment action) {
    bridge.getHistoryWriter().startEvent(label(action, by).replace(": war on", " declares war on"));
    final var cost = action.getCostResources();
    cost.keySet()
        .forEach(
            r -> bridge.addChange(ChangeFactory.changeResourcesChange(by, r, -cost.getInt(r))));
    action.useAttempt(bridge);
    PoliticsDelegate.changeRelationships(bridge, by, action);
  }

  // --- the safe points ---------------------------------------------------------------------------

  /** Makes the declarations asked for since the last safe point. */
  public static void atSafePoint(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    if (!inUse(data)) {
      return;
    }
    final DiplomacyDelegate diplomacy = (DiplomacyDelegate) data.getDelegate(DELEGATE_NAME);
    for (final DiplomacyDelegate.Request request : diplomacy.takeRequests()) {
      final GamePlayer by = data.getPlayerList().getPlayerId(request.player());
      if (by == null) {
        continue;
      }
      if (request.action().startsWith(DiplomacyDelegate.PASSAGE)) {
        // "passage:permit|withdraw:Passage:Nation"
        final String[] p = request.action().split(":");
        final GamePlayer nation = data.getPlayerList().getPlayerId(p[3]);
        if (nation != null) {
          Passages.grant(bridge, by, p[2], nation, p[1].equals("permit"));
        }
        continue;
      }
      final PoliticalActionAttachment action =
          (PoliticalActionAttachment) by.getAttachment(request.action());
      if (action != null && Treaties.available(data, by).contains(action)) {
        Treaties.make(bridge, by, action);
        continue;
      }
      if (action == null || !available(data, by).contains(action)) {
        continue;
      }
      attackerFirst(bridge, by, action);
      if (available(data, by).contains(action)) {
        declare(bridge, by, action);
      } else {
        bridge
            .getHistoryWriter()
            .startEvent(
                label(action, by).replace(": war on", "'s declaration of war on")
                    + " is no longer possible");
      }
    }
  }

  /** The Attacking player and its Alliance, in turn order, may declare war first (rule 5.1). */
  private static void attackerFirst(
      final IDelegateBridge bridge, final GamePlayer by, final PoliticalActionAttachment action) {
    final GameData data = bridge.getData();
    final GamePlayer attacker = bridge.getGamePlayer();
    if (attacker == null || attacker.isNull() || sameAlliance(data, attacker, by)) {
      return;
    }
    final String question =
        label(action, by).replace(": war on", " intends to declare war on")
            + ". Declare war first?";
    for (final GamePlayer member : inTurnOrder(data, attacker)) {
      if (!member.equals(attacker) && !sameAlliance(data, attacker, member)) {
        continue;
      }
      final List<PoliticalActionAttachment> options = available(data, member);
      if (options.isEmpty()) {
        continue;
      }
      final int choice = ask(bridge, member, question, options, null, List.of());
      if (choice >= 0 && choice < options.size()) {
        declare(bridge, member, options.get(choice));
      }
    }
  }

  private static List<GamePlayer> inTurnOrder(final GameData data, final GamePlayer first) {
    final List<GamePlayer> all = data.getPlayerList().getPlayers();
    final int i = Math.max(0, all.indexOf(first));
    final List<GamePlayer> out = new ArrayList<>(all.subList(i, all.size()));
    out.addAll(all.subList(0, i));
    return out;
  }

  private static boolean sameAlliance(final GameData data, final GamePlayer a, final GamePlayer b) {
    return data.getAllianceTracker().getAllies(a).contains(b);
  }

  private static int ask(
      final IDelegateBridge bridge,
      final GamePlayer who,
      final String question,
      final List<PoliticalActionAttachment> options,
      final @Nullable Territory zone,
      final Collection<Unit> arriving) {
    final Player remote = bridge.getRemotePlayer(who);
    if (remote == null) {
      return -1;
    }
    return remote.chooseDeclarationOfWar(
        question,
        options.stream().map(a -> label(a, who)).toList(),
        zone,
        new ArrayList<>(arriving));
  }

  // --- battles -----------------------------------------------------------------------------------

  /** Whether the player whose turn it is still has its battles to come this turn. */
  static boolean battlesMayStart(final GameData data) {
    final GameStep current = data.getSequence().getStep();
    if (current == null || current.getPlayerId() == null) {
      return false;
    }
    final GamePlayer player = current.getPlayerId();
    final int start = data.getSequence().getStepIndex();
    for (int i = start; i < data.getSequence().size(); i++) {
      final GameStep step = data.getSequence().getStep(i);
      final IDelegate delegate = step.getDelegate();
      if (delegate instanceof BattleDelegate) {
        return i > start && player.equals(step.getPlayerId());
      }
      if (delegate instanceof AbstractEndTurnDelegate && player.equals(step.getPlayerId())) {
        return false;
      }
    }
    return false;
  }

  /**
   * The units of new enemies of the attacker in a pending battle defend there: before the battles
   * all of them, in the Combat Phase only those of an Alliance already defending there (rule 0.3).
   */
  static void joinDefence(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GameStep step = data.getSequence().getStep();
    final boolean combatPhase = step != null && step.getDelegate() instanceof BattleDelegate;
    final var tracker = AbstractMoveDelegate.getBattleTracker(data);
    for (final Territory site : tracker.getPendingBattleSitesWithoutBombing()) {
      for (final IBattle battle : tracker.getPendingBattles(site)) {
        if (!(battle instanceof MustFightBattle fight) || battle.isEmpty()) {
          continue;
        }
        final GamePlayer attacker = battle.getAttacker();
        final Set<GamePlayer> defending =
            fight.getDefendingUnits().stream().map(Unit::getOwner).collect(Collectors.toSet());
        final Predicate<GamePlayer> mayJoin =
            p -> !combatPhase || defending.stream().anyMatch(d -> sameAlliance(data, d, p));
        final List<Unit> joining =
            site.getMatches(
                Matches.enemyUnit(attacker)
                    .and(u -> !fight.getDefendingUnits().contains(u))
                    .and(u -> mayJoin.test(u.getOwner())));
        if (!joining.isEmpty()) {
          fight.addDefenders(joining);
        }
      }
    }
  }

  // --- rule 9.1 ----------------------------------------------------------------------------------

  /** The players of another Alliance than {@code player} at peace with it. */
  private static Predicate<GamePlayer> atPeaceInAnotherAlliance(
      final GameData data, final GamePlayer player) {
    return q ->
        !q.isNull()
            && !q.equals(player)
            && !q.isAtWar(player)
            && !q.isAllied(player)
            && !data.getAllianceTracker().getAllies(q).isEmpty()
            && !sameAlliance(data, q, player);
  }

  /**
   * The players of another Alliance at peace with {@code player} that ships moving from {@code
   * from} into sea zone {@code to} meet there: with units in it, or coastal artillery at a narrow
   * crossing they pass.
   */
  private static Set<GamePlayer> metAtSea(
      final GameData data, final GamePlayer player, final Territory from, final Territory to) {
    final Predicate<GamePlayer> atPeace = atPeaceInAnotherAlliance(data, player);
    final Set<GamePlayer> met = new LinkedHashSet<>();
    to.getUnits().stream().map(Unit::getOwner).filter(atPeace).forEach(met::add);
    if (from.isWater() && NarrowCrossings.inUse(data)) {
      for (final NarrowCrossings.Crossing c : NarrowCrossings.passed(data, from, to)) {
        for (final Territory land : List.of(c.from(), c.to())) {
          land.getUnits().stream()
              .filter(u -> u.getUnitAttachment().getCoastalDefenseShots() > 0)
              .map(Unit::getOwner)
              .filter(atPeace)
              .forEach(met::add);
        }
      }
    }
    return met;
  }

  /** Sea zones holding units of a player of another Alliance at peace with {@code player}. */
  public static Predicate<Territory> hasUnitsAtPeace(final GamePlayer player) {
    return t ->
        t.isWater()
            && t.getUnits().stream()
                .map(Unit::getOwner)
                .anyMatch(atPeaceInAnotherAlliance(t.getData(), player));
  }

  /**
   * Why ships may not make this non-combat move (rule 9.1: only in combat movement, but for
   * Strategic Naval Movement); null if they may.
   */
  public static @Nullable String combatMoveNeeded(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    if (!inUse(data) || units.stream().noneMatch(Matches.unitIsSea())) {
      return null;
    }
    final List<Territory> all = route.getAllTerritories();
    for (int i = 1; i < all.size(); i++) {
      if (!all.get(i).isWater()) {
        continue;
      }
      final Set<GamePlayer> met = metAtSea(data, player, all.get(i - 1), all.get(i));
      if (!met.isEmpty()) {
        return "Ships may enter "
            + all.get(i).getName()
            + " only in Combat Movement: "
            + met.stream().map(GamePlayer::getName).collect(Collectors.joining(", "))
            + " at peace";
      }
    }
    return null;
  }

  /** A combat move after the questions of rule 9.1. */
  public record Entry(MoveDescription move, boolean war, @Nullable String error) {}

  /**
   * Asks, zone by zone, whether the mover or the nations at peace it meets declare war (rules 0.3,
   * 9.1); the move as it is then made.
   */
  public static Entry onEntry(
      final IDelegateBridge bridge,
      final GamePlayer mover,
      final MoveDescription move,
      final MoveValidator validator,
      final List<UndoableMove> undoableMoves) {
    final GameData data = bridge.getData();
    if (!inUse(data) || !Properties.getUsePolitics(data.getProperties())) {
      return new Entry(move, false, null);
    }
    final Route route = move.getRoute();
    final List<Territory> all = route.getAllTerritories();
    final boolean ships = move.getUnits().stream().anyMatch(Matches.unitIsSea());
    final Map<Integer, Set<GamePlayer>> met = new LinkedHashMap<>();
    for (int i = 1; i < all.size(); i++) {
      if (ships && all.get(i).isWater()) {
        final Set<GamePlayer> here = metAtSea(data, mover, all.get(i - 1), all.get(i));
        if (!here.isEmpty()) {
          met.put(i, here);
        }
      }
    }
    final Territory end = route.getEnd();
    if (!end.isWater() && move.getUnits().stream().anyMatch(Matches.unitIsLand())) {
      final boolean attacked =
          end.getOwner().isAtWar(mover)
              || !WarByMove.declarations(data, mover, move.getUnits(), route).isEmpty();
      if (attacked) {
        final Set<GamePlayer> bystanders =
            end.getUnits().stream()
                .map(Unit::getOwner)
                .filter(
                    q -> !q.isNull() && !q.equals(mover) && !q.isAtWar(mover) && !q.isAllied(mover))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (!bystanders.isEmpty()) {
          met.put(all.size() - 1, bystanders);
        }
      }
    }
    boolean war = false;
    for (final Map.Entry<Integer, Set<GamePlayer>> e : met.entrySet()) {
      final Territory zone = all.get(e.getKey());
      boolean warHere = false;
      for (final GamePlayer q : e.getValue()) {
        if (q.isAtWar(mover)) {
          warHere = true;
          continue;
        }
        warHere |= meet(bridge, mover, q, zone, move.getUnits());
      }
      if (!warHere) {
        continue;
      }
      war = true;
      if (e.getKey() == all.size() - 1
          || validator.validateMove(move, mover, undoableMoves).isMoveValid()) {
        continue;
      }
      // the ships stop where they met the new enemy
      final MoveDescription stopped =
          new MoveDescription(
              move.getUnits(),
              new Route(all.subList(0, e.getKey() + 1)),
              move.getUnitsToSeaTransports(),
              move.getAirTransportsDependents());
      if (validator.validateMove(stopped, mover, undoableMoves).isMoveValid()) {
        return new Entry(stopped, true, null);
      }
      return new Entry(
          move, true, "War was declared in " + zone.getName() + "; the units cannot go on");
    }
    return new Entry(move, war, null);
  }

  /** The mover, then the nation it meets, may declare war; whether they are now at war. */
  private static boolean meet(
      final IDelegateBridge bridge,
      final GamePlayer mover,
      final GamePlayer q,
      final Territory zone,
      final Collection<Unit> arriving) {
    final GameData data = bridge.getData();
    final List<PoliticalActionAttachment> ours =
        available(data, mover).stream().filter(a -> puts(a, mover, q)).toList();
    if (!ours.isEmpty()) {
      final int choice =
          ask(
              bridge,
              mover,
              "Your units enter "
                  + zone.getName()
                  + ", where "
                  + q.getName()
                  + " has units. Declare war and engage in combat?",
              ours,
              zone,
              arriving);
      if (choice >= 0 && choice < ours.size()) {
        declare(bridge, mover, ours.get(choice));
      }
    }
    if (q.isAtWar(mover)) {
      return true;
    }
    for (final GamePlayer d : inTurnOrder(data, q)) {
      final List<PoliticalActionAttachment> theirs =
          available(data, d).stream().filter(a -> puts(a, q, mover)).toList();
      if (theirs.isEmpty()) {
        continue;
      }
      final int choice =
          ask(
              bridge,
              d,
              mover.getName()
                  + "'s units enter "
                  + zone.getName()
                  + ", where "
                  + q.getName()
                  + " has units. Declare war on "
                  + mover.getName()
                  + " and engage in combat?",
              theirs,
              zone,
              arriving);
      if (choice >= 0 && choice < theirs.size()) {
        declare(bridge, d, theirs.get(choice));
      }
      break;
    }
    return q.isAtWar(mover);
  }

  /** Whether {@code action} puts {@code a} at war with {@code b}. */
  private static boolean puts(
      final PoliticalActionAttachment action, final GamePlayer a, final GamePlayer b) {
    for (final RelationshipChange c : action.getRelationshipChanges()) {
      if (Matches.relationshipTypeIsAtWar().test(c.relationshipType)
          && ((c.player1.equals(a) && c.player2.equals(b))
              || (c.player1.equals(b) && c.player2.equals(a)))) {
        return true;
      }
    }
    return false;
  }
}
