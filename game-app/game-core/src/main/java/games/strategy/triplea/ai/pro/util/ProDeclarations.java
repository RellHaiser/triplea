package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.delegate.Matches;
import java.util.Collection;
import java.util.List;

/**
 * The AI's answer when units of a nation at peace with it arrive where its own are (Declarations):
 * it declares war only on a nation already at war with one of its friends, and only where its units
 * and its friends' are at least as strong as those arriving. It declines every other declaration of
 * war outside its own politics step.
 */
public final class ProDeclarations {
  private ProDeclarations() {}

  public static boolean shouldDeclare(
      final GameData data,
      final GamePlayer player,
      final Territory zone,
      final Collection<Unit> arriving) {
    if (arriving.isEmpty()) {
      return false;
    }
    final GamePlayer mover = arriving.iterator().next().getOwner();
    if (mover.equals(player) || mover.isAllied(player) || mover.isAtWar(player)) {
      return false;
    }
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      final boolean enemyOfFriends =
          data.getPlayerList().getPlayers().stream()
              .anyMatch(p -> !p.equals(player) && p.isAllied(player) && p.isAtWar(mover));
      if (!enemyOfFriends) {
        return false;
      }
      final List<Unit> defenders =
          zone.getMatches(
              Matches.unitIsNotInfrastructure()
                  .and(u -> u.getOwner().equals(player) || u.getOwner().isAllied(player)));
      if (defenders.isEmpty()) {
        return false;
      }
      return ProBattleUtils.estimateStrength(zone, defenders, arriving, false)
          >= ProBattleUtils.estimateStrength(zone, arriving, defenders, true);
    }
  }
}
