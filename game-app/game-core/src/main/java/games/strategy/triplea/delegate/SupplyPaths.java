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
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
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
 * <p>"Controlled/Aligned nations" are TripleA allies and the nations the player Controls ({@link
 * Control}). APPROX: a rail or river border is held when the zones on both sides are (damaged
 * railroads come with strategic bombing). Interdiction (rule 12.5) does not stop a path; it may
 * destroy what travels along it.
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
    // by air between bases (e.g. Global War 1936 rule 3.3, Impero Italiano)
    final Set<Territory> reached =
        ObjectiveBonuses.airHops(data, player, land, held, t -> byLand(List.of(t), held));
    return new Supply(Set.copyOf(reached), Set.copyOf(range.keySet()), Set.copyOf(blockaded));
  }

  /**
   * Where a delivery along a Supply Path arrives (e.g. Global War 1936 rule 12.4's Lend-lease): its
   * destination land zone, the sea zones it crosses in order (empty by land) and, after a sea
   * crossing, the sea zone it lands from.
   */
  public record Delivery(Territory destination, List<Territory> seas) {
    public Optional<Territory> lastSea() {
      return seas.isEmpty() ? Optional.empty() : Optional.of(seas.get(seas.size() - 1));
    }
  }

  /**
   * The sea zones, in order, of {@code player}'s cheapest Supply Path to land zone {@code target}
   * (e.g. the one least exposed to interdiction, Global War 1936 rule 12.5): entering a sea zone
   * costs {@code seaCost}, moving from one sea zone to the next {@code stepCost} as well. An empty
   * list when the path needs no sea; empty when no Supply Path reaches {@code target}.
   */
  public static Optional<List<Territory>> cheapestSeaRoute(
      final GameData data,
      final GamePlayer player,
      final Territory target,
      final ToDoubleFunction<Territory> seaCost,
      final ToDoubleBiFunction<Territory, Territory> stepCost) {
    final Predicate<Territory> held = held(data, player);
    final Set<Territory> land = byLand(homeCountry(data, player, held), held);
    // a path by land, or by air between bases, which cannot be interdicted (e.g. Global War 1936
    // rule 3.3, Impero Italiano)
    if (land.contains(target)
        || ObjectiveBonuses.airHops(data, player, land, held, t -> byLand(List.of(t), held))
            .contains(target)) {
      return Optional.of(List.of());
    }
    final Set<Territory> blockaded = blockaded(data, player);
    final List<Facility> facilities = facilities(data, player, held, blockaded);
    final Map<Territory, List<Facility>> facing = facing(facilities);
    // the sea zones from which landing at a facility leads on by land to the target
    final Map<Territory, Optional<Territory>> landsAtTarget = new HashMap<>();
    final Function<Territory, Optional<Territory>> landing =
        sea ->
            landsAtTarget.computeIfAbsent(
                sea,
                k ->
                    facing.getOrDefault(k, List.of()).stream()
                            .anyMatch(
                                f ->
                                    ObjectiveBonuses.airHops(
                                            data,
                                            player,
                                            byLand(List.of(f.zone()), held),
                                            held,
                                            t -> byLand(List.of(t), held))
                                        .contains(target))
                        ? Optional.of(target)
                        : Optional.empty());
    return cheapest(data, land, facilities, facing, blockaded, held, landing, seaCost, stepCost)
        .map(Delivery::seas);
  }

  /**
   * Lend-lease (e.g. Global War 1936 rule 12.4): {@code sender}'s cheapest Supply Path from its
   * Home Country to the first land zone of {@code recipient}'s Home Country that the recipient
   * possesses, priced as in {@link #cheapestSeaRoute}; empty when there is none.
   *
   * <ul>
   *   <li>The path crosses no land zone of the recipient's Home Country before its destination.
   *   <li>Its last naval facility, beside the sea zone it lands from, may be the recipient's (in
   *       the recipient's Home Country, held since the start of the turn, undamaged, and not
   *       blockaded against the recipient); every other facility is held as for any Supply Path.
   *   <li>{@code naval}: naval units are not delivered by land, so the path must land straight at a
   *       facility in the recipient's Home Country, from the sea zone the unit is delivered to.
   *   <li>{@code rangeBonus}: extra range for every facility (e.g. Germany's Condor Legion).
   * </ul>
   */
  public static Optional<Delivery> lendLeaseRoute(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final boolean naval,
      final int rangeBonus,
      final ToDoubleFunction<Territory> seaCost,
      final ToDoubleBiFunction<Territory, Territory> stepCost) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    final PlayerAttachment recipientAttachment = PlayerAttachment.get(recipient);
    final Set<Territory> destinations = new LinkedHashSet<>();
    if (recipientAttachment != null) {
      final Set<Territory> zones = new LinkedHashSet<>(recipientAttachment.getHomeCountry());
      // e.g. Global War 1936 rule 15.5 (Canadian Industrial Capacity)
      zones.addAll(HomeCountryAlso.lendLeaseZones(data, sender, recipient));
      for (final Territory t : zones) {
        if (!t.isWater() && t.isOwnedBy(recipient) && !impassable(t) && !tracker.wasConquered(t)) {
          destinations.add(t);
        }
      }
    }
    return deliveryRoute(
        data, sender, recipient, destinations, naval, rangeBonus, seaCost, stepCost);
  }

  /**
   * As {@link #lendLeaseRoute}, to the first of {@code destinations} (land zones the recipient
   * possesses) reached instead of the recipient's Home Country (e.g. Global War 1936 rule 15.1: the
   * Condor Legion goes to a land zone the Spanish Nationalists possess).
   */
  public static Optional<Delivery> deliveryRoute(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final Set<Territory> destinations,
      final boolean naval,
      final int rangeBonus,
      final ToDoubleFunction<Territory> seaCost,
      final ToDoubleBiFunction<Territory, Territory> stepCost) {
    if (destinations.isEmpty()) {
      return Optional.empty();
    }
    final Predicate<Territory> held = held(data, sender);
    final Predicate<Territory> transit = held.and(t -> !destinations.contains(t));
    // rule 1.12: open roads join land zones for Lend-lease, as railroads do
    final Map<Territory, Set<Territory>> roads = SpecialProduction.openRoads(data);
    final Set<Territory> land = byLand(homeCountry(data, sender, transit), transit, roads);
    if (!naval) {
      for (final Territory t : land) {
        final Optional<Territory> next = nextByLand(t, destinations, roads);
        if (next.isPresent()) {
          return Optional.of(new Delivery(next.get(), List.of()));
        }
      }
    }
    final Set<Territory> blockaded = blockaded(data, sender);
    final List<Facility> facilities = new ArrayList<>();
    for (final Facility f : facilities(data, sender, transit, blockaded)) {
      facilities.add(new Facility(f.unit(), f.zone(), f.seas(), f.rangeBonus() + rangeBonus));
    }
    final Map<Territory, List<Facility>> facing = facing(facilities);
    // the recipient's facilities in its Home Country, by the sea zones they face
    final Map<Territory, Territory> receiving = new HashMap<>();
    for (final Territory t : destinations) {
      for (final Unit u : t.getUnits()) {
        if (u.getUnitAttachment().getSupplyRange() <= 0
            || u.getUnitDamage() > 0
            || !Matches.unitIsNotDisabled().test(u)
            || !(u.isOwnedBy(recipient) || friendly(data, u.getOwner(), sender))) {
          continue;
        }
        final List<Territory> seas =
            u.getSeaFacing().isEmpty()
                ? List.copyOf(data.getMap().getNeighbors(t, Matches.territoryIsWater()))
                : u.getSeaFacing();
        if (seas.stream().allMatch(sea -> isBlockaded(data, sea, recipient))) {
          continue;
        }
        seas.forEach(sea -> receiving.putIfAbsent(sea, t));
      }
    }
    final Map<Territory, Optional<Territory>> known = new HashMap<>();
    final Function<Territory, Optional<Territory>> landing =
        sea ->
            known.computeIfAbsent(
                sea,
                k -> {
                  if (receiving.containsKey(k)) {
                    return Optional.of(receiving.get(k));
                  }
                  if (naval) {
                    return Optional.empty();
                  }
                  for (final Facility f : facing.getOrDefault(k, List.of())) {
                    for (final Territory t : byLand(List.of(f.zone()), transit, roads)) {
                      final Optional<Territory> next = nextByLand(t, destinations, roads);
                      if (next.isPresent()) {
                        return next;
                      }
                    }
                  }
                  return Optional.empty();
                });
    // rule 15.6: canals the sender may pass for this recipient while a neutral possesses them
    final Set<Territory> canalLand = openCanals(data, sender, recipient);
    return cheapest(
        data,
        land,
        facilities,
        facing,
        blockaded,
        canalLand.isEmpty() ? held : held.or(canalLand::contains),
        landing,
        seaCost,
        stepCost);
  }

  /**
   * The land zones of the canals {@code sender}'s Lend-lease to {@code recipient} may pass through
   * (PlayerAttachment lendLeaseCanals, "recipient:canal:nation") while the nation, not at war with
   * the sender and not Controlled, possesses all of them (e.g. Global War 1936 rule 15.6: the USSR
   * to the Spanish Republicans through the Turkish Straits while Turkey is a Non-controlled
   * neutral).
   */
  private static Set<Territory> openCanals(
      final GameData data, final GamePlayer sender, final GamePlayer recipient) {
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    final Set<Territory> out = new HashSet<>();
    if (pa == null) {
      return out;
    }
    for (final String entry : pa.getLendLeaseCanals()) {
      final String[] parts = entry.split(":");
      if (parts.length != 3 || !parts[0].equals(recipient.getName())) {
        continue;
      }
      final GamePlayer nation = data.getPlayerList().getPlayerId(parts[2]);
      if (nation == null
          || sender.isAtWar(nation)
          || Control.controller(data, nation).isPresent()) {
        continue;
      }
      for (final Territory t : data.getMap().getTerritories()) {
        for (final CanalAttachment ca : CanalAttachment.get(t)) {
          if (ca.getCanalName().equals(parts[1])
              && ca.getLandTerritories().stream().allMatch(l -> l.isOwnedBy(nation))) {
            out.addAll(ca.getLandTerritories());
          }
        }
      }
    }
    return out;
  }

  /** A land zone of {@code destinations} a railroad, river or {@code roads} joins to {@code t}. */
  private static Optional<Territory> nextByLand(
      final Territory t,
      final Set<Territory> destinations,
      final Map<Territory, Set<Territory>> roads) {
    for (final Territory n : roads.getOrDefault(t, Set.of())) {
      if (destinations.contains(n)) {
        return Optional.of(n);
      }
    }
    final TerritoryAttachment ta = TerritoryAttachment.get(t).orElse(null);
    if (ta == null) {
      return Optional.empty();
    }
    for (final Territory n : ta.getRailroads()) {
      if (destinations.contains(n)) {
        return Optional.of(n);
      }
    }
    for (final Territory n : ta.getRivers()) {
      if (destinations.contains(n)) {
        return Optional.of(n);
      }
    }
    return Optional.empty();
  }

  /**
   * The cheapest path by sea from the facilities in {@code land} to a sea zone where {@code
   * landing} gives a destination (Dijkstra over sea zones and the range left in each).
   */
  private static Optional<Delivery> cheapest(
      final GameData data,
      final Set<Territory> land,
      final List<Facility> facilities,
      final Map<Territory, List<Facility>> facing,
      final Set<Territory> blockaded,
      final Predicate<Territory> held,
      final Function<Territory, Optional<Territory>> landing,
      final ToDoubleFunction<Territory> seaCost,
      final ToDoubleBiFunction<Territory, Territory> stepCost) {
    record Node(Territory sea, int left, double cost, @Nullable Node previous) {}
    final PriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingDouble(Node::cost));
    for (final Facility f : facilities) {
      if (land.contains(f.zone())) {
        for (final Territory sea : f.seas()) {
          if (!blockaded.contains(sea)) {
            queue.add(
                new Node(sea, refreshed(sea, f.range(), facing), seaCost.applyAsDouble(sea), null));
          }
        }
      }
    }
    final Map<Territory, Map<Integer, Double>> best = new HashMap<>();
    final Map<String, List<Territory>> canals = canals(data);
    while (!queue.isEmpty()) {
      final Node n = queue.poll();
      final Map<Integer, Double> known = best.computeIfAbsent(n.sea(), k -> new HashMap<>());
      if (known.containsKey(n.left())) {
        continue;
      }
      known.put(n.left(), n.cost());
      final Optional<Territory> destination = landing.apply(n.sea());
      if (destination.isPresent()) {
        final Deque<Territory> route = new ArrayDeque<>();
        for (Node at = n; at != null; at = at.previous()) {
          route.addFirst(at.sea());
        }
        return Optional.of(new Delivery(destination.get(), List.copyOf(route)));
      }
      if (n.left() < 1) {
        continue;
      }
      for (final Territory next : seaNeighbours(data, n.sea(), canals, held)) {
        if (blockaded.contains(next)) {
          continue;
        }
        final int left = refreshed(next, n.left() - 1, facing);
        if (best.getOrDefault(next, Map.of()).containsKey(left)) {
          continue;
        }
        queue.add(
            new Node(
                next,
                left,
                n.cost() + seaCost.applyAsDouble(next) + stepCost.applyAsDouble(n.sea(), next),
                n));
      }
    }
    return Optional.empty();
  }

  /** Land zones {@code player}'s Supply Paths may cross: held since the start of the turn. */
  private static Predicate<Territory> held(final GameData data, final GamePlayer player) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    return t ->
        !t.isWater()
            && !impassable(t)
            && friendly(data, t.getOwner(), player)
            && !tracker.wasConquered(t);
  }

  private static Set<Territory> blockaded(final GameData data, final GamePlayer player) {
    final Set<Territory> blockaded = new HashSet<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() && isBlockaded(data, t, player)) {
        blockaded.add(t);
      }
    }
    return blockaded;
  }

  private static Map<Territory, List<Facility>> facing(final List<Facility> facilities) {
    final Map<Territory, List<Facility>> facing = new HashMap<>();
    for (final Facility f : facilities) {
      for (final Territory sea : f.seas()) {
        facing.computeIfAbsent(sea, k -> new ArrayList<>()).add(f);
      }
    }
    return facing;
  }

  /** The range left in {@code sea}: {@code left}, or more where a facility faces it. */
  private static int refreshed(
      final Territory sea, final int left, final Map<Territory, List<Facility>> facing) {
    int best = left;
    for (final Facility f : facing.getOrDefault(sea, List.of())) {
      best = Math.max(best, f.range());
    }
    return best;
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
    return byLand(from, held, Map.of());
  }

  private static Set<Territory> byLand(
      final Collection<Territory> from,
      final Predicate<Territory> held,
      final Map<Territory, Set<Territory>> roads) {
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
      next.addAll(roads.getOrDefault(t, Set.of()));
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

  /**
   * The player's own, given its units by their owner (the Commonwealth), an ally's, or a neutral's
   * the player's diplomacy lets it trace Supply Paths through ({@link Diplomacy#supplies}).
   */
  public static boolean friendly(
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
    return data.getRelationshipTracker().isAllied(owner, player)
        || Control.controls(data, player, owner)
        || Diplomacy.supplies(data, owner, player)
        || CivilWar.opensFacilities(data, owner, player);
  }
}
