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
import games.strategy.triplea.delegate.MinorAlignments;
import games.strategy.triplea.delegate.Treaties;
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
 * already at war where they are, and makes no war on a nation it may still Annex from.
 */
public final class ProWarByMove {
  /** The least estimated strength difference to attack with (50 is even). */
  private static final double STRONG_ENOUGH = 80;

  private static final double CHANCE_PER_ROUND = .1;
  private static final double CHANCE_AT_WAR = .5;

  private ProWarByMove() {}

  private record Attack(Territory target, List<Unit> units, double value) {}

  /**
   * Annexes what it may, then declares at most one war, by the moves that open it; returns whether
   * it moved.
   */
  public static boolean attack(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    final boolean annexed = annex(data, player, moveDel);
    return declare(data, player, moveDel) || annexed;
  }

  /**
   * Every Annexation it may make (rule 5.6), each by the weakest land unit next to the zone, or
   * else by a landing from a transport beside it.
   */
  private static boolean annex(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    boolean moved = false;
    // each Annexation may use up an attempt that others share
    for (int i = 0; i < 10; i++) {
      final List<Territory> annexable =
          targets(data, player).entrySet().stream()
              .filter(e -> WarByMove.annexes(e.getValue().action()))
              .map(Map.Entry::getKey)
              .sorted(Comparator.comparing(Territory::getName))
              .toList();
      final boolean done =
          annexable.stream()
              .anyMatch(
                  t ->
                      weakest(data, player, t)
                          .map(a -> perform(a, moveDel))
                          .orElseGet(() -> land(data, player, t, moveDel)));
      if (!done) {
        break;
      }
      moved = true;
    }
    return moved;
  }

  /**
   * A landing on {@code target} by its weakest land unit able to go: one carried by a transport of
   * {@code player} in a sea zone beside it, or else one loaded onto an empty transport there from a
   * land zone beside that sea zone (an Annexation over the sea, such as Italy's of Albania).
   */
  private static boolean land(
      final GameData data,
      final GamePlayer player,
      final Territory target,
      final IMoveDelegate moveDel) {
    final Comparator<Unit> weakestFirst =
        Comparator.comparingInt((Unit u) -> u.getUnitAttachment().getAttack(player))
            .thenComparing(u -> u.getType().getName());
    for (final Territory sea :
        data.getMap().getNeighbors(target, Matches.territoryIsWater()).stream()
            .sorted(Comparator.comparing(Territory::getName))
            .toList()) {
      final List<Unit> transports =
          sea.getMatches(Matches.unitIsOwnedBy(player).and(Matches.unitIsSeaTransport()));
      // units already aboard
      final List<Unit> aboard =
          transports.stream()
              .flatMap(tr -> tr.getTransporting().stream())
              .filter(u -> u.getUnitAttachment().getAttack(player) > 0)
              .sorted(weakestFirst)
              .toList();
      for (final Unit u : aboard) {
        if (moveDel
            .performMove(new MoveDescription(List.of(u), new Route(sea, target)))
            .isEmpty()) {
          ProLogger.info("Landed in " + target + " to Annex");
          return true;
        }
      }
      // an empty transport, loaded from beside the sea zone
      for (final Unit transport :
          transports.stream().filter(tr -> tr.getTransporting().isEmpty()).toList()) {
        for (final Territory from :
            data.getMap().getNeighbors(sea, Matches.territoryIsLand()).stream()
                .sorted(Comparator.comparing(Territory::getName))
                .toList()) {
          if (from.equals(target)) {
            continue;
          }
          final List<Unit> ready =
              from
                  .getMatches(
                      ProMatches.unitCanBeMovedAndIsOwnedLand(player, true)
                          .and(Matches.unitIsNotInfrastructure())
                          .and(u -> u.getUnitAttachment().getAttack(player) > 0)
                          .and(u -> u.getUnitAttachment().getTransportCost() > 0)
                          .and(Matches.unitHasEnoughMovementForRoute(new Route(from, sea))))
                  .stream()
                  .sorted(weakestFirst)
                  .toList();
          for (final Unit u : ready) {
            if (moveDel
                .performMove(
                    new MoveDescription(List.of(u), new Route(from, sea), Map.of(u, transport)))
                .isPresent()) {
              continue;
            }
            if (moveDel
                .performMove(new MoveDescription(List.of(u), new Route(sea, target)))
                .isEmpty()) {
              ProLogger.info("Loaded and landed in " + target + " to Annex");
              return true;
            }
            // could not land: take the loading back
            moveDel.undoMove(moveDel.getMovesMade().size() - 1);
            break;
          }
        }
      }
    }
    return false;
  }

