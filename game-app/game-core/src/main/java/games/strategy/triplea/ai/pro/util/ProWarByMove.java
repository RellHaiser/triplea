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
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The AI's wars declared by moving in ({@link WarByMove}). Before it plans its combat moves it may
 * attack one nation that way, out of the territories next to it, where it is clearly stronger; the
 * plan then goes on with the war. A war its plan has due may also open by a landing, from its
 * transports beside the zone. It never pays for a war, and leaves the units that face an enemy
 * already at war where they are, and makes no war on a nation it may still Annex from.
 */
public final class ProWarByMove {
  /** The least estimated strength difference to attack with (50 is even). */
  private static final double STRONG_ENOUGH = 80;

  private static final double CHANCE_PER_ROUND = .1;
  private static final double CHANCE_AT_WAR = .5;

  /**
   * A player with a war plan: the chance a turn of attacking a neutral its plan does not list (from
   * {@link ProWarPlans#UNPLANNED_FROM}), the estimate it needs, and the least production of the
   * land zone.
   */
  private static final double UNPLANNED_CHANCE = .2;

  private static final double UNPLANNED_STRONG_ENOUGH = 90;
  private static final int UNPLANNED_PRODUCTION = 2;

  private ProWarByMove() {}

  private record Attack(Territory target, List<Unit> units, double value, List<Landing> landings) {
    Attack(final Territory target, final List<Unit> units, final double value) {
      this(target, units, value, List.of());
    }
  }

  /**
   * A land unit landing from {@code transport} in {@code sea}: loaded there from {@code from}
   * (null: already aboard), the transport first moving in from {@code transportFrom} (null: it is
   * there).
   */
  private record Landing(
      Unit unit,
      @Nullable Territory from,
      Territory sea,
      Unit transport,
      @Nullable Territory transportFrom) {}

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

  /**
   * A player with a war plan ({@link ProWarPlans}) opens every planned war that is due, each where
   * the attack's estimate is good enough, and now and then, late in the game, one on a neutral its
   * plan does not list; returns whether it moved.
   */
  private static boolean declarePlanned(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    final int round = data.getSequence().getRound();
    boolean unplanned =
        round >= ProWarPlans.UNPLANNED_FROM && AiRandom.get().nextDouble() < UNPLANNED_CHANCE;
    boolean moved = false;
    // each war opened may change the next
    for (int i = 0; i < 10; i++) {
      final Map<PoliticalActionAttachment, Attack> best = new LinkedHashMap<>();
      final Map<PoliticalActionAttachment, Boolean> planned = new LinkedHashMap<>();
      for (final Map.Entry<Territory, WarByMove.Entry> e :
          openTargets(data, player).entrySet().stream()
              .sorted(Comparator.comparing(e -> e.getKey().getName()))
              .toList()) {
        final PoliticalActionAttachment action = e.getValue().action();
        final double needed;
        if (ProWarPlans.of(action).isPresent()) {
          final Optional<Double> due = ProWarPlans.neededEstimate(data, player, action);
          if (due.isEmpty()) {
            continue;
          }
          needed = due.get();
        } else if (unplanned
            && ProUtils.isNeutralPlayer(e.getValue().target())
            && TerritoryAttachment.getProduction(e.getKey()) >= UNPLANNED_PRODUCTION) {
          needed = UNPLANNED_STRONG_ENOUGH;
        } else {
          continue;
        }
        planned.put(action, ProWarPlans.of(action).isPresent());
        attackOn(
                data,
                player,
                Set.of(e.getValue().target()),
                e.getKey(),
                needed,
                planned.get(action))
            .ifPresent(a -> best.merge(action, a, (x, y) -> y.value() > x.value() ? y : x));
      }
      final Optional<Map.Entry<PoliticalActionAttachment, Attack>> chosen =
          best.entrySet().stream()
              .sorted(
                  Comparator.comparing(
                          (Map.Entry<PoliticalActionAttachment, Attack> e) ->
                              !planned.get(e.getKey()))
                      .thenComparingDouble(e -> -e.getValue().value())
                      .thenComparing(e -> e.getValue().target().getName()))
              .filter(e -> perform(e.getValue(), moveDel))
              .findFirst();
      if (chosen.isEmpty()) {
        break;
      }
      moved = true;
      ProLogger.info(
          player.getName()
              + (planned.get(chosen.get().getKey()) ? " opens its planned war: " : " attacks: ")
              + chosen.get().getKey().getName());
      if (!planned.get(chosen.get().getKey())) {
        unplanned = false;
      }
    }
    return moved;
  }

