package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;

/**
 * Alignment between the nations of an alliance (Global War 1936 rules 0.3, 4.6, 10.10.1), in use
 * when a player has PlayerAttachment alignsInAlliance:
 *
 * <ul>
 *   <li>Players with it in the same alliance become allied as soon as they are at war with the same
 *       Major Power (PlayerAttachment majorPower), by the game's own allied relationship type.
 *   <li>When a territory is captured, the units there of players who are neither at war nor allied
 *       with its captor took no part in the battle: they move to the nearest territory owned by
 *       their player or an ally, however far; ships in port put to sea.
 *   <li>A captured territory goes back to the Major Power of the captor's alliance that originally
 *       owned it, unless that has surrendered: all its PlayerAttachment surrendersWithout
 *       territories are in enemy hands. Without any it never surrenders.
 * </ul>
 */
public final class Alignment {
  private Alignment() {}

  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream().anyMatch(Alignment::aligns);
  }

  private static boolean aligns(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.isAlignsInAlliance();
  }

  private static boolean isMajorPower(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.isMajorPower();
  }

  static boolean sameAlliance(final GameState data, final GamePlayer a, final GamePlayer b) {
    return data.getAllianceTracker().getAllies(a).contains(b);
  }

  /**
   * Allies the players of each alliance that are at war with the same Major Power; then the Minor
   * Powers that Align at once ({@link MinorAlignments#atOnce}).
   */
  public static void update(final IDelegateBridge bridge) {
    allyAtWar(bridge);
    MinorAlignments.atOnce(bridge);
  }

  private static void allyAtWar(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final List<GamePlayer> players =
        data.getPlayerList().getPlayers().stream().filter(Alignment::aligns).toList();
    if (players.isEmpty()) {
      return;
    }
    final List<GamePlayer> majors =
        data.getPlayerList().getPlayers().stream().filter(Alignment::isMajorPower).toList();
    for (int i = 0; i < players.size(); i++) {
      for (int j = i + 1; j < players.size(); j++) {
        final GamePlayer a = players.get(i);
        final GamePlayer b = players.get(j);
        if (a.isAllied(b) || a.isAtWar(b) || !sameAlliance(data, a, b)) {
          continue;
        }
        final Optional<GamePlayer> enemy =
            majors.stream().filter(m -> m.isAtWar(a) && m.isAtWar(b)).findFirst();
        if (enemy.isEmpty()) {
          continue;
        }
        final RelationshipType old = data.getRelationshipTracker().getRelationshipType(a, b);
        final RelationshipType allied = alliedType(data);
        bridge
            .getHistoryWriter()
            .startEvent(
                a.getName()
                    + " and "
                    + b.getName()
                    + " are "
                    + allied.getName()
                    + ": both are at war with "
                    + enemy.get().getName());
        bridge.addChange(ChangeFactory.relationshipChange(a, b, old, allied));
        AbstractMoveDelegate.getBattleTracker(data)
            .addRelationshipChangesThisTurn(a, b, old, allied);
      }
    }
  }

  /** The game's own allied relationship type, or the default one. */
  static RelationshipType alliedType(final GameState data) {
    final Set<String> builtIn =
        Set.of(Constants.RELATIONSHIP_TYPE_SELF, Constants.RELATIONSHIP_TYPE_DEFAULT_ALLIED);
    return data.getRelationshipTypeList().getAllRelationshipTypes().stream()
        .filter(Matches.relationshipTypeIsAllied())
        .filter(t -> !builtIn.contains(t.getName()))
        .findFirst()
        .orElseGet(() -> data.getRelationshipTypeList().getDefaultAlliedRelationship());
  }

  /** Who owns {@code territory}, originally {@code original}'s, when {@code captor} captures it. */
  public static GamePlayer ownerAfterCapture(
      final GameState data,
      final Territory territory,
      final GamePlayer captor,
      final @Nullable GamePlayer original) {
    return original != null
            && isMajorPower(original)
            && sameAlliance(data, captor, original)
            && !captor.isAtWar(original)
            && !hasSurrendered(original, territory)
        ? original
        : captor;
  }

  /** Whether {@code player} has surrendered: all the territories it surrenders without are lost. */
  static boolean hasSurrendered(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && (pa.isSurrendered() || hasSurrendered(player, null));
  }

  /** Whether all the territories {@code player} surrenders without, but {@code freed}, are lost. */
  private static boolean hasSurrendered(final GamePlayer player, @Nullable final Territory freed) {
    if (PlayerAttachment.get(player).isSurrendered()) {
      return true;
    }
    if (NationFall.hasFallRules(player)) {
      // it surrenders once, at the end of a Combat Phase, and may be resurrected (rule 4.11)
      return false;
    }
    final Set<Territory> cities = PlayerAttachment.get(player).getSurrendersWithout();
    return !cities.isEmpty()
        && cities.stream().allMatch(t -> !t.equals(freed) && player.isAtWar(t.getOwner()));
  }

  /**
   * Moves the units in {@code territory}, just captured, that took no part in the battle to where
   * they may stay. {@code changes} applies each change.
   */
  public static void moveOutNonParticipants(
      final IDelegateBridge bridge,
      final Territory territory,
      final GamePlayer captor,
      final Consumer<Change> changes) {
    final GameData data = bridge.getData();
    if (territory.isWater() || !inUse(data)) {
      return;
    }
    final Map<GamePlayer, List<Unit>> bystanders = new LinkedHashMap<>();
    for (final Unit u : territory.getUnits()) {
      final GamePlayer owner = u.getOwner();
      if (!owner.isNull()
          && !owner.equals(captor)
          && !owner.isAllied(captor)
          && !owner.isAtWar(captor)
          && !Matches.unitIsInfrastructureAndNotInPort().test(u)) {
        bystanders.computeIfAbsent(owner, k -> new ArrayList<>()).add(u);
      }
    }
    bystanders.forEach(
        (owner, units) -> {
          final Map<Unit, List<Unit>> inPort = new LinkedHashMap<>();
          final List<Unit> others = new ArrayList<>();
          for (final Unit u : units) {
            if (InPort.isInPort(u)) {
              inPort.computeIfAbsent(u.getInPort(), k -> new ArrayList<>()).add(u);
            } else {
              others.add(u);
            }
          }
          inPort.forEach(
              (facility, ships) ->
                  InPort.seas(data, facility, territory).stream()
                      .min(
                          Comparator.comparing(
                                  (Territory t) -> t.anyUnitsMatch(Matches.enemyUnit(owner)))
                              .thenComparing(Territory::getName))
                      .ifPresent(
                          sea -> {
                            changes.accept(InPort.leave(ships));
                            move(bridge, ships, territory, sea, changes);
                          }));
          if (!others.isEmpty()) {
            nearestFriendly(data, owner, territory)
                .ifPresent(to -> move(bridge, others, territory, to, changes));
          }
        });
  }

  private static void move(
      final IDelegateBridge bridge,
      final Collection<Unit> units,
      final Territory from,
      final Territory to,
      final Consumer<Change> changes) {
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            "Units that took no part in the battle move from "
                + from.getName()
                + " to "
                + to.getName(),
            new ArrayList<>(units));
    changes.accept(ChangeFactory.moveUnits(from, to, units));
  }

  /** The nearest land of {@code player} or its allies; its own first at the same distance. */
  static Optional<Territory> nearestFriendly(
      final GameState data, final GamePlayer player, final Territory from) {
    final Set<Territory> seen = new HashSet<>(Set.of(from));
    Set<Territory> edge = Set.of(from);
    while (!edge.isEmpty()) {
      final Set<Territory> next = new HashSet<>();
      edge.forEach(t -> next.addAll(data.getMap().getNeighbors(t)));
      next.removeAll(seen);
      seen.addAll(next);
      final Optional<Territory> found =
          next.stream()
              .filter(Matches.territoryIsLand().and(Matches.isTerritoryFriendly(player)))
              .min(
                  Comparator.comparing((Territory t) -> !t.isOwnedBy(player))
                      .thenComparing(Territory::getName));
      if (found.isPresent()) {
        return found;
      }
      edge = next;
    }
    return Optional.empty();
  }
}
