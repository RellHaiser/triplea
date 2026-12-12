package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.pro.data.ProTerritory;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.Abilities;
import games.strategy.triplea.delegate.Barbarossa;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.PairedAttacks;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The AI and the national special abilities of combat movement ({@link Abilities}): before its
 * combat moves are made, units that attack only paired ({@link PairedAttacks}) are at most as many
 * as the other land units in each attack, and a nation limited by Operation Barbarossa ({@link
 * Barbarossa}) keeps only its most valued attacks on the limited zones. Slow Mobilization is in
 * {@link ProMatches}' land moves.
 */
public final class ProAbilities {

  private ProAbilities() {}

  /** Trims the planned attacks; {@code prioritized} is in the AI's order of preference. */
  public static void trimAttacks(
      final GameData data,
      final GamePlayer player,
      final List<ProTerritory> prioritized,
      final Map<Territory, ProTerritory> attacks) {
    if (!Abilities.inUse(data)) {
      return;
    }
    for (final ProTerritory patd : attacks.values()) {
      final List<Unit> paired = patd.getUnits().stream().filter(PairedAttacks::isPaired).toList();
      if (paired.isEmpty()) {
        continue;
      }
      final List<Unit> all = new ArrayList<>(patd.getUnits());
      patd.getAmphibAttackMap().values().forEach(all::addAll);
      final long others =
          all.stream()
              .filter(Matches.unitIsLand())
              .filter(Matches.unitIsNotInfrastructure())
              .filter(u -> !PairedAttacks.isPaired(u))
              .count();
      for (int i = paired.size() - 1; i >= 0 && i >= others; i--) {
        patd.getUnits().remove(paired.get(i));
      }
    }
    Barbarossa.limiting(data, player)
        .ifPresent(
            a -> {
              final Set<Territory> zones = Barbarossa.limitedZones(data, a);
              final Set<Territory> kept = Barbarossa.attacked(data, a.nation(), zones);
              final Set<ProTerritory> ordered = new LinkedHashSet<>(prioritized);
              ordered.addAll(attacks.values());
              for (final ProTerritory patd : ordered) {
                final Territory t = patd.getTerritory();
                if (!zones.contains(t) || !attacking(patd)) {
                  continue;
                }
                if (kept.contains(t) || kept.size() < a.integer("limit")) {
                  kept.add(t);
                  continue;
                }
                ProLogger.info("Not attacking " + t.getName() + ": " + a.name() + " limit");
                clear(patd);
              }
            });
  }

  private static boolean attacking(final ProTerritory patd) {
    return !patd.getUnits().isEmpty()
        || !patd.getAmphibAttackMap().isEmpty()
        || !patd.getBombers().isEmpty();
  }

  private static void clear(final ProTerritory patd) {
    patd.getUnits().clear();
    patd.getBombers().clear();
    final Collection<Unit> transports = new ArrayList<>(patd.getAmphibAttackMap().keySet());
    patd.getAmphibAttackMap().clear();
    transports.forEach(patd.getTransportTerritoryMap()::remove);
    patd.getBombardTerritoryMap().clear();
  }
}
