package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Conquered land zones given to a Chinese faction (Global War 1936 rule 10.10.1): "A Major Power
 * conquering a land zone in Chinese Home Country that it did not Originally own must immediately
 * after conquest decide to either keep it or give it to one of the Chinese factions. This requires
 * that the two nations are Aligned or the conquering units are able to move to a Friendly land zone
 * or naval transport in the subsequent Non-combat Movement Phase."
 *
 * <p>The nations with PlayerAttachment receivesConquests may be given the land zones of their Home
 * Country, when not at war with the Major Power. It is asked at the end of its Combat Phase. Its
 * units there, unless the two are Aligned, may then move out in the Non-combat Movement Phase (rule
 * 11.1's exception); those still there at its end go to the nearest Friendly land zone.
 */
public final class ChineseConquests {
  private ChineseConquests() {}

  /** Whether the game has nations that may be given conquered land zones. */
  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream().anyMatch(ChineseConquests::receives);
  }

  private static boolean receives(final GamePlayer p) {
    final PlayerAttachment pa = PlayerAttachment.get(p);
    return pa != null && pa.isReceivesConquests();
  }

  /** The nations {@code captor} may give {@code t} to. */
  static List<GamePlayer> recipients(
      final GameState data, final GamePlayer captor, final Territory t) {
    return data.getPlayerList().getPlayers().stream()
        .filter(ChineseConquests::receives)
        .filter(p -> !p.equals(captor) && !p.isAtWar(captor))
        .filter(p -> PlayerAttachment.isHomeCountry(p, t))
        .filter(p -> captor.isAllied(p) || canLeave(data, captor, t))
        .toList();
  }

  /**
   * Whether every land unit of {@code captor} in {@code t} could move to a Friendly land zone, or a
   * naval transport, next to it.
   */
  static boolean canLeave(final GameState data, final GamePlayer captor, final Territory t) {
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker((GameData) data);
    final boolean friendlyLand =
        data.getMap().getNeighbors(t, Matches.territoryIsLand()).stream()
            .anyMatch(
                n ->
                    Matches.isTerritoryFriendly(captor).test(n)
                        && !Matches.territoryIsImpassable().test(n)
                        && !tracker.wasConquered(n));
    final boolean transport =
        data.getMap().getNeighbors(t, Matches.territoryIsWater()).stream()
            .anyMatch(
                s ->
                    s.anyUnitsMatch(
                        Matches.unitIsOwnedBy(captor).and(Matches.unitIsSeaTransport())));
    return (friendlyLand || transport)
        && t
            .getMatches(
                Matches.unitIsOwnedBy(captor)
                    .and(Matches.unitIsLand())
                    .and(Matches.unitIsNotInfrastructure()))
            .stream()
            .allMatch(u -> u.getMovementLeft().signum() > 0);
  }

  /**
   * At the end of the step player's Combat Phase: for each land zone it conquered in a Chinese Home
   * Country, whether to keep it or give it away.
   */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer captor = bridge.getGamePlayer();
    final PlayerAttachment pa = captor == null ? null : PlayerAttachment.get(captor);
    if (pa == null || !pa.isMajorPower()) {
      return;
    }
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    final List<Territory> conquered =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(captor) && tracker.wasConquered(t))
            .filter(t -> OriginalOwnerTracker.getOriginalOwner(t).filter(captor::equals).isEmpty())
            .sorted(Comparator.comparing(Territory::getName))
            .toList();
    for (final Territory t : conquered) {
      final List<GamePlayer> to = recipients(data, captor, t);
      if (to.isEmpty()) {
        continue;
      }
      final Player remote = bridge.getRemotePlayer(captor);
      final int chosen =
          remote == null
              ? -1
              : remote.chooseGift(
                  captor.getName().replace('_', ' ')
                      + " has conquered "
                      + t.getName()
                      + " in Chinese Home Country. Keep it, or give it to a Chinese faction?",
                  to.stream().map(GamePlayer::getName).toList());
      if (chosen >= 0 && chosen < to.size()) {
        give(bridge, captor, t, to.get(chosen));
      }
    }
  }

  /** {@code captor} gives {@code t}, and its facilities there, to {@code nation}. */
  static void give(
      final IDelegateBridge bridge,
      final GamePlayer captor,
      final Territory t,
      final GamePlayer nation) {
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.changeOwner(t, nation));
    final List<Unit> facilities =
        t.getMatches(Matches.unitIsOwnedBy(captor).and(Matches.unitIsInfrastructureAndNotInPort()));
    if (!facilities.isEmpty()) {
      change.add(ChangeFactory.changeOwner(facilities, nation, t));
    }
    final PlayerAttachment pa = PlayerAttachment.get(captor);
    if (!captor.isAllied(nation) && pa != null) {
      final List<String> leave = new ArrayList<>(pa.getMustLeave());
      leave.add(t.getName());
      change.add(ChangeFactory.attachmentPropertyChange(pa, leave, "mustLeave"));
    }
    bridge
        .getHistoryWriter()
        .startEvent(
            captor.getName() + " gives " + t.getName() + " to " + nation.getName(), facilities);
    bridge.addChange(change);
  }

  /** At the end of the Non-combat Movement: units still in land zones given away move out. */
  public static void afterNonCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer player = bridge.getGamePlayer();
    final PlayerAttachment pa = player == null ? null : PlayerAttachment.get(player);
    if (pa == null || pa.getMustLeave().isEmpty()) {
      return;
    }
    for (final String name : pa.getMustLeave()) {
      final Territory t = data.getMap().getTerritoryOrNull(name);
      if (t == null) {
        continue;
      }
      final List<Unit> left =
          t.getMatches(Matches.unitIsOwnedBy(player).and(Matches.unitIsNotInfrastructure()));
      if (left.isEmpty()) {
        continue;
      }
      Alignment.nearestFriendly(data, player, t)
          .ifPresent(
              to -> {
                bridge
                    .getHistoryWriter()
                    .startEvent(
                        "Units of "
                            + player.getName()
                            + " leave "
                            + t.getName()
                            + ", given away, for "
                            + to.getName(),
                        left);
                bridge.addChange(ChangeFactory.moveUnits(t, to, left));
              });
    }
    bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, new ArrayList<>(), "mustLeave"));
  }
}
