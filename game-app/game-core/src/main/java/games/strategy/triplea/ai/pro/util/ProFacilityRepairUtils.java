package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.NamedAttachable;
import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.RepairRule;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.Constants;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.CityBombing;
import games.strategy.triplea.delegate.Matches;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.triplea.java.collections.IntegerMap;

/**
 * Which damaged facilities the AI repairs when a repair only raises production from the next turn
 * ("Production Capacity Fixed At Start Of Turn", e.g. Global War 1936 rule 13.2.1).
 *
 * <p>Factories are repaired, best production regained per PU first, while the player's production
 * is less than the units it could buy, spending at most half its PUs on them; a repair that gives
 * back no production (a factory useless while damaged, repaired only in part) is skipped. Other
 * damaged facilities (bases, ports) are then repaired in full where that costs at most a quarter of
 * the PUs left.
 */
public final class ProFacilityRepairUtils {
  private ProFacilityRepairUtils() {}

  /** Planned repairs: damage points to repair per unit, with the rule to repair them by. */
  public record Repair(Unit unit, RepairRule rule, int points) {}

  /** The repairs {@code player} should make with {@code pus}, in the order to make them. */
  public static List<Repair> plan(final GameState data, final GamePlayer player, final int pus) {
    final List<Repair> repairs = new ArrayList<>();
    if (player.getRepairFrontier() == null || pus <= 0) {
      return repairs;
    }
    final Map<UnitType, RepairRule> rules = new HashMap<>();
    for (final RepairRule rule : player.getRepairFrontier().getRules()) {
      final NamedAttachable result = rule.getAnyResultKey();
      if (result instanceof UnitType type
          && rule.getResults().getInt(type) == 1
          && costInPus(data, rule.getCosts()) == 1) {
        rules.putIfAbsent(type, rule);
      }
    }
    int production = 0;
    final Map<Unit, Territory> factories = new LinkedHashMap<>();
    final Map<Unit, Territory> others = new LinkedHashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isOwnedBy(player)) {
        continue;
      }
      production +=
          UnitUtils.getProductionPotentialOfTerritory(t.getUnits(), t, player, true, true);
      for (final Unit u :
          t.getMatches(
              Matches.unitIsOwnedBy(player).and(Matches.unitHasTakenSomeBombingUnitDamage()))) {
        if (rules.containsKey(u.getType())) {
          (Matches.unitCanProduceUnits().test(u) ? factories : others).put(u, t);
        }
      }
    }
    int left = pus;
    final int cheapest = cheapestUnit(data, player);
    final int wanted = cheapest > 0 ? pus / cheapest : 0;
    int budget = pus / 2;
    final List<Unit> byValue = new ArrayList<>(factories.keySet());
    byValue.sort(
        Comparator.comparingDouble(
                (Unit u) ->
                    -(double) (productionAt(u, 0) - productionAt(u, u.getUnitDamage()))
                        / u.getUnitDamage())
            .thenComparing(u -> u.getId().toString()));
    for (final Unit u : byValue) {
      if (production >= wanted || budget <= 0) {
        break;
      }
      final int damage = u.getUnitDamage();
      final int points = Math.min(damage, budget);
      final int gain = productionAt(u, damage - points) - productionAt(u, damage);
      if (gain <= 0) {
        continue;
      }
      repairs.add(new Repair(u, rules.get(u.getType()), points));
      budget -= points;
      left -= points;
      production += gain;
    }
    final List<Unit> cheapestFirst = new ArrayList<>(others.keySet());
    cheapestFirst.sort(
        Comparator.comparingInt(Unit::getUnitDamage).thenComparing(u -> u.getId().toString()));
    for (final Unit u : cheapestFirst) {
      final int damage = u.getUnitDamage();
      if (CityBombing.isCity(u)) {
        // a city's repair gives back no IPP (rule 10.6.2): only keep it from its maximum damage
        final int left20 = u.getUnitAttachment().getMaxDamage() - damage;
        final int points =
            Math.min(damage, Math.min(CityBombing.DAMAGE_PER_IPP - left20 + 1, left / 4));
        if (left20 <= CityBombing.DAMAGE_PER_IPP && points > 0) {
          repairs.add(new Repair(u, rules.get(u.getType()), points));
          left -= points;
        }
        continue;
      }
      if (damage <= left / 4) {
        repairs.add(new Repair(u, rules.get(u.getType()), damage));
        left -= damage;
      }
    }
    return repairs;
  }

  /** What a factory produces with {@code damage}, ignoring technology. */
  static int productionAt(final Unit unit, final int damage) {
    final UnitAttachment ua = unit.getUnitAttachment();
    if (ua.getMaxOperationalDamage() >= 0 && damage > ua.getMaxOperationalDamage()) {
      return 0;
    }
    return Math.max(0, ua.getCanProduceXUnits() - damage);
  }

  private static int cheapestUnit(final GameState data, final GamePlayer player) {
    if (player.getProductionFrontier() == null) {
      return 0;
    }
    // units: upgrades (e.g. Global War 1936 rule 8.4) take no production
    return player.getProductionFrontier().getRules().stream()
        .filter(
            r ->
                r.getAnyResultKey() instanceof UnitType type
                    && type.getUnitAttachment().getUpgradesTo() == null)
        .mapToInt((ProductionRule r) -> costInPus(data, r.getCosts()))
        .filter(cost -> cost > 0)
        .min()
        .orElse(0);
  }

  private static int costInPus(final GameState data, final IntegerMap<Resource> costs) {
    final Resource pus = data.getResourceList().getResourceOptional(Constants.PUS).orElse(null);
    return pus == null ? 0 : costs.getInt(pus);
  }
}
