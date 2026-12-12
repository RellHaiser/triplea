package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * The Monroe Doctrine (Global War 1936 rule 5.5), for a player with PlayerAttachment monroeAgainst:
 *
 * <ul>
 *   <li>It may attack units of those nations that are beside a land zone with TerritoryAttachment
 *       americas, or in one, without declaring war, regardless of its income-determined movement
 *       ({@link games.strategy.triplea.delegate.battle.PeaceAttacks}).
 *   <li>A nation of monroeDeclaredBy at peace with it that attacks a land zone with americas, or
 *       has a surface ship end a move in a sea zone with TerritoryAttachment monroeDoctrine,
 *       declares war on it ("USA considers it a declaration of war") at the end of that movement
 *       phase, by its own declaration of war on it. The AI does not make such moves.
 * </ul>
 */
public final class MonroeDoctrine {
  private MonroeDoctrine() {}

  /** The player that holds the doctrine, if any. */
  public static Optional<GamePlayer> guardian(final GameState data) {
    return data.getPlayerList().getPlayers().stream()
        .filter(p -> !against(p).isEmpty())
        .findFirst();
  }

  private static List<String> against(final GamePlayer p) {
    final PlayerAttachment pa = PlayerAttachment.get(p);
    return pa == null ? List.of() : pa.getMonroeAgainst();
  }

  /** The nations whose units {@code guardian} may attack at peace. */
  public static Predicate<GamePlayer> isTarget(final GamePlayer guardian) {
    final List<String> names = against(guardian);
    return p -> names.contains(p.getName());
  }

  /** Whether {@code t} is a land zone of the Americas. */
  public static boolean isAmericas(final Territory t) {
    return !t.isWater()
        && TerritoryAttachment.get(t).map(TerritoryAttachment::isAmericas).orElse(false);
  }

  /** Whether {@code t} is a sea zone within 3 sea zones of the guardian's Home Country. */
  public static boolean isMonroeSea(final Territory t) {
    return t.isWater()
        && TerritoryAttachment.get(t).map(TerritoryAttachment::isMonroeDoctrine).orElse(false);
  }

  /** Whether {@code player} would declare war on the guardian by moving into these zones. */
  private static Optional<GamePlayer> guardianAgainst(
      final GameState data, final GamePlayer player) {
    return guardian(data)
        .filter(g -> !g.equals(player))
        .filter(g -> PlayerAttachment.get(g).getMonroeDeclaredBy().contains(player.getName()))
        .filter(g -> !player.isAtWar(g));
  }

  private static Predicate<Unit> surfaceShip() {
    return u -> u.getUnitAttachment().isSea() && !AirPatrol.isSubmarine(u);
  }

  /**
   * Why the AI may not make this move: it would declare war on the guardian. Null for a human
   * player, or a move that does not.
   */
  public static @Nullable String aiMoveError(
      final GameState data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route,
      final boolean isNonCombat) {
    if (!player.isAi()) {
      return null;
    }
    final Optional<GamePlayer> guardian = guardianAgainst(data, player);
    if (guardian.isEmpty()) {
      return null;
    }
    final Territory end = route.getEnd();
    final boolean ships = isMonroeSea(end) && units.stream().anyMatch(surfaceShip());
    final boolean attack =
        !isNonCombat
            && isAmericas(end)
            && !end.isOwnedBy(player)
            && (player.isAtWar(end.getOwner()) || end.anyUnitsMatch(Matches.enemyUnit(player)));
    return ships || attack
        ? "That would declare war on " + guardian.get().getName() + " (the Monroe Doctrine)"
        : null;
  }

  /**
   * At the end of a movement phase of the step player: whether it has declared war on the guardian.
   */
  public static void afterMovement(final IDelegateBridge bridge, final boolean combat) {
    final GameData data = bridge.getData();
    final GamePlayer player = bridge.getGamePlayer();
    if (player == null || player.isNull()) {
      return;
    }
    final Optional<GamePlayer> guardian = guardianAgainst(data, player);
    if (guardian.isEmpty()) {
      return;
    }
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    String why = null;
    for (final Territory t : data.getMap().getTerritories()) {
      if (isMonroeSea(t)
          && t.anyUnitsMatch(
              Matches.unitIsOwnedBy(player).and(surfaceShip()).and(Matches.unitHasMoved()))) {
        why = "a ship of " + player.getName() + " ends its movement in " + t.getName();
        break;
      }
      if (combat
          && isAmericas(t)
          && tracker.hasPendingNonBombingBattle(t)
          && t.anyUnitsMatch(Matches.unitIsOwnedBy(player))) {
        why = player.getName() + " attacks " + t.getName();
        break;
      }
    }
    if (why != null) {
      declare(bridge, player, guardian.get(), why);
    }
  }

  private static void declare(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final GamePlayer guardian,
      final String why) {
    final GameData data = bridge.getData();
    bridge
        .getHistoryWriter()
        .startEvent(
            guardian.getName()
                + " considers it a declaration of war (the Monroe Doctrine): "
                + why);
    // its own declaration of war on the guardian, with what that brings
    final Optional<PoliticalActionAttachment> action =
        PoliticalActionAttachment.getPoliticalActionAttachments(player).stream()
            .filter(
                a ->
                    a.getRelationshipChanges().stream()
                        .anyMatch(
                            c ->
                                Matches.relationshipTypeIsAtWar().test(c.relationshipType)
                                    && ((c.player1.equals(player) && c.player2.equals(guardian))
                                        || (c.player2.equals(player)
                                            && c.player1.equals(guardian)))))
            .min(Comparator.comparingInt(a -> a.getRelationshipChanges().size()));
    if (action.isPresent()) {
      PoliticsDelegate.changeRelationships(bridge, player, action.get());
      return;
    }
    final RelationshipType war = data.getRelationshipTypeList().getDefaultWarRelationship();
    bridge.addChange(
        ChangeFactory.relationshipChange(
            player,
            guardian,
            data.getRelationshipTracker().getRelationshipType(player, guardian),
            war));
  }
}