  /** The targets of {@link #targets} it may open a war on now. */
  private static Map<Territory, WarByMove.Entry> openTargets(
      final GameData data, final GamePlayer player) {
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
    return targets;
  }

  /** Declares at most one war, by the moves that open it; returns whether it did. */
  private static boolean declare(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    if (ProWarPlans.hasPlan(player)) {
      return declarePlanned(data, player, moveDel);
    }
    final Map<Territory, WarByMove.Entry> targets = openTargets(data, player);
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
                attackOn(
                        data,
                        player,
                        Set.of(e.getValue().target()),
                        e.getKey(),
                        STRONG_ENOUGH,
                        false)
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

  /**
   * The fewest units next to {@code target}, and then (if {@code byLanding}) landing on it, that
   * are strong enough to take it, if any are.
   */
  private static Optional<Attack> attackOn(
      final GameData data,
      final GamePlayer player,
      final Set<GamePlayer> enemies,
      final Territory target,
      final double strongEnough,
      final boolean byLanding) {
    final List<Unit> ready = ready(data, player, target);
    final List<Unit> defenders =
        target.getMatches(
            Matches.unitIsOwnedByAnyOf(enemies).and(Matches.unitIsNotInfrastructure()));
    final List<Unit> going = new ArrayList<>();
    for (final Unit u : ready) {
      going.add(u);
      if (defenders.isEmpty()
          || ProBattleUtils.estimateStrengthDifference(target, going, defenders) >= strongEnough) {
        final int production = TerritoryAttachment.getProduction(target);
        // what it is worth for what it takes
        return Optional.of(new Attack(target, going, (production + .5) / (defenders.size() + 1)));
      }
    }
    if (!byLanding) {
      return Optional.empty();
    }
    final List<Landing> landings = new ArrayList<>();
    for (final Landing l : landings(data, player, target, ready)) {
      going.add(l.unit());
      landings.add(l);
      if (ProBattleUtils.estimateStrengthDifference(target, going, defenders) >= strongEnough) {
        final int production = TerritoryAttachment.getProduction(target);
        return Optional.of(
            new Attack(target, going, (production + .5) / (defenders.size() + 1), landings));
      }
    }
    return Optional.empty();
  }

  /**
   * The landings {@code player} may make on {@code target} in this combat move: its land units
   * aboard its transports in a sea zone beside it, then units loaded there, from its land zones
   * beside that sea zone that face no enemy, onto its transports there or empty ones a sea zone
   * away; none of {@code taken}, and none by a sea zone with an enemy's units in it.
   */
  private static List<Landing> landings(
      final GameData data,
      final GamePlayer player,
      final Territory target,
      final Collection<Unit> taken) {
    final Comparator<Territory> byName = Comparator.comparing(Territory::getName);
    final Comparator<Unit> strongestFirst =
        Comparator.comparingInt((Unit u) -> -u.getUnitAttachment().getAttack(player))
            .thenComparing(u -> u.getType().getName());
    final Set<Unit> used = new HashSet<>(taken);
    final List<Landing> out = new ArrayList<>();
    for (final Territory sea :
        data.getMap().getNeighbors(target, Matches.territoryIsWater()).stream()
            .sorted(byName)
            .toList()) {
      if (sea.anyUnitsMatch(Matches.enemyUnit(player))) {
        continue;
      }
      // each transport, with where it starts
      final Map<Unit, Territory> transports = new LinkedHashMap<>();
      sea.getMatches(Matches.unitIsOwnedBy(player).and(Matches.unitIsSeaTransport()))
          .forEach(tr -> transports.put(tr, sea));
      for (final Territory near :
          data.getMap().getNeighbors(sea, Matches.territoryIsWater()).stream()
              .sorted(byName)
              .toList()) {
        near.getMatches(
                Matches.unitIsOwnedBy(player)
                    .and(Matches.unitIsSeaTransport())
                    .and(tr -> tr.getTransporting().isEmpty())
                    .and(Matches.unitHasEnoughMovementForRoute(new Route(near, sea))))
            .forEach(tr -> transports.putIfAbsent(tr, near));
      }
      final Map<Unit, Territory> loadable = new LinkedHashMap<>();
      for (final Territory from :
          data.getMap().getNeighbors(sea, Matches.territoryIsLand()).stream()
              .sorted(byName)
              .toList()) {
        if (from.equals(target) || !from.isOwnedBy(player) || facesEnemy(data, player, from)) {
          continue;
        }
        from
            .getMatches(
                ProMatches.unitCanBeMovedAndIsOwnedLand(player, true)
                    .and(Matches.unitIsNotInfrastructure())
                    .and(u -> u.getUnitAttachment().getAttack(player) > 0)
                    .and(u -> u.getUnitAttachment().getTransportCost() > 0)
                    .and(Matches.unitHasEnoughMovementForRoute(new Route(from, sea))))
            .stream()
            .filter(u -> !used.contains(u))
            .sorted(strongestFirst)
            .forEach(u -> loadable.put(u, from));
      }
      final List<Unit> order = loadable.keySet().stream().sorted(strongestFirst).toList();
      final List<Unit> left = new ArrayList<>(order);
      for (final Map.Entry<Unit, Territory> t : transports.entrySet()) {
        final Unit transport = t.getKey();
        final boolean there = t.getValue().equals(sea);
        int room =
            transport.getUnitAttachment().getTransportCapacity(player)
                - transport.getTransporting().stream()
                    .mapToInt(u -> u.getUnitAttachment().getTransportCost())
                    .sum();
        if (there) {
          for (final Unit u : transport.getTransporting()) {
            if (u.isOwnedBy(player) && u.getUnitAttachment().getAttack(player) > 0 && used.add(u)) {
              out.add(new Landing(u, null, sea, transport, null));
            }
          }
        }
        for (final Iterator<Unit> it = left.iterator(); it.hasNext(); ) {
          final Unit u = it.next();
          final int cost = u.getUnitAttachment().getTransportCost();
          if (cost <= room && used.add(u)) {
            room -= cost;
            out.add(new Landing(u, loadable.get(u), sea, transport, there ? null : t.getValue()));
            it.remove();
          }
        }
      }
    }
    return out;
  }

  /** Whether land units of a player at war with {@code player} are next to {@code from}. */
  private static boolean facesEnemy(
      final GameData data, final GamePlayer player, final Territory from) {
    return data.getMap().getNeighbors(from, Matches.territoryIsLand()).stream()
        .anyMatch(Matches.territoryHasEnemyLandUnits(player));
  }

  private static boolean perform(final Attack attack, final IMoveDelegate moveDel) {
    final Set<Unit> landers = new HashSet<>();
    attack.landings().forEach(l -> landers.add(l.unit()));
    final Map<Territory, List<Unit>> byStart = new LinkedHashMap<>();
    for (final Territory from : attack.target().getData().getMap().getNeighbors(attack.target())) {
      final List<Unit> here =
          from.getMatches(u -> attack.units().contains(u) && !landers.contains(u));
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
    // the landings, by sea zone: the transports that move in first, then the loading and landing
    final Map<Territory, List<Landing>> bySea = new LinkedHashMap<>();
    attack.landings().forEach(l -> bySea.computeIfAbsent(l.sea(), s -> new ArrayList<>()).add(l));
    for (final Map.Entry<Territory, List<Landing>> e : bySea.entrySet()) {
      final int mark = moveDel.getMovesMade().size();
      final Set<Unit> movedIn = new HashSet<>();
      final List<Unit> landing = new ArrayList<>();
      Optional<String> error = Optional.empty();
      for (final Landing l : e.getValue()) {
        if (l.transportFrom() != null && movedIn.add(l.transport())) {
          error =
              moveDel.performMove(
                  new MoveDescription(
                      List.of(l.transport()), new Route(l.transportFrom(), l.sea())));
        }
        if (error.isEmpty() && l.from() != null) {
          error =
              moveDel.performMove(
                  new MoveDescription(
                      List.of(l.unit()),
                      new Route(l.from(), l.sea()),
                      Map.of(l.unit(), l.transport())));
        }
        if (error.isPresent()) {
          break;
        }
        landing.add(l.unit());
      }
      if (error.isEmpty()) {
        error =
            moveDel.performMove(
                new MoveDescription(landing, new Route(e.getKey(), attack.target())));
      }
      if (error.isPresent()) {
        ProLogger.warn("Could not land in " + attack.target() + ": " + error.get());
        // take back this sea zone's moves
        while (moveDel.getMovesMade().size() > mark) {
          moveDel.undoMove(moveDel.getMovesMade().size() - 1);
        }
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
