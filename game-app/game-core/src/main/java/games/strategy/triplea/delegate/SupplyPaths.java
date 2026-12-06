package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipTracker;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.CanalAttachment;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;

/**
 * Supply Paths (e.g. Global War 1936 rule 1.11), on when the property "Supply Paths" is: virtual
 * paths of land and sea zones traced from a player's home country, any distance.
 *
 * <ul>
 *   <li>By land, across borders a railroad crosses or a river joins (TerritoryAttachment railroads,
 *       rivers), into land zones held since the start of the turn.
 *   <li>By sea, from a naval facility (UnitAttachment supplyRange &gt; 0) in a land zone the path
 *       reached: the path enters a sea zone the facility faces ({@link Unit#getSeaFacing()}, or any
 *       beside it) free, then crosses up to supplyRange more sea zones (more with technology:
 *       TechAbilityAttachment supplyRangeBonus). Another facility facing a sea zone on the way
 *       refreshes the range to its own. The path lands at a facility facing the sea zone it is in,
 *       free, and goes on by land; once it has landed it crosses no more sea. Through a canal
 *       (CanalAttachment), whether or not ships may move through it, only while the canal's land
 *       territories are held since the start of the turn.
 *   <li>Held: possessed by the player, by a player that gives it its units (e.g. the British
 *       Commonwealth), or by an ally, since the start of the turn (not conquered this turn). Naval
 *       facilities must also be undamaged and the player's, such a giver's or an ally's.
 *   <li>Blockade (rule 9.4.6): three or more surface warships (UnitAttachment isSurfaceWarship) of
 *       one alliance, at war with the player, in a sea zone without surface warships at war with
 *       them close the sea zone to the player's Supply Paths, and close the player's facilities
 *       whose sea zones are all closed.
 * </ul>
 *
 * <p>APPROX (Global War 1936 until diplomacy): "controlled/Aligned nations" are TripleA allies, and
 * a rail or river border is held when the zones on both sides are (damaged railroads come with
 * strategic bombing). Interdiction (rule 12.5) does not stop a path; it may destroy what travels
 * along it.
 */
@UtilityClass
public final class SupplyPaths {

  /**
   * What a player's Supply Paths reach: land zones (home country included) and sea zones (in Naval
   * Supply), and the sea zones blockaded against the player.
   */
  public record Supply(Set<Territory> land, Set<Territory> sea, Set<Territory> blockaded) {
    public boolean reaches(final Territory t) {
      return t.isWater() ? sea.contains(t) : land.contains(t);
    }
  }

  /** A usable naval facility; its range includes the player's technology (rangeBonus). */
  private record Facility(Unit unit, Territory zone, List<Territory> seas, int rangeBonus) {
    int range() {
      return unit.getUnitAttachment().getSupplyRange() + rangeBonus;
    }
  }

  private record CacheKey(GameData data, GamePlayer player, int round, int step) {}

  private static final Map<CacheKey, Supply> cache = new HashMap<>();

  /** Whether the game traces Supply Paths. */
  public static boolean inUse(final GameState data) {
    return Properties.getSupplyPaths(data.getProperties());
  }

