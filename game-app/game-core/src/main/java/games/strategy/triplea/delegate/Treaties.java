package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.ICondition;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment.RelationshipChange;
import games.strategy.triplea.attachments.RelationshipTypeAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.ui.ObjectiveDummyDelegateBridge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * Treaties (e.g. Global War 1936 rules 6.1 to 6.5): relationship types with
 * RelationshipTypeAttachment treaty, signed and ended by political actions with treaty.
 *
 * <ul>
 *   <li>Signed or ended at any time, also in other players' turns, at the next safe point (like
 *       declarations of war, {@link Declarations}). Signing asks the action's actionAccept players;
 *       ending pays the action's cost. A treaty once signed cannot be signed again.
 *   <li>A treaty that an action with offeredAfterCapturing signs is offered to its player at the
 *       end of its combat in a turn in which it captured that territory; nobody else is asked.
 *   <li>One that an action with offeredAfterWarOn signs is offered to its player once a game, at
 *       the end of the Combat Phase of the first Major Power not among those players that declares
 *       war on one of them; its actionAccept players are asked (rule 6.6). An action with
 *       duringOwnCombatMove is made only in its player's combat movement; at the end of that, the
 *       land zones its land units share with land units it is now at war with become battles.
 *   <li>While a treaty is in force its players are at peace and cannot declare war on each other
 *       (the war's political actions say so in their conditions). forbiddenZones: land zones a
 *       player may not enter in combat movement unless it or an ally owns them;
 *       allowedAfterPossessing lifts that from the player's turn after it took the given zone.
 *   <li>trade: IPP and technology rolls at the end of each round, once the players possess all of
 *       tradeWhenPossessed between them. noLendLease: no Lend-lease to a nation at war with the
 *       other player.
 * </ul>
 */
public final class Treaties {
  private Treaties() {}

  private static @Nullable RelationshipTypeAttachment attachment(final RelationshipType type) {
    return type.getAttachment(Constants.RELATIONSHIPTYPE_ATTACHMENT_NAME)
            instanceof RelationshipTypeAttachment a
        ? a
        : null;
  }

  /** Whether {@code type} is a treaty. */
  public static boolean isTreaty(final RelationshipType type) {
    final RelationshipTypeAttachment a = attachment(type);
    return a != null && a.isTreaty();
  }

  /** Whether the game has treaties. */
  public static boolean inUse(final GameState data) {
    return data.getRelationshipTypeList().getAllRelationshipTypes().stream()
        .anyMatch(Treaties::isTreaty);
  }

  /** The treaty in force between {@code a} and {@code b}, if any. */
  public static Optional<RelationshipType> between(
      final GameState data, final GamePlayer a, final GamePlayer b) {
    if (a.equals(b) || a.isNull() || b.isNull()) {
      return Optional.empty();
    }
    final RelationshipType type = data.getRelationshipTracker().getRelationshipType(a, b);
    return isTreaty(type) ? Optional.of(type) : Optional.empty();
  }

  /** The treaties in force: each with its two players. */
  private static List<Pact> inForce(final GameState data) {
    final List<Pact> out = new ArrayList<>();
    final List<GamePlayer> players = data.getPlayerList().getPlayers();
    for (int i = 0; i < players.size(); i++) {
      for (int j = i + 1; j < players.size(); j++) {
        final GamePlayer a = players.get(i);
        final GamePlayer b = players.get(j);
        between(data, a, b).ifPresent(t -> out.add(new Pact(t, a, b)));
      }
    }
    return out;
  }

  private record Pact(RelationshipType type, GamePlayer a, GamePlayer b) {
    RelationshipTypeAttachment attachment() {
      return Treaties.attachment(type);
    }
  }

  // --- signing and ending ------------------------------------------------------------------------

  /** The treaty {@code action} signs, if it signs one. */
  public static Optional<RelationshipType> signs(final PoliticalActionAttachment action) {
    return action.getRelationshipChanges().stream()
        .map(c -> c.relationshipType)
        .filter(Treaties::isTreaty)
        .findFirst();
  }

  /** The treaty {@code action} ends, if it ends one in force. */
  public static Optional<RelationshipType> ends(
      final GameState data, final PoliticalActionAttachment action) {
    if (signs(action).isPresent()) {
      return Optional.empty();
    }
    return action.getRelationshipChanges().stream()
        .map(c -> data.getRelationshipTracker().getRelationshipType(c.player1, c.player2))
        .filter(Treaties::isTreaty)
        .findFirst();
  }

  /** The treaties {@code player} could sign or end now (those offered after a capture aside). */
  public static List<PoliticalActionAttachment> available(
      final GameData data, final GamePlayer player) {
    return possible(data, player).stream()
        .filter(a -> a.getOfferedAfterCapturing() == null && a.getOfferedAfterWarOn().isEmpty())
        .toList();
  }

  private static List<PoliticalActionAttachment> possible(
      final GameData data, final GamePlayer player) {
    if (!Properties.getUsePolitics(data.getProperties()) || player.isNull()) {
      return List.of();
    }
    final List<PoliticalActionAttachment> actions =
        PoliticalActionAttachment.getPoliticalActionAttachments(player).stream()
            .filter(PoliticalActionAttachment::isTreaty)
            .filter(a -> makesSense(data, player, a))
            .filter(a -> !a.isDuringOwnCombatMove() || inOwnCombatMove(data, player))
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

  private static boolean inOwnCombatMove(final GameState data, final GamePlayer player) {
    final GameStep step = data.getSequence().getStep();
    return step != null
        && player.equals(step.getPlayerId())
        && GameStep.isCombatMoveStepName(step.getName());
  }

  private static boolean makesSense(
      final GameState data, final GamePlayer player, final PoliticalActionAttachment action) {
    final List<RelationshipChange> changes = action.getRelationshipChanges();
    if (changes.isEmpty()
        || changes.stream()
            .allMatch(
                c ->
                    data.getRelationshipTracker()
                        .getRelationshipType(c.player1, c.player2)
                        .equals(c.relationshipType))) {
      return false;
    }
    final Optional<RelationshipType> signed = signs(action);
    if (signed.isPresent()) {
      // once signed, never again (rule 6.2); a peace treaty only after a capture
      return !PlayerAttachment.getTreaties(player).contains(signed.get().getName())
          && (action.getOfferedAfterCapturing() != null
              || !action.getOfferedAfterWarOn().isEmpty()
              || changes.stream().noneMatch(c -> c.player1.isAtWar(c.player2)));
    }
    return ends(data, action).isPresent();
  }

  /** "Germany: sign the Molotov-Ribbentrop Pact with USSR", or with the cost. */
  public static String label(final PoliticalActionAttachment action, final GamePlayer player) {
    final GameState data = action.getData();
    final Optional<RelationshipType> signed = signs(action);
    final StringBuilder text = new StringBuilder(player.getName().replace('_', ' '));
    if (signed.isPresent()) {
      text.append(": sign the ").append(signed.get().getName());
    } else {
      text.append(": end the ")
          .append(ends(data, action).map(RelationshipType::getName).orElse("treaty"));
    }
    final Set<GamePlayer> others = others(action, player);
    if (!others.isEmpty()) {
      text.append(" with ")
          .append(
              others.stream()
                  .map(p -> p.getName().replace('_', ' '))
                  .collect(Collectors.joining(", ")));
    }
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

  private static Set<GamePlayer> others(
      final PoliticalActionAttachment action, final GamePlayer player) {
    final Set<GamePlayer> out = new LinkedHashSet<>();
    for (final RelationshipChange c : action.getRelationshipChanges()) {
      if (c.player1.equals(player)) {
        out.add(c.player2);
      } else if (c.player2.equals(player)) {
        out.add(c.player1);
      }
    }
    return out;
  }

  /**
   * {@code by} signs or ends a treaty with {@code action}, if the players it needs accept; whether
   * it was made.
   */
  public static boolean make(
      final IDelegateBridge bridge, final GamePlayer by, final PoliticalActionAttachment action) {
    final GameData data = bridge.getData();
    final Optional<RelationshipType> signed = signs(action);
    final String name =
        signed.or(() -> ends(data, action)).map(RelationshipType::getName).orElse("treaty");
    if (signed.isPresent()) {
      for (final GamePlayer acceptor : action.getActionAccept()) {
        final Player remote = bridge.getRemotePlayer(acceptor);
        final boolean yes =
            remote == null
                || remote.acceptAction(
                    by,
                    by.getName().replace('_', ' ')
                        + " proposes the "
                        + name
                        + ". Does "
                        + acceptor.getName().replace('_', ' ')
                        + " sign it?",
                    true);
        if (!yes) {
          bridge
              .getHistoryWriter()
              .startEvent(
                  acceptor.getName() + " declines to sign the " + name + " with " + by.getName());
          return false;
        }
      }
    }
    final Set<GamePlayer> parties = new LinkedHashSet<>();
    parties.add(by);
    parties.addAll(others(action, by));
    bridge
        .getHistoryWriter()
        .startEvent(
            signed.isPresent()
                ? parties.stream().map(GamePlayer::getName).collect(Collectors.joining(" and "))
                    + " sign the "
                    + name
                : by.getName() + " ends the " + name + costText(action));
    final var cost = action.getCostResources();
    for (final Resource r : cost.keySet()) {
      bridge.addChange(ChangeFactory.changeResourcesChange(by, r, -cost.getInt(r)));
    }
    action.useAttempt(bridge);
    if (signed.isPresent()) {
      final CompositeChange record = new CompositeChange();
      for (final GamePlayer p : parties) {
        final PlayerAttachment pa = PlayerAttachment.get(p);
        if (pa != null && !pa.getTreaties().contains(name)) {
          final List<String> treaties = new ArrayList<>(pa.getTreaties());
          treaties.add(name);
          record.add(ChangeFactory.attachmentPropertyChange(pa, treaties, "treaties"));
        }
      }
      bridge.addChange(record);
    }
    PoliticsDelegate.changeRelationships(bridge, by, action);
    return true;
  }

  private static String costText(final PoliticalActionAttachment action) {
    final var cost = action.getCostResources();
    return cost.isEmpty()
        ? ""
        : " for "
            + cost.keySet().stream()
                .map(r -> cost.getInt(r) + " " + r.getName())
                .collect(Collectors.joining(", "));
  }

  /**
   * At the end of the step player's combat: the treaties offered after capturing a territory it
   * captured this turn.
   */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer player = bridge.getGamePlayer();
    if (player == null || player.isNull()) {
      return;
    }
    offerAfterWar(bridge, player);
    for (final PoliticalActionAttachment action : possible(data, player)) {
      final Territory t =
          action.getOfferedAfterCapturing() == null
              ? null
              : data.getMap().getTerritoryOrNull(action.getOfferedAfterCapturing());
      if (t == null
          || !t.isOwnedBy(player)
          || !AbstractMoveDelegate.getBattleTracker(data).wasConquered(t)) {
        continue;
      }
      final Player remote = bridge.getRemotePlayer(player);
      final String question =
          "Having captured "
              + t.getName()
              + ", "
              + label(action, player).replace(": sign", " may sign")
              + ". Sign it?";
      if (remote != null && remote.acceptAction(player, question, true)) {
        make(bridge, player, action);
      }
    }
  }

  /**
   * The treaties offered once a game when a Major Power not among their offeredAfterWarOn players
   * first declares war on one of them (rule 6.6), at the end of its Combat Phase.
   */
  private static void offerAfterWar(final IDelegateBridge bridge, final GamePlayer declarer) {
    final GameData data = bridge.getData();
    final PlayerAttachment dpa = PlayerAttachment.get(declarer);
    if (dpa == null || !dpa.isMajorPower()) {
      return;
    }
    final List<String> declaredOn =
        PlayerAttachment.getDeclaredWarOn(declarer).stream().map(GamePlayer::getName).toList();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa == null) {
        continue;
      }
      for (final PoliticalActionAttachment action :
          PoliticalActionAttachment.getPoliticalActionAttachments(p)) {
        final List<String> on = action.getOfferedAfterWarOn();
        final Optional<RelationshipType> signed = signs(action);
        final List<String> hit = declaredOn.stream().filter(on::contains).toList();
        if (on.isEmpty()
            || signed.isEmpty()
            || on.contains(declarer.getName())
            || hit.isEmpty()
            || pa.getTreatiesOffered().contains(signed.get().getName())
            || endedByMajorPower(signed.get(), p, action)) {
          continue;
        }
        final List<String> offered = new ArrayList<>(pa.getTreatiesOffered());
        offered.add(signed.get().getName());
        bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, offered, "treatiesOffered"));
        if (!possible(data, p).contains(action)) {
          continue;
        }
        final Player remote = bridge.getRemotePlayer(p);
        final String question =
            declarer.getName().replace('_', ' ')
                + " has declared war on "
                + hit.get(0).replace('_', ' ')
                + (hit.size() > 1 ? " and " + (hit.size() - 1) + " more" : "")
                + ": "
                + label(action, p).replace(": sign", " may propose")
                + ". Propose it?";
        if (remote != null && remote.acceptAction(p, question, true)) {
          make(bridge, p, action);
        }
      }
    }
  }

  /**
   * Whether {@code treaty}, which {@code action} of {@code player} signs, ends with a Major Power
   * and one of its players is one (rule 14.3.1: the Chinese Truce can no longer be signed).
   */
  private static boolean endedByMajorPower(
      final RelationshipType treaty,
      final GamePlayer player,
      final PoliticalActionAttachment action) {
    final RelationshipTypeAttachment rta = attachment(treaty);
    if (rta == null || !rta.isEndsWithMajorPower()) {
      return false;
    }
    final Set<GamePlayer> parties = new LinkedHashSet<>(others(action, player));
    parties.add(player);
    return parties.stream()
        .map(PlayerAttachment::get)
        .anyMatch(pa -> pa != null && pa.isMajorPower());
  }

  /**
   * Rule 14.3.1: {@code player} has become a Major Power; its treaties in force that end with one
   * end, as the political action that ends each would end it (the Chinese Truce: war).
   */
  public static void majorPowerEvolved(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    for (final Pact pact : inForce(data)) {
      final RelationshipTypeAttachment rta = pact.attachment();
      if (rta == null
          || !rta.isEndsWithMajorPower()
          || !(pact.a().equals(player) || pact.b().equals(player))) {
        continue;
      }
      for (final GamePlayer p : List.of(pact.a(), pact.b())) {
        final Optional<PoliticalActionAttachment> ending =
            PoliticalActionAttachment.getPoliticalActionAttachments(p).stream()
                .filter(a -> ends(data, a).filter(pact.type()::equals).isPresent())
                .findFirst();
        if (ending.isPresent()) {
          bridge
              .getHistoryWriter()
              .startEvent(
                  "The "
                      + pact.type().getName()
                      + " ends: "
                      + player.getName().replace('_', ' ')
                      + " is a Major Power");
          PoliticsDelegate.changeRelationships(bridge, p, ending.get());
          break;
        }
      }
    }
  }

  /**
   * At the end of the step player's combat movement: the land zones its land units share with land
   * units of players it is at war with, where no battle is pending (after a treaty ended there,
   * rule 6.6), become battles.
   */
  public static void sharedZoneBattles(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer player = bridge.getGamePlayer();
    if (player == null || player.isNull() || !inUse(data)) {
      return;
    }
    final var tracker = AbstractMoveDelegate.getBattleTracker(data);
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() || tracker.hasPendingNonBombingBattle(t)) {
        continue;
      }
      final List<Unit> mine =
          t.getMatches(
              Matches.unitIsOwnedBy(player)
                  .and(Matches.unitIsLand())
                  .and(Matches.unitIsNotInfrastructure()));
      if (mine.isEmpty()
          || !t.anyUnitsMatch(
              Matches.unitIsLand()
                  .and(Matches.unitIsNotInfrastructure())
                  .and(Matches.enemyUnit(player)))) {
        continue;
      }
      bridge
          .getHistoryWriter()
          .startEvent(player.getName() + " attacks in " + t.getName() + ", a land zone it shared");
      // rule 6.6: "If KMT breaks the truce ... these are eliminated if they roll a 10 or more"
      final List<Unit> attacking = LowMorale.atSharedZone(bridge, player, t, mine);
      if (!attacking.isEmpty()) {
        tracker.addBattle(new Route(t), attacking, player, bridge, null, List.of());
      }
    }
  }

  /**
   * After the step player's battles: a land zone of its own where a battle was fought, which only
   * land units of a player it is at war with now hold, becomes theirs (a land zone shared until a
   * treaty ended, rule 6.6).
   */
  public static void defendersKeepSharedZones(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer player = bridge.getGamePlayer();
    if (player == null || player.isNull() || !inUse(data)) {
      return;
    }
    final var tracker = AbstractMoveDelegate.getBattleTracker(data);
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() || !t.isOwnedBy(player) || !tracker.wasBattleFought(t)) {
        continue;
      }
      final var landUnits = Matches.unitIsLand().and(Matches.unitIsNotInfrastructure());
      if (t.anyUnitsMatch(landUnits.and(Matches.isUnitAllied(player)))) {
        continue;
      }
      t.getMatches(landUnits.and(Matches.enemyUnit(player))).stream()
          .map(Unit::getOwner)
          .findFirst()
          .ifPresent(
              holder -> {
                bridge
                    .getHistoryWriter()
                    .startEvent(holder.getName() + " holds " + t.getName() + " after the battle");
                bridge.addChange(ChangeFactory.changeOwner(t, holder));
              });
    }
  }

  // --- in force ----------------------------------------------------------------------------------

  /**
   * Why a treaty forbids {@code player} this combat move into {@code units}' land zones on {@code
   * route}; null if none does.
   */
  public static @Nullable String moveError(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    if (units.stream().noneMatch(Matches.unitIsLand())
        || !GameStepPropertiesHelper.isCombatMove(data, true)
        || EditDelegate.getEditMode(data.getProperties())) {
      return null;
    }
    final List<Territory> steps =
        units.stream().anyMatch(Matches.unitIsAir()) ? List.of(route.getEnd()) : route.getSteps();
    for (final Territory t : steps) {
      final String why = forbids(data, player, t);
      if (why != null) {
        return why;
      }
    }
    return null;
  }

  /** The treaty that forbids {@code player} to attack {@code t}, in a sentence; null if none. */
  public static @Nullable String forbids(
      final GameState data, final GamePlayer player, final Territory t) {
    if (t.isWater() || t.isOwnedBy(player) || t.getOwner().isAllied(player)) {
      return null;
    }
    for (final Pact pact : inForce(data)) {
      if (!pact.a().equals(player) && !pact.b().equals(player)) {
        continue;
      }
      final RelationshipTypeAttachment a = pact.attachment();
      for (final String entry : a.getForbiddenZones()) {
        final String[] parts = entry.split(":");
        if (!parts[0].equals(player.getName())
            || !List.of(parts).subList(1, parts.length).contains(t.getName())
            || allowed(data, player, a)) {
          continue;
        }
        return "The "
            + pact.type().getName()
            + " forbids "
            + player.getName().replace('_', ' ')
            + " to attack "
            + t.getName();
      }
    }
    return null;
  }

  private static boolean allowed(
      final GameState data, final GamePlayer player, final RelationshipTypeAttachment a) {
    for (final String entry : a.getAllowedAfterPossessing()) {
      final String[] parts = entry.split(":");
      final Territory zone =
          parts.length == 2 && parts[0].equals(player.getName())
              ? data.getMap().getTerritoryOrNull(parts[1])
              : null;
      if (zone != null
          && zone.isOwnedBy(player)
          && !(data instanceof GameData gd
              && AbstractMoveDelegate.getBattleTracker(gd).wasConquered(zone))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Whether a treaty stops {@code sender} sending Lend-lease to {@code recipient}: in a sentence.
   */
  public static Optional<String> barsLendLease(
      final GameState data, final GamePlayer sender, final GamePlayer recipient) {
    for (final Pact pact : inForce(data)) {
      if (!pact.attachment().isNoLendLease()
          || (!pact.a().equals(sender) && !pact.b().equals(sender))) {
        continue;
      }
      final GamePlayer other = pact.a().equals(sender) ? pact.b() : pact.a();
      if (recipient.isAtWar(other)) {
        return Optional.of(
            "The "
                + pact.type().getName()
                + ": no Lend-lease to a nation at war with "
                + other.getName());
      }
    }
    return Optional.empty();
  }

  /** At the end of each round: the trade of the treaties in force. */
  public static void endOfRound(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    for (final Pact pact : inForce(data)) {
      final RelationshipTypeAttachment a = pact.attachment();
      if (a.getTrade().isEmpty()) {
        continue;
      }
      final boolean possessed =
          a.getTradeWhenPossessed().stream()
              .map(data.getMap()::getTerritoryOrNull)
              .allMatch(t -> t != null && (t.isOwnedBy(pact.a()) || t.isOwnedBy(pact.b())));
      if (!possessed) {
        continue;
      }
      bridge.getHistoryWriter().startEvent(pact.type().getName() + ": trade");
      for (final String entry : a.getTrade()) {
        final String[] parts = entry.split(":");
        final GamePlayer p = data.getPlayerList().getPlayerId(parts[0]);
        if (p == null) {
          continue;
        }
        final int ipp = Integer.parseInt(parts[1]);
        final int rolls = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
        final CompositeChange change = new CompositeChange();
        if (ipp != 0) {
          change.add(ChangeFactory.changeResourcesChange(p, pus, ipp));
        }
        final PlayerAttachment pa = PlayerAttachment.get(p);
        if (rolls != 0 && pa != null) {
          change.add(
              ChangeFactory.attachmentPropertyChange(
                  pa, pa.getExtraTechRolls() + rolls, "extraTechRolls"));
        }
        bridge.addChange(change);
        bridge
            .getHistoryWriter()
            .addChildToEvent(
                p.getName()
                    + " gets "
                    + ipp
                    + " "
                    + pus.getName()
                    + (rolls == 0
                        ? ""
                        : " and " + rolls + " technology roll" + (rolls == 1 ? "" : "s")));
      }
    }
  }

  /** At the end of a technology step: the treaty's technology rolls are spent. */
  public static Change spendExtraTechRolls(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa == null || pa.getExtraTechRolls() == 0
        ? new CompositeChange()
        : ChangeFactory.attachmentPropertyChange(pa, 0, "extraTechRolls");
  }
}
