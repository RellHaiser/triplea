package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Players eliminated: with no land zones and no units (e.g. Global War 1936 rule 4.9, "KMT cannot
 * attack Chinese warlords until CCP is eliminated"). Once is enough: the game records it in
 * PlayerAttachment eliminated for the players a RulesAttachment eliminated condition names, at the
 * end of every Combat Phase.
 *
 * <p>A player with PlayerAttachment ceasesWithoutUnits that is not a Major Power ceases to exist
 * once it has no units but facilities, on the board or to place (the end of the Chinese civil war,
 * the user's reading, 2026-12-10): its land zones and facilities pass to that player, if it exists.
 * Checked at the start and end of every step and at the end of every Combat Phase.
 */
public final class Eliminations {
  private Eliminations() {}

  /** Whether {@code player} has no land zones and no units now. */
  public static boolean isEliminated(final GameState data, final GamePlayer player) {
    return data.getMap().getTerritories().stream()
        .noneMatch(t -> t.isOwnedBy(player) || t.anyUnitsMatch(Matches.unitIsOwnedBy(player)));
  }

  /** Whether {@code player} has no land zones and no units, now or at some time before. */
  public static boolean hasBeenEliminated(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return (pa != null && pa.isEliminated()) || isEliminated(data, player);
  }

  private static Set<GamePlayer> watched(final GameState data) {
    final Set<GamePlayer> out = new LinkedHashSet<>();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      p.getAttachments().values().stream()
          .filter(RulesAttachment.class::isInstance)
          .map(a -> ((RulesAttachment) a).getEliminated())
          .forEach(out::addAll);
    }
    return out;
  }

  /** Players with ceasesWithoutUnits that have no units left cease to exist. */
  public static void ceaseWithoutUnits(final IDelegateBridge bridge) {
    final GameState data = bridge.getData();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa == null
          || pa.getCeasesWithoutUnits() == null
          || pa.isMajorPower()
          || pa.isEliminated()
          || hasUnits(data, p)) {
        continue;
      }
      final GamePlayer heir = data.getPlayerList().getPlayerId(pa.getCeasesWithoutUnits());
      if (heir == null || isEliminated(data, heir)) {
        continue;
      }
      final CompositeChange change = new CompositeChange();
      final List<String> zones = new ArrayList<>();
      for (final Territory t : data.getMap().getTerritories()) {
        if (!t.isWater() && t.isOwnedBy(p)) {
          change.add(ChangeFactory.changeOwner(t, heir));
          zones.add(t.getName());
        }
        final List<Unit> facilities = t.getMatches(Matches.unitIsOwnedBy(p));
        if (!facilities.isEmpty()) {
          change.add(ChangeFactory.changeOwner(facilities, heir, t));
        }
      }
      if (!p.getUnitCollection().isEmpty()) {
        change.add(ChangeFactory.removeUnits(p, p.getUnitCollection().getUnits()));
      }
      change.add(ChangeFactory.attachmentPropertyChange(pa, true, "eliminated"));
      bridge
          .getHistoryWriter()
          .startEvent(
              String.format(
                  "%s has no units left and ceases to exist%s",
                  p.getName().replace('_', ' '),
                  zones.isEmpty()
                      ? ""
                      : ": its land zones pass to "
                          + heir.getName().replace('_', ' ')
                          + " ("
                          + String.join(", ", zones)
                          + ")"));
      bridge.addChange(change);
    }
  }

  /** Whether {@code player} has units other than facilities, on the board or to place. */
  private static boolean hasUnits(final GameState data, final GamePlayer player) {
    final java.util.function.Predicate<Unit> unit =
        Matches.unitIsOwnedBy(player).and(Matches.unitIsNotInfrastructure());
    return player.getUnitCollection().anyMatch(Matches.unitIsNotInfrastructure())
        || data.getMap().getTerritories().stream().anyMatch(t -> t.anyUnitsMatch(unit));
  }

  /** Records the players a condition names that are eliminated now. */
  public static void record(final IDelegateBridge bridge) {
    final GameState data = bridge.getData();
    final CompositeChange change = new CompositeChange();
    for (final GamePlayer p : watched(data)) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa != null && !pa.isEliminated() && isEliminated(data, p)) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, true, "eliminated"));
        bridge.getHistoryWriter().startEvent(p.getName() + " has been eliminated");
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }
}
