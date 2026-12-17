package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.NationFall;
import games.strategy.triplea.delegate.Objectives;
import games.strategy.triplea.delegate.TerritoryEffectHelper;
import games.strategy.triplea.delegate.VictoryPoints;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * What a land zone is worth to the AI for winning the game, beyond its income (e.g. Global War 1936
 * rules 3.1 to 3.4 and 1.7.7), in IPP a turn, so that it adds to a zone's production. On only where
 * victory points are in use ({@link VictoryPoints#inUse}).
 *
 * <ul>
 *   <li>A victory point is worth {@link #VP_EARLY} until {@link #RISE} rounds before the first game
 *       end roll, rising to {@link #VP_LATE} at it: income matters more early, points at the end.
 *   <li>A victory city is worth its victory points.
 *   <li>Each land zone of the player's own strategic objectives is worth the objective's points
 *       over the number of zones it needs.
 *   <li>The targets of the player's war plan (aiWarPlanTargets) of wars that are on or due are
 *       worth {@link #TARGET} each.
 *   <li>A Game End Capital is worth a victory point to take from an Enemy while the player's
 *       Alliance leads on points (a quicker end keeps the lead), and to hold, its own or an
 *       Alliance member's, while it trails (to keep the game going).
 *   <li>Surrounding: an enemy land zone beside an enemy city that is not yet surrounded (one with a
 *       territory effect for when it is surrounded, or the capital a nation falls without) is worth
 *       {@link #SURROUND} of the city's worth, shared among the zones around it still to take;
 *       double around a capital whose surrounding makes its nation fall (France's Paris).
 * </ul>
 */
public final class ProWarAims {
  public static final double VP_EARLY = 3;
  public static final double VP_LATE = 20;
  static final int RISE = 4;
  public static final double TARGET = 6;
  public static final double SURROUND = .5;
  private static final int CACHE_LIMIT = 256;

  private static final Map<List<Object>, Map<Territory, Double>> cache = new ConcurrentHashMap<>();

  private ProWarAims() {}

  public static boolean inUse(final GameState data) {
    return VictoryPoints.inUse(data);
  }

  /** What {@code t} is worth to {@code player} for winning, in IPP a turn; 0 when not in use. */
  public static double value(final GameData data, final GamePlayer player, final Territory t) {
    if (t.isWater() || !inUse(data)) {
      return 0;
    }
    return worth(data, player).getOrDefault(t, 0.0) + surroundValue(data, player, t);
  }

  /** What a victory point is worth now, in IPP a turn. */
  public static double vpWorth(final GameState data) {
    final OptionalInt first = firstEndRound(data);
    if (first.isEmpty()) {
      return VP_EARLY;
    }
    final int round = data.getSequence().getRound();
    final int from = first.getAsInt() - RISE;
    if (round <= from) {
      return VP_EARLY;
    }
    if (round >= first.getAsInt()) {
      return VP_LATE;
    }
    return VP_EARLY + (VP_LATE - VP_EARLY) * (round - from) / RISE;
  }

  private static OptionalInt firstEndRound(final GameState data) {
    for (int round = 1; round <= 200; round++) {
      if (VictoryPoints.target(data, round).isPresent()) {
        return OptionalInt.of(round);
      }
    }
    return OptionalInt.empty();
  }

  /** The worth of each land zone that does not depend on who holds the zones around it. */
  static Map<Territory, Double> worth(final GameData data, final GamePlayer player) {
    if (cache.size() > CACHE_LIMIT) {
      cache.clear();
    }
    final List<Object> key =
        List.of(System.identityHashCode(data), player, data.getSequence().getRound());
    return cache.computeIfAbsent(key, k -> compute(data, player));
  }

  private static Map<Territory, Double> compute(final GameData data, final GamePlayer player) {
    final double vp = vpWorth(data);
    final Map<Territory, Double> out = new HashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater()) {
        continue;
      }
      final int points =
          TerritoryAttachment.get(t).map(TerritoryAttachment::getVictoryCity).orElse(0);
      if (points > 0) {
        out.merge(t, points * vp, Double::sum);
      }
    }
    for (final Objectives.Objective o : Objectives.of(player)) {
      if (o.isAbility() || o.points() <= 0 || Objectives.isLost(o)) {
        continue;
      }
      final List<Territory> zones = Objectives.aimZones(data, o);
      final int needed = Objectives.aimCount(data, o);
      if (zones.isEmpty() || needed <= 0) {
        continue;
      }
      for (final Territory t : zones) {
        if (!t.isWater()) {
          out.merge(t, o.points() * vp / needed, Double::sum);
        }
      }
    }
    for (final Territory t : ProWarPlans.targets(data, player)) {
      if (!t.isWater()) {
        out.merge(t, TARGET, Double::sum);
      }
    }
    final int lead = lead(data, player);
    if (lead != 0) {
      for (final Territory t : endCapitals(data)) {
        final Optional<GamePlayer> original =
            TerritoryAttachment.get(t).flatMap(TerritoryAttachment::getOriginalOwner);
        if (original.isEmpty()) {
          continue;
        }
        final GamePlayer o = original.get();
        if ((lead > 0 && player.isAtWar(o))
            || (lead < 0 && (o.equals(player) || player.isAllied(o)))) {
          out.merge(t, vp, Double::sum);
        }
      }
    }
    return out;
  }

  /**
   * 1 when the player's Alliance leads alone on victory points, -1 when another leads, 0 when tied
   * for first or it has no Alliance of two or more.
   */
  public static int lead(final GameState data, final GamePlayer player) {
    final Map<String, Integer> points = VictoryPoints.byAlliance(data);
    final Optional<String> mine =
        data.getAllianceTracker().getAlliancesPlayerIsIn(player).stream()
            .filter(points::containsKey)
            .findFirst();
    if (mine.isEmpty()) {
      return 0;
    }
    final int own = points.get(mine.get());
    final int best =
        points.entrySet().stream()
            .filter(e -> !e.getKey().equals(mine.get()))
            .mapToInt(Map.Entry::getValue)
            .max()
            .orElse(0);
    return Integer.compare(own, best);
  }

  private static List<Territory> endCapitals(final GameState data) {
    final Set<String> names =
        Arrays.stream(Properties.getGameEndCapitals(data.getProperties()).split(":"))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toSet());
    final List<Territory> out = new ArrayList<>();
    for (final String name : names) {
      final Territory t = data.getMap().getTerritoryOrNull(name);
      if (t != null) {
        out.add(t);
      }
    }
    return out;
  }

  /** The value of {@code t}, an enemy land zone, for surrounding the enemy cities beside it. */
  public static double surroundValue(
      final GameData data, final GamePlayer player, final Territory t) {
    if (t.getOwner().isNull() || !player.isAtWar(t.getOwner())) {
      return 0;
    }
    double value = 0;
    for (final Territory city : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
      final GamePlayer owner = city.getOwner();
      if (owner.isNull() || !player.isAtWar(owner)) {
        continue;
      }
      final boolean fallCapital = isFallCapital(owner, city);
      if (!fallCapital
          && (!TerritoryEffectHelper.canBeSurrounded(city)
              || TerritoryEffectHelper.isSurrounded(city))) {
        continue;
      }
      final long toTake =
          data.getMap().getNeighbors(city, Matches.territoryIsLand()).stream()
              .filter(n -> n.getOwner().isNull() || !owner.isAtWar(n.getOwner()))
              .count();
      if (toTake == 0) {
        continue;
      }
      final double cityWorth =
          TerritoryAttachment.getProduction(city) + worth(data, player).getOrDefault(city, 0.0);
      value += SURROUND * cityWorth / toTake * (fallCapital ? 2 : 1);
    }
    return value;
  }

  /** Whether {@code owner} falls when its enemies surround {@code t} (e.g. France and Paris). */
  private static boolean isFallCapital(final GamePlayer owner, final Territory t) {
    final PlayerAttachment pa = PlayerAttachment.get(owner);
    return pa != null
        && NationFall.hasFallRules(owner)
        && !NationFall.hasFallen(owner)
        && pa.getSurrendersWithout().contains(t);
  }

  /**
   * Whether the AI should storm {@code t} only with good odds: an enemy city that can be surrounded
   * and is not yet (rule 1.7.7), where victory points are in use. Not a target of the player's war
   * plan (aiWarPlanTargets, {@link ProWarPlans#targets}): the plan's pace comes first (Warsaw in
   * the round after the war on Poland opens).
   */
  public static boolean waitsToSurround(final GamePlayer player, final Territory t) {
    return !t.isWater()
        && inUse(t.getData())
        && !t.getOwner().isNull()
        && player.isAtWar(t.getOwner())
        && TerritoryEffectHelper.canBeSurrounded(t)
        && !TerritoryEffectHelper.isSurrounded(t)
        && !ProWarPlans.targets(t.getData(), player).contains(t);
  }
}
