package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.PortAttacks;
import games.strategy.triplea.delegate.battle.ScrambleLogic;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Port attacks ({@link PortAttacks}) for the AI: aircraft left over after combat movement that can
 * fly there and back attack ships in port when they should destroy more than they lose.
 */
@UtilityClass
public final class ProPortAttacks {

  /** What a hit on a ship that only damages it is worth. */
  private static final double DAMAGE_VALUE = 3;

  /** How much more than it should lose an attack should destroy. */
  private static final double MARGIN = 2;

  /** An attack: {@code gain} is what it should destroy less what it should lose. */
  private record Plan(List<Unit> aircraft, double gain) {}

  /** Attacks by aircraft that have not moved, each from within half its range. */
  public static void attack(
      final GameData data,
      final GamePlayer player,
      final IntegerMap<UnitType> values,
      final IMoveDelegate moveDel) {
    if (!PortAttacks.inUse(data)) {
      return;
    }
    final Map<Unit, Territory> available = new LinkedHashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u :
          t.getMatches(
              Matches.unitIsOwnedBy(player)
                  .and(PortAttacks::canAttack)
                  .and(Matches.unitHasNotMoved())
                  .and(unit -> !unit.getWasInCombat()))) {
        available.put(u, t);
      }
    }
    if (available.isEmpty()) {
      return;
    }
    // enemies first, then those it may attack at peace (rule 15.5, Operation Catapult)
    final List<Territory> seas =
        data.getMap().getTerritories().stream()
            .filter(s -> !PortAttacks.facilities(data, player, s, available.keySet()).isEmpty())
            .sorted(
                Comparator.comparing(
                    s ->
                        PortAttacks.facilities(data, player, s, available.keySet())
                            .values()
                            .stream()
                            .noneMatch(land -> land.getOwner().isAtWar(player))))
            .toList();
    for (final Territory sea : seas) {
      if (PortAttacks.facilities(data, player, sea, available.keySet()).isEmpty()) {
        continue;
      }
      final Map<Unit, Route> routes = routes(data, player, sea, available);
      final Optional<Plan> plan = plan(data, player, values, sea, routes.keySet());
      if (plan.isEmpty()) {
        continue;
      }
      final Map<Territory, List<Unit>> byStart = new LinkedHashMap<>();
      for (final Unit u : plan.get().aircraft()) {
        byStart.computeIfAbsent(available.remove(u), k -> new ArrayList<>()).add(u);
      }
      ProLogger.info(
          player.getName() + " attacks ships in port from " + sea + ": " + plan.get().aircraft());
      for (final List<Unit> units : byStart.values()) {
        final Optional<String> error =
            moveDel.performMove(new MoveDescription(units, routes.get(units.get(0))));
        if (error.isPresent()) {
          ProLogger.warn("Could not attack ships in port with " + units + ": " + error);
        }
      }
    }
  }

  /** The routes of the aircraft in reach of {@code sea}, not those already there. */
  private static Map<Unit, Route> routes(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final Map<Unit, Territory> available) {
    final Map<Unit, Route> routes = new LinkedHashMap<>();
    available.forEach(
        (u, from) -> {
          final BigDecimal half = u.getMovementLeft().divide(BigDecimal.valueOf(2));
          if (from.equals(sea)
              || data.getMap().getDistance(from, sea) > half.intValue()
              || (from.isWater() && from.getMatches(Matches.unitIsCarrier()).isEmpty())) {
            return;
          }
          data.getMap()
              .getRouteForUnits(
                  from, sea, ProMatches.territoryCanFlyOver(data, player, true), List.of(u), player)
              .filter(route -> route.getMovementCost(u).compareTo(half) <= 0)
              .ifPresent(route -> routes.put(u, route));
        });
    return routes;
  }

  /** Whether {@code player}'s aircraft in {@code sea} that did not move should attack from it. */
  public static boolean shouldAttackFrom(
      final GameData data,
      final GamePlayer player,
      final IntegerMap<UnitType> values,
      final Territory sea) {
    final List<Unit> aircraft =
        sea.getMatches(
            Matches.unitIsOwnedBy(player)
                .and(PortAttacks::canAttack)
                .and(Matches.unitHasNotMoved()));
    return !sea.anyUnitsMatch(Matches.enemyUnit(player))
        && plan(data, player, values, sea, aircraft)
            // they all attack
            .filter(plan -> plan.aircraft().size() == aircraft.size())
            .isPresent();
  }

  /** The facility with the most valuable ships that {@code aircraft} can hit. */
  public static Unit target(
      final GamePlayer player,
      final Map<Unit, Territory> facilities,
      final Collection<Unit> aircraft,
      final IntegerMap<UnitType> values) {
    return facilities.entrySet().stream()
        .min(
            Comparator.<Map.Entry<Unit, Territory>>comparingInt(
                    e ->
                        -PortAttacks.ships(player, e.getKey(), e.getValue()).stream()
                            .filter(
                                ship ->
                                    aircraft.stream().anyMatch(a -> PortAttacks.canHit(a, ship)))
                            .mapToInt(ship -> values.getInt(ship.getType()))
                            .sum())
                .thenComparing(e -> e.getKey().getId().toString()))
        .orElseThrow()
        .getKey();
  }

  private static Optional<Plan> plan(
      final GameData data,
      final GamePlayer player,
      final IntegerMap<UnitType> values,
      final Territory sea,
      final Collection<Unit> aircraft) {
    final Map<Unit, Territory> facilities = PortAttacks.facilities(data, player, sea, aircraft);
    if (facilities.isEmpty()) {
      return Optional.empty();
    }
    final Unit facility = target(player, facilities, aircraft, values);
    final Territory land = facilities.get(facility);
    final List<Unit> ships = PortAttacks.ships(player, facility, land);
    final Set<Unit> fighters = defendingFighters(data, player, sea, land);
    // the strongest first; seaplanes only where their hits should count
    final List<Unit> usable =
        aircraft.stream()
            .filter(a -> hitsCount(a, ships))
            .sorted(
                Comparator.comparingInt((Unit a) -> -a.getUnitAttachment().getAttack(player))
                    .thenComparing(a -> a.getId().toString()))
            .toList();
    Plan best = null;
    for (int i = 1; i <= usable.size(); i++) {
      final List<Unit> attackers = usable.subList(0, i);
      final double gain =
          expectedGain(data, player, values, attackers, fighters, ships)
              - expectedLoss(data, values, attackers, fighters, facility, land);
      if (gain >= MARGIN && (best == null || gain > best.gain())) {
        best = new Plan(List.copyOf(attackers), gain);
      }
    }
    return Optional.ofNullable(best);
  }

  private static boolean hitsCount(final Unit aircraft, final List<Unit> ships) {
    final List<Unit> hittable =
        ships.stream().filter(s -> PortAttacks.canHit(aircraft, s)).toList();
    return hittable.size() == ships.size() || hittable.stream().anyMatch(Matches.unitCanEvade());
  }

  /** The fighters the defender could send. */
  private static Set<Unit> defendingFighters(
      final GameData data, final GamePlayer player, final Territory sea, final Territory land) {
    final Set<Unit> fighters =
        new HashSet<>(
            land.getMatches(
                Matches.unitCanIntercept().and(u -> PortAttacks.mayAttack(player, u.getOwner()))));
    fighters.addAll(
        scramblers(data, player, sea, owner -> defends(player, land.getOwner(), owner)));
    return fighters;
  }

  private static boolean defends(
      final GamePlayer player, final GamePlayer defender, final GamePlayer owner) {
    return PortAttacks.mayAttack(player, owner)
        && (owner.equals(defender) || owner.isAllied(defender));
  }

  /** The fighters the defender could scramble into {@code sea} against {@code player}. */
  static Set<Unit> scramblers(final GameData data, final GamePlayer player, final Territory sea) {
    return scramblers(data, player, sea, owner -> owner.isAtWar(player));
  }

  private static Set<Unit> scramblers(
      final GameData data,
      final GamePlayer player,
      final Territory sea,
      final Predicate<GamePlayer> opponents) {
    final Set<Unit> fighters = new HashSet<>();
    if (ScrambleLogic.isByBase(data)) {
      final ScrambleLogic logic = new ScrambleLogic(data, player, sea).against(opponents);
      for (final ScrambleLogic.BaseKind kind : logic.baseKinds(sea)) {
        logic
            .scramblers(sea, kind)
            .values()
            .forEach(
                bases ->
                    bases.getSecond().stream()
                        .filter(Matches.unitCanIntercept())
                        .limit(ScrambleLogic.getMaxScrambleCount(bases.getFirst()))
                        .forEach(fighters::add));
      }
    }
    return fighters;
  }

  private static double expectedLoss(
      final GameData data,
      final IntegerMap<UnitType> values,
      final List<Unit> attackers,
      final Set<Unit> fighters,
      final Unit facility,
      final Territory land) {
    double hits =
        fighters.stream().mapToInt(u -> u.getUnitAttachment().getDefense(u.getOwner())).sum();
    if (!Matches.unitIsAtMaxDamageOrNotCanBeDamaged(land).test(facility)) {
      hits += attackers.size() * facility.getUnitAttachment().getAttackAa(facility.getOwner());
    }
    return Math.min(1, hits / data.getDiceSides() / attackers.size())
        * attackers.stream().mapToInt(u -> values.getInt(u.getType())).sum();
  }

  /**
   * Fighters hit fighters first. Target Selection hits sink the ship most worth it; the defender
   * spreads the others over ships that they only damage, then loses its cheapest.
   */
  private static double expectedGain(
      final GameData data,
      final GamePlayer player,
      final IntegerMap<UnitType> values,
      final List<Unit> attackers,
      final Set<Unit> fighters,
      final List<Unit> ships) {
    double fighterHits = 0;
    double chosenHits = 0;
    double otherHits = 0;
    for (final Unit u : attackers) {
      final double attack = u.getUnitAttachment().getAttack(player);
      if (Matches.unitCanIntercept().test(u)) {
        fighterHits += attack / data.getDiceSides();
      } else {
        final double chosen = Math.min(attack, u.getUnitAttachment().getTargetSelection());
        chosenHits += chosen / data.getDiceSides();
        otherHits += (attack - chosen) / data.getDiceSides();
      }
    }
    final double onFighters = Math.min(fighterHits, fighters.size());
    otherHits += fighterHits - onFighters;
    double gain =
        onFighters
            * fighters.stream().mapToInt(u -> values.getInt(u.getType())).average().orElse(0);
    // what each hit should be worth, in the order the defender takes them
    final List<Double> hits = new ArrayList<>();
    for (final Unit ship : ships) {
      for (int i = hitPointsLeft(ship); i > 1; i--) {
        hits.add(DAMAGE_VALUE);
      }
    }
    ships.stream().map(s -> (double) values.getInt(s.getType())).sorted().forEach(hits::add);
    final double bestPerHit =
        ships.stream()
            .mapToDouble(s -> (double) values.getInt(s.getType()) / hitPointsLeft(s))
            .max()
            .orElse(0);
    gain += Math.min(chosenHits, hits.size()) * bestPerHit;
    double left = Math.min(otherHits, hits.size() - chosenHits);
    for (final double value : hits) {
      if (left <= 0) {
        break;
      }
      gain += Math.min(1, left) * value;
      left--;
    }
    return gain;
  }

  private static int hitPointsLeft(final Unit ship) {
    return Math.max(1, ship.getUnitAttachment().getHitPoints() - ship.getHits());
  }
}