  private static Optional<Attack> weakest(
      final GameData data, final GamePlayer player, final Territory target) {
    return ready(data, player, target).stream()
        .min(
            Comparator.comparingInt((Unit u) -> u.getUnitAttachment().getAttack(player))
                .thenComparing(u -> u.getType().getName()))
        .map(u -> new Attack(target, List.of(u), 1));
  }

  /**
   * The land territories a combat move into would make a war (or Annexation) it may make now, that
   * no treaty forbids, with what it would make.
   */
  private static Map<Territory, WarByMove.Entry> targets(
      final GameData data, final GamePlayer player) {
    final Set<PoliticalActionAttachment> available =
        Set.copyOf(
            WarByMove.available(data, player).stream()
                .filter(a -> a.getCostResources().isEmpty())
                .toList());
    final Map<Territory, WarByMove.Entry> out = new LinkedHashMap<>();
    if (available.isEmpty()) {
      return out;
    }
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() || Treaties.forbids(data, player, t) != null) {
        continue;
      }
      WarByMove.into(data, player, t)
          .filter(e -> available.contains(e.action()))
          .ifPresent(e -> out.put(t, e));
    }
    return out;
  }

  /** Declares at most one war, by the moves that open it; returns whether it did. */
  private static boolean declare(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    final Map<Territory, WarByMove.Entry> targets = targets(data, player);
    // never a war on a nation it may still Annex from (in a later turn, or once a treaty is
    // signed), nor on one whose other land zones would join an enemy (a warlord attacked by CCP
    // Aligns with KMT, rule 4.9)
    targets
        .values()
        .removeIf(
            e ->
                WarByMove.annexes(e.action())
                    || WarByMove.annexable(data, player, e.target())
                    || (MinorAlignments.alignsAgainst(data, e.target(), player)
                        && landZones(data, e.target()) > 1));
    if (targets.isEmpty()) {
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
    // the best target of each war, the best of them first
    final Map<PoliticalActionAttachment, Attack> best = new LinkedHashMap<>();
    targets.entrySet().stream()
        .sorted(Comparator.comparing(e -> e.getKey().getName()))
        .forEach(
            e ->
                attackOn(data, player, Set.of(e.getValue().target()), e.getKey())
                    .ifPresent(
                        a ->
                            best.merge(
                                e.getValue().action(),
                                a,
                                (x, y) -> y.value() > x.value() ? y : x)));
    return best.values().stream()
        .sorted(
            Comparator.comparingDouble((Attack a) -> -a.value())
                .thenComparing(a -> a.target().getName()))
        .anyMatch(a -> perform(a, moveDel));
  }

  private static long landZones(final GameData data, final GamePlayer nation) {
    return data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && t.isOwnedBy(nation))
        .count();
  }

  /** {@code player}'s land units next to {@code target} that may move in, the strongest first. */
  private static List<Unit> ready(
      final GameData data, final GamePlayer player, final Territory target) {
    final List<Unit> ready = new ArrayList<>();
    for (final Territory from : data.getMap().getNeighbors(target, Matches.territoryIsLand())) {
      if (facesEnemy(data, player, from)) {
        continue;
      }
      ready.addAll(
          from.getMatches(
              ProMatches.unitCanBeMovedAndIsOwnedLand(player, true)
                  .and(Matches.unitIsNotInfrastructure())
                  .and(u -> u.getUnitAttachment().getAttack(player) > 0)
                  .and(Matches.unitHasEnoughMovementForRoute(new Route(from, target)))));
    }
    ready.sort(Comparator.comparingInt(u -> -u.getUnitAttachment().getAttack(player)));
    return ready;
  }

  /** The fewest units next to {@code target} that are strong enough to take it, if any are. */
  private static Optional<Attack> attackOn(
      final GameData data,
      final GamePlayer player,
      final Set<GamePlayer> enemies,
      final Territory target) {
    final List<Unit> ready = ready(data, player, target);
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
      ProLogger.info("Moved into " + attack.target() + " to declare war or Annex");
    }
    return moved;
  }
}
