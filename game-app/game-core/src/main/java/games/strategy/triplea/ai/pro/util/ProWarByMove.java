package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.ai.AiRandom;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.WarByMove;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The AI's wars declared by moving in ({@link WarByMove}). Before it plans its combat moves it may
 * attack one nation that way, out of the territories next to it, where it is clearly stronger; the
 * plan then goes on with the war. It never pays for a war, and leaves the units that face an enemy
 * already at war where they are.
 */
public final class ProWarByMove {
  /** The least estimated strength difference to attack with (50 is even). */
  private static final double STRONG_ENOUGH = 80;

  private static final double CHANCE_PER_ROUND = .1;
  private static final double CHANCE_AT_WAR = .5;

  private ProWarByMove() {}

  private record Attack(Territory target, List<Unit> units, double value) {}

  /** Declares at most one war, by the moves that open it; returns whether it did. */
  public static boolean attack(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    final List<PoliticalActionAttachment> wars =
        WarByMove.available(data, player).stream()
            .filter(a -> a.getCostResources().isEmpty())
            .toList();
    if (wars.isEmpty()) {
      return false;
    }
    final boolean atWar =
        data.getPlayerList().getPlayers().stream()
            .anyMatch(
                p -> {
                  final PlayerAttachment pa = PlayerAttachment.get(p);
                  return pa != null && pa.isMajorPower() && p.isAtWar(player);
                });
    final double chance =
        atWar
            ? CHANCE_AT_WAR
            : Math.min(CHANCE_AT_WAR, CHANCE_PER_ROUND * (data.getSequence().getRound() - 1));
    if (AiRandom.get().nextDouble() >= chance) {
      return false;
    }
    return wars.stream()
        .map(war -> bestAttack(data, player, WarByMove.enemies(war, player)))
        .flatMap(Optional::stream)
        .sorted(
            Comparator.comparingDouble((Attack a) -> -a.value())
                .thenComparing(a -> a.target().getName()))
        .anyMatch(a -> perform(a, moveDel));
  }

  private static Optional<Attack> bestAttack(
      final GameData data, final GamePlayer player, final Set<GamePlayer> enemies) {
    return data.getMap().getTerritories().stream()
        .filter(Matches.territoryIsLand().and(Matches.isTerritoryOwnedByAnyOf(enemies)))
        .map(t -> attackOn(data, player, enemies, t))
        .flatMap(Optional::stream)
        .max(
            Comparator.comparingDouble(Attack::value)
                .thenComparing(a -> a.target().getName(), Comparator.reverseOrder()));
  }

  /** The fewest units next to {@code target} that are strong enough to take it, if any are. */
  private static Optional<Attack> attackOn(
      final GameData data,
      final GamePlayer player,
      final Set<GamePlayer> enemies,
      final Territory target) {
    final List<Unit> ready = new ArrayList<>();
    for (final Territory from : data.getMap().getNeighbors(target, Matches.territoryIsLand())) {
      if (facesEnemy(data, player, from)) {
        continue;
      }
      final List<Unit> here =
          from.getMatches(
              ProMatches.unitCanBeMovedAndIsOwnedLand(player, true)
                  .and(Matches.unitIsNotInfrastructure())
                  .and(u -> u.getUnitAttachment().getAttack(player) > 0)
                  .and(Matches.unitHasEnoughMovementForRoute(new Route(from, target))));
      ready.addAll(here);
    }
    ready.sort(Comparator.comparingInt(u -> -u.getUnitAttachment().getAttack(player)));
    final List<Unit> defenders =
        target.getMatches(
            Matches.unitIsOwnedByAnyOf(enemies).and(Matches.unitIsNotInfrastructure()));
    final List<Unit> going = new ArrayList<>();
    for (final Unit u : ready) {
      going.add(u);
      if (defenders.isEmpty()
          || ProBattleUtils.estimateStrengthDifference(target, going, defenders) >= STRONG_ENOUGH) {
        final int production = TerritoryAttachment.getProduction(target);
        // what it is worth for what it takes
        return Optional.of(new Attack(target, going, (production + .5) / (defenders.size() + 1)));
      }
    }
    return Optional.empty();
  }

  /** Whether land units of a player at war with {@code player} are next to {@code from}. */
  private static boolean facesEnemy(
      final GameData data, final GamePlayer player, final Territory from) {
    return data.getMap().getNeighbors(from, Matches.territoryIsLand()).stream()
        .anyMatch(Matches.territoryHasEnemyLandUnits(player));
  }

  private static boolean perform(final Attack attack, final IMoveDelegate moveDel) {
    final Map<Territory, List<Unit>> byStart = new LinkedHashMap<>();
    for (final Territory from : attack.target().getData().getMap().getNeighbors(attack.target())) {
      final List<Unit> here = from.getMatches(attack.units()::contains);
      if (!here.isEmpty()) {
        byStart.put(from, here);
      }
    }
    boolean moved = false;
    for (final Map.Entry<Territory, List<Unit>> e : byStart.entrySet()) {
      final Optional<String> error =
          moveDel.performMove(
              new MoveDescription(e.getValue(), new Route(e.getKey(), attack.target())));
      if (error.isPresent()) {
        ProLogger.warn("Could not open the war in " + attack.target() + ": " + error.get());
      } else {
        moved = true;
      }
    }
    if (moved) {
      ProLogger.info("Declared war by moving into " + attack.target());
    }
    return moved;
  }
}
