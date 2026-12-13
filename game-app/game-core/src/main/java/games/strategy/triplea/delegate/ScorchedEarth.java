package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.delegate.Abilities.Ability;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * A nation destroying its own facilities (e.g. Global War 1936 rule 15.3, the USSR's Scorched
 * Earth: "USSR can destroy its own facilities during the Combat Phase of its Player Turn. Land zone
 * must have been in the Soviet player's Possession since the beginning of the Player Turn. No land
 * unit is required. Destroyed facilities cannot be repaired").
 *
 * <p>An ability of kind "scorchedEarth" ({@link Abilities}): at the end of the nation's Combat
 * Phase it may destroy its facilities of {@code units} in land zones it has possessed since the
 * start of its Player Turn. A destroyed facility is removed from the board (the user's reading,
 * 2026-12-13), so the zone is free for a new one. It is offered only for facilities within {@code
 * offerWithin} land zones of an Enemy land unit (the user's choice, so that a player isn't asked
 * every turn), and not for a Naval Facility with ships in port at it.
 */
@UtilityClass
public final class ScorchedEarth {
  public static final String KIND = "scorchedEarth";

  /** The facilities {@code nation} may destroy now and is offered, by land zone. */
  public static Map<Territory, List<Unit>> candidates(
      final GameData data, final GamePlayer nation) {
    final Map<Territory, List<Unit>> out = new LinkedHashMap<>();
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    for (final Ability a : Abilities.of(nation, KIND)) {
      final Set<String> types = Set.copyOf(a.list("units"));
      for (final Territory t : data.getMap().getTerritories()) {
        if (t.isWater()
            || !t.isOwnedBy(nation)
            || tracker.wasConquered(t)
            || !enemyLandUnitWithin(data, nation, t, a.integer("offerWithin"))) {
          continue;
        }
        final List<Unit> facilities =
            t.getMatches(
                u ->
                    u.isOwnedBy(nation)
                        && types.contains(u.getType().getName())
                        && t.getUnits().stream().noneMatch(s -> u.equals(s.getInPort())));
        if (!facilities.isEmpty()) {
          out.computeIfAbsent(t, k -> new ArrayList<>()).addAll(facilities);
        }
      }
    }
    return out;
  }

  /** Whether a land unit of a player at war with {@code nation} is within {@code n} land zones. */
  public static boolean enemyLandUnitWithin(
      final GameData data, final GamePlayer nation, final Territory zone, final int n) {
    Set<Territory> frontier = Set.of(zone);
    final Set<Territory> seen = new HashSet<>(frontier);
    for (int step = 0; step <= n; step++) {
      for (final Territory t : frontier) {
        if (t.anyUnitsMatch(
            Matches.unitIsLand()
                .and(Matches.unitIsNotInfrastructure())
                .and(u -> data.getRelationshipTracker().isAtWar(nation, u.getOwner())))) {
          return true;
        }
      }
      final Set<Territory> next = new HashSet<>();
      for (final Territory t : frontier) {
        for (final Territory nb : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
          if (seen.add(nb)) {
            next.add(nb);
          }
        }
      }
      frontier = next;
    }
    return false;
  }

  /** The end of the Combat Phase: the player whose turn it is may destroy its facilities. */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer player = bridge.getGamePlayer();
    final List<Ability> abilities = Abilities.of(player, KIND);
    if (abilities.isEmpty()) {
      return;
    }
    final Map<Territory, List<Unit>> candidates = candidates(data, player);
    if (candidates.isEmpty()) {
      return;
    }
    final Player remote = bridge.getRemotePlayer(player);
    if (remote == null) {
      return;
    }
    final String name = abilities.get(0).name();
    final String question =
        player.getName().replace('_', ' ')
            + ": destroy any of these facilities ("
            + name
            + ")? A destroyed facility is removed from the board and cannot be repaired.";
    final Collection<Unit> chosen = remote.chooseFacilitiesToDestroy(player, question, candidates);
    if (chosen == null || chosen.isEmpty()) {
      return;
    }
    destroy(bridge, player, name, candidates, chosen);
  }

  /** Removes those of {@code chosen} that are among {@code candidates}. */
  static void destroy(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final String name,
      final Map<Territory, List<Unit>> candidates,
      final Collection<Unit> chosen) {
    final CompositeChange change = new CompositeChange();
    for (final Map.Entry<Territory, List<Unit>> e : candidates.entrySet()) {
      final List<Unit> here = e.getValue().stream().filter(chosen::contains).toList();
      if (here.isEmpty()) {
        continue;
      }
      change.add(ChangeFactory.removeUnits(e.getKey(), here));
      bridge
          .getHistoryWriter()
          .startEvent(
              player.getName()
                  + " destroys "
                  + String.join(", ", here.stream().map(u -> u.getType().getName()).toList())
                  + " in "
                  + e.getKey().getName()
                  + " ("
                  + name
                  + ")",
              here);
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }
}