  /** The zones {@code player}'s Supply Paths reach now. */
  public static Supply of(final GameData data, final GamePlayer player) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    final Predicate<Territory> held =
        t ->
            !t.isWater()
                && !impassable(t)
                && friendly(data, t.getOwner(), player)
                && !tracker.wasConquered(t);
    final Set<Territory> blockaded = new HashSet<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() && isBlockaded(data, t, player)) {
        blockaded.add(t);
      }
    }
    final List<Facility> facilities = facilities(data, player, held, blockaded);
    final Map<Territory, List<Facility>> facing = new HashMap<>();
    for (final Facility f : facilities) {
      for (final Territory sea : f.seas()) {
        facing.computeIfAbsent(sea, k -> new ArrayList<>()).add(f);
      }
    }

    // by land from the home country
    final Set<Territory> land = byLand(homeCountry(data, player, held), held);

    // by sea from the facilities reached, the greatest range left in each sea zone
    final Map<Territory, Integer> range = new HashMap<>();
    final Deque<Territory> queue = new ArrayDeque<>();
    for (final Facility f : facilities) {
      if (land.contains(f.zone())) {
        for (final Territory sea : f.seas()) {
          offer(sea, f.range(), range, queue, facing, blockaded);
        }
      }
    }
    final Map<String, List<Territory>> canals = canals(data);
    while (!queue.isEmpty()) {
      final Territory sea = queue.poll();
      final int left = range.get(sea);
      if (left < 1) {
        continue;
      }
      for (final Territory next : seaNeighbours(data, sea, canals, held)) {
        offer(next, left - 1, range, queue, facing, blockaded);
      }
    }

    // landing at a facility on any sea zone reached, then by land again
    final Set<Territory> landed = new LinkedHashSet<>();
    for (final Territory sea : range.keySet()) {
      for (final Facility f : facing.getOrDefault(sea, List.of())) {
        landed.add(f.zone());
      }
    }
    land.addAll(byLand(landed, held));
    return new Supply(Set.copyOf(land), Set.copyOf(range.keySet()), Set.copyOf(blockaded));
  }

  /**
   * {@link #of}, kept for the rest of the game step: for the AI's estimates, which ask often and
   * need not see this step's moves.
   */
  public static Supply cached(final GameData data, final GamePlayer player) {
    final CacheKey key =
        new CacheKey(
            data, player, data.getSequence().getRound(), data.getSequence().getStepIndex());
    synchronized (cache) {
      final Supply known = cache.get(key);
      if (known != null) {
        return known;
      }
    }
    final Supply supply = of(data, player);
    synchronized (cache) {
      cache.keySet().removeIf(k -> k.data() == data && !k.equals(key) && k.player() == player);
      if (cache.size() > 64) {
        cache.clear(); // copies of the game made by the AI's calculations
      }
      cache.put(key, supply);
    }
    return supply;
  }

  /**
   * Whether {@code sea} is blockaded against {@code player} (rule 9.4.6): three or more surface
   * warships of one alliance at war with the player, and none at war with them.
   */
  public static boolean isBlockaded(
      final GameState data, final Territory sea, final GamePlayer player) {
    final List<Unit> warships =
        sea.getMatches(u -> u.getUnitAttachment().isSurfaceWarship() && !u.getOwner().isNull());
    if (warships.size() < 3) {
      return false;
    }
    final RelationshipTracker relationships = data.getRelationshipTracker();
    for (final String alliance : data.getAllianceTracker().getAlliances()) {
      final Set<GamePlayer> members = data.getAllianceTracker().getPlayersInAlliance(alliance);
      final List<Unit> blockaders =
          warships.stream()
              .filter(u -> members.contains(u.getOwner()))
              .filter(u -> relationships.isAtWar(u.getOwner(), player))
              .toList();
      if (blockaders.size() < 3) {
        continue;
      }
      final Set<GamePlayer> owners = new HashSet<>();
      blockaders.forEach(u -> owners.add(u.getOwner()));
      final boolean opposed =
          warships.stream()
              .anyMatch(u -> owners.stream().anyMatch(o -> relationships.isAtWar(u.getOwner(), o)));
      if (!opposed) {
        return true;
      }
    }
    return false;
  }

  private static void offer(
      final Territory sea,
      final int left,
      final Map<Territory, Integer> range,
      final Deque<Territory> queue,
      final Map<Territory, List<Facility>> facing,
      final Set<Territory> blockaded) {
    if (blockaded.contains(sea)) {
      return;
    }
    int best = left;
    for (final Facility f : facing.getOrDefault(sea, List.of())) {
      best = Math.max(best, f.range()); // refreshed
    }
    final Integer known = range.get(sea);
    if (known == null || known < best) {
      range.put(sea, best);
      queue.add(sea);
    }
  }

  private static Set<Territory> byLand(
      final Collection<Territory> from, final Predicate<Territory> held) {
    final Set<Territory> reached = new LinkedHashSet<>();
    final Deque<Territory> queue = new ArrayDeque<>();
    for (final Territory t : from) {
      if (held.test(t) && reached.add(t)) {
        queue.add(t);
      }
    }
    while (!queue.isEmpty()) {
      final Territory t = queue.poll();
      final TerritoryAttachment ta = TerritoryAttachment.get(t).orElse(null);
      if (ta == null) {
        continue;
      }
      final Set<Territory> next = new LinkedHashSet<>(ta.getRailroads());
      next.addAll(ta.getRivers());
      for (final Territory n : next) {
        if (held.test(n) && reached.add(n)) {
          queue.add(n);
        }
      }
    }
    return reached;
  }

  /** The player's home country (PlayerAttachment homeCountry, else its original territories). */
  private static Set<Territory> homeCountry(
      final GameData data, final GamePlayer player, final Predicate<Territory> held) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final Set<Territory> home = new LinkedHashSet<>();
    if (pa != null && !pa.getHomeCountry().isEmpty()) {
      home.addAll(pa.getHomeCountry());
    } else {
      for (final Territory t : data.getMap().getTerritories()) {
        if (!t.isWater()
            && OriginalOwnerTracker.getOriginalOwner(t).filter(player::equals).isPresent()) {
          home.add(t);
        }
      }
    }
    home.removeIf(held.negate());
    return home;
  }

  /** Usable naval facilities: held, undamaged, friendly and not blockaded. */
  private static List<Facility> facilities(
      final GameData data,
      final GamePlayer player,
      final Predicate<Territory> held,
      final Set<Territory> blockaded) {
    final List<Facility> out = new ArrayList<>();
    final int rangeBonus = data.getTechTracker().getSupplyRangeBonus(player);
    for (final Territory t : data.getMap().getTerritories()) {
      if (!held.test(t)) {
        continue;
      }
      for (final Unit u : t.getUnits()) {
        if (u.getUnitAttachment().getSupplyRange() <= 0
            || u.getUnitDamage() > 0
            || !Matches.unitIsNotDisabled().test(u)
            || !friendly(data, u.getOwner(), player)) {
          continue;
        }
        final List<Territory> seas =
            u.getSeaFacing().isEmpty()
                ? List.copyOf(data.getMap().getNeighbors(t, Matches.territoryIsWater()))
                : u.getSeaFacing();
        if (seas.isEmpty() || blockaded.containsAll(seas)) {
          continue;
        }
        out.add(new Facility(u, t, seas, rangeBonus));
      }
    }
    return out;
  }

  /** Canal name to the sea zones it joins. */
  private static Map<String, List<Territory>> canals(final GameData data) {
    final Map<String, List<Territory>> out = new HashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater()) {
        for (final CanalAttachment ca : CanalAttachment.get(t)) {
          out.computeIfAbsent(ca.getCanalName(), k -> new ArrayList<>()).add(t);
        }
      }
    }
    return out;
  }

  /** The sea zones a path in {@code sea} may cross into: neighbours and canals held. */
  private static Set<Territory> seaNeighbours(
      final GameData data,
      final Territory sea,
      final Map<String, List<Territory>> canals,
      final Predicate<Territory> held) {
    final Set<Territory> out =
        new LinkedHashSet<>(data.getMap().getNeighbors(sea, Matches.territoryIsWater()));
    final List<CanalAttachment> here = CanalAttachment.get(sea);
    for (final CanalAttachment ca : here) {
      out.addAll(canals.getOrDefault(ca.getCanalName(), List.of()));
    }
    out.remove(sea);
    out.removeIf(
        next ->
            here.stream()
                .filter(ca -> canals.getOrDefault(ca.getCanalName(), List.of()).contains(next))
                .anyMatch(ca -> !ca.getLandTerritories().stream().allMatch(held)));
    return out;
  }

  private static boolean impassable(final Territory t) {
    return TerritoryAttachment.get(t).map(TerritoryAttachment::getIsImpassable).orElse(false);
  }

  /** The player's own, given its units by their owner (the Commonwealth), or an ally's. */
  private static boolean friendly(
      final GameState data, final GamePlayer owner, final GamePlayer player) {
    if (owner == null || owner.isNull()) {
      return false;
    }
    if (owner.equals(player)) {
      return true;
    }
    final PlayerAttachment pa = PlayerAttachment.get(owner);
    if (pa != null && pa.getGiveUnitControl().contains(player)) {
      return true;
    }
    return data.getRelationshipTracker().isAllied(owner, player);
  }
}
