package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Narrow crossings (e.g. Global War 1936 rule 1.9): a line across sea zones between two land
 * territories (TerritoryAttachment narrowCrossing, given on both of them), with the number of units
 * that may cross it.
 *
 * <ul>
 *   <li>Units with UnitAttachment narrowCrossing cross it as if the territories were neighbours, in
 *       non-combat movement into a territory the player or an ally holds. Those with "assault" also
 *       cross it in combat movement, into a territory of a player at war with the player, in an
 *       amphibious assault (they count as amphibious attackers), unless coastal artillery (any unit
 *       with UnitAttachment coastalDefense) is there.
 *   <li>The crossing is the units' whole move: they must not have moved this turn, and they use all
 *       their movement. Never by Strategic Rail Movement, never on a transport.
 *   <li>A crossing takes at most its capacity of the player's units each Player Turn, both ways and
 *       in both movement phases together.
 *   <li>It is closed to a player while a sea zone its line touches holds units at war with the
 *       player: surface warships (UnitAttachment isSurfaceWarship), submarines (canEvade) not
 *       submerged, or aircraft on Maritime Air Patrol ({@link AirPatrol}).
 *   <li>Coastal artillery at a crossing (in one of its territories, guarding a sea zone the line
 *       touches; {@link BorderDefenses#guards}) fires at each surface ship of a player at war with
 *       its owner that passes the line (TerritoryAttachment narrowCrossingPassage: a move between
 *       two sea zones on its opposite sides), hitting on its coastalDefense strength, at most its
 *       coastalDefense shots each Player Turn. It also interdicts Supply Paths passing the line
 *       ({@link Interdiction}).
 * </ul>
 *
 * <p>APPROX (Global War 1936): ships scrambling out of or going into port do not yet pass a line.
 */
@UtilityClass
public final class NarrowCrossings {

  /** A narrow crossing seen from {@code from}: the land territory across, and its line's seas. */
  public record Crossing(Territory from, Territory to, int capacity, List<Territory> seas) {
    /** The same for both directions. */
    public String key() {
      return from.getName().compareTo(to.getName()) < 0
          ? from.getName() + "|" + to.getName()
          : to.getName() + "|" + from.getName();
    }

    public Crossing reversed() {
      return new Crossing(to, from, capacity, seas);
    }
  }

  /** Whether the map has narrow crossings. */
  public static boolean inUse(final GameState data) {
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isWater()
          && TerritoryAttachment.get(t)
              .map(ta -> !ta.getNarrowCrossings().isEmpty())
              .orElse(false)) {
        return true;
      }
    }
    return false;
  }

  /** The narrow crossings from {@code from}. */
  public static List<Crossing> from(final Territory from) {
    final TerritoryAttachment ta = TerritoryAttachment.get(from).orElse(null);
    if (ta == null || ta.getNarrowCrossings().isEmpty()) {
      return List.of();
    }
    final GameState data = from.getData();
    final List<Crossing> out = new ArrayList<>();
    for (final String entry : ta.getNarrowCrossings()) {
      final String[] s = entry.split(":");
      final List<Territory> seas = new ArrayList<>();
      for (int i = 2; i < s.length; i++) {
        seas.add(data.getMap().getTerritoryOrThrow(s[i]));
      }
      out.add(
          new Crossing(
              from,
              data.getMap().getTerritoryOrThrow(s[0]),
              Integer.parseInt(s[1]),
              List.copyOf(seas)));
    }
    return out;
  }

  /** Every narrow crossing on the map, once each. */
  public static List<Crossing> all(final GameState data) {
    final List<Crossing> out = new ArrayList<>();
    final Set<String> seen = new HashSet<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater()) {
        continue;
      }
      for (final Crossing c : from(t)) {
        if (seen.add(c.key())) {
          out.add(c);
        }
      }
    }
    return out;
  }

  /** The narrow crossing from {@code from} to {@code to}, if there is one. */
  public static Optional<Crossing> between(final Territory from, final Territory to) {
    return from(from).stream().filter(c -> c.to().equals(to)).findFirst();
  }

  /**
   * The narrow crossing a route takes: one from its start to its end, both land territories, over
   * nothing but sea zones (or nothing at all) in between.
   */
  public static Optional<Crossing> crossed(final Route route) {
    if (route.getStart().isWater() || route.getEnd().isWater() || route.numberOfSteps() < 1) {
      return Optional.empty();
    }
    for (final Territory t : route.getMiddleSteps()) {
      if (!t.isWater()) {
        return Optional.empty();
      }
    }
    return between(route.getStart(), route.getEnd());
  }

  /** The route a move across {@code crossing} is made along: straight from side to side. */
  public static Route route(final Crossing crossing) {
    return new Route(crossing.from(), crossing.to());
  }

  /** Whether {@code unit} may cross narrow crossings, in combat movement or otherwise. */
  public static boolean canCross(final Unit unit, final boolean combat) {
    final String how = unit.getUnitAttachment().getNarrowCrossing();
    return how != null && (!combat || how.equals("assault"));
  }

  /** The units in the sea zones of {@code crossing} that close it to {@code player}. */
  public static List<Unit> blockers(
      final GameState data, final Crossing crossing, final GamePlayer player) {
    final List<Unit> out = new ArrayList<>();
    for (final Territory sea : crossing.seas()) {
      out.addAll(
          sea.getMatches(
              u ->
                  data.getRelationshipTracker().isAtWar(u.getOwner(), player)
                      && (u.getUnitAttachment().isSurfaceWarship()
                          || AirPatrol.isOnPatrol(u)
                          || (u.getUnitAttachment().getCanEvade() && !u.getSubmerged()))));
    }
    return out;
  }

  /**
   * The player's units that crossed each narrow crossing this Player Turn: {@code earlier} (moves
   * of earlier phases, by key) and this phase's {@code moves}.
   */
  public static IntegerMap<String> used(
      final Map<String, Integer> earlier, final Collection<UndoableMove> moves) {
    final IntegerMap<String> out = new IntegerMap<>();
    earlier.forEach(out::add);
    for (final UndoableMove m : moves) {
      if (m.getNarrowCrossing() != null) {
        out.add(m.getNarrowCrossing(), m.getUnits().size());
      }
    }
    return out;
  }

  /** The units the player may still move across {@code crossing} this Player Turn. */
  public static int left(
      final GameData data, final Crossing crossing, final Collection<UndoableMove> moves) {
    final Map<String, Integer> earlier =
        data.getMoveDelegate() instanceof MoveDelegate md ? md.getNarrowCrossingsUsed() : Map.of();
    return Math.max(0, crossing.capacity() - used(earlier, moves).getInt(crossing.key()));
  }

  /**
   * Why {@code units} may not cross {@code crossing} now; null when they may. {@code left}: the
   * units that may still cross it this Player Turn.
   */
  public static @Nullable String error(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Crossing crossing,
      final boolean combat,
      final int left) {
    if (units.isEmpty()) {
      return "No units";
    }
    for (final Unit u : units) {
      if (!u.isOwnedBy(player)) {
        return "Only your own units may cross a narrow crossing";
      }
      if (!canCross(u, combat)) {
        return combat
            ? u.getType().getName() + " may not attack across a narrow crossing"
            : u.getType().getName() + " may not cross a narrow crossing";
      }
      if (u.getAlreadyMoved().signum() != 0
          || !u.hasMovementLeft()
          || NationFall.onlyInto(player.getData(), u).isPresent()) {
        return "Units crossing a narrow crossing must not have moved this turn";
      }
      if (u.getTransportedBy() != null) {
        return "Units crossing a narrow crossing may not be on a transport";
      }
    }
    if (units.size() > left) {
      return left == 0
          ? "No more units may cross this narrow crossing this turn"
          : "Only " + left + " more units may cross this narrow crossing this turn";
    }
    final List<Unit> blockers = blockers(data, crossing, player);
    if (!blockers.isEmpty()) {
      return "Enemy units close this narrow crossing: " + MyFormatter.unitsToTextNoOwner(blockers);
    }
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    if (tracker.hasPendingNonBombingBattle(crossing.from())) {
      return "Cannot move units out of battle zone";
    }
    final Territory to = crossing.to();
    if (combat) {
      if (!data.getRelationshipTracker().isAtWar(player, to.getOwner())) {
        return "Units attack across a narrow crossing only into a territory at war with you";
      }
      if (to.anyUnitsMatch(u -> u.getUnitAttachment().getCoastalDefenseShots() > 0)) {
        return "Coastal artillery in " + to.getName() + " prevents an attack across";
      }
    } else {
      if (!data.getRelationshipTracker().isAllied(player, to.getOwner())) {
        return "Units cross a narrow crossing in non-combat movement only into your or an ally's"
            + " territory";
      }
      if (to.anyUnitsMatch(Matches.enemyUnit(player))) {
        return "Enemy units are in " + to.getName();
      }
    }
    return null;
  }

  /**
   * The coastal artillery at {@code crossing} that may fire at {@code player}'s ships: in one of
   * its territories, guarding a sea zone its line touches, owned by a player at war with {@code
   * player}.
   */
  public static List<Unit> coastalArtillery(
      final GameState data, final Crossing crossing, final GamePlayer player) {
    final List<Unit> out = new ArrayList<>();
    for (final Territory land : List.of(crossing.from(), crossing.to())) {
      for (final Unit u :
          land.getMatches(
              u ->
                  u.getUnitAttachment().getCoastalDefenseShots() > 0
                      && data.getRelationshipTracker().isAtWar(u.getOwner(), player))) {
        if (crossing.seas().stream().anyMatch(sea -> BorderDefenses.guards(u, land, sea))) {
          out.add(u);
        }
      }
    }
    return out;
  }

  /**
   * The narrow crossings whose line a move from sea zone {@code a} to sea zone {@code b} passes.
   */
  public static List<Crossing> passed(final GameState data, final Territory a, final Territory b) {
    final List<Crossing> out = new ArrayList<>();
    final Set<String> seen = new HashSet<>();
    for (final Territory land : data.getMap().getNeighbors(a)) {
      if (land.isWater()) {
        continue;
      }
      addPassed(land, a, b, out, seen);
    }
    for (final Territory land : data.getMap().getNeighbors(b)) {
      if (!land.isWater()) {
        addPassed(land, a, b, out, seen);
      }
    }
    return out;
  }

  private static void addPassed(
      final Territory land,
      final Territory a,
      final Territory b,
      final List<Crossing> out,
      final Set<String> seen) {
    final TerritoryAttachment ta = TerritoryAttachment.get(land).orElse(null);
    if (ta == null) {
      return;
    }
    for (final String entry : ta.getNarrowCrossingPassages()) {
      final String[] s = entry.split(":");
      final boolean matches =
          (s[1].equals(a.getName()) && s[2].equals(b.getName()))
              || (s[1].equals(b.getName()) && s[2].equals(a.getName()));
      if (matches) {
        final Territory other = land.getData().getMap().getTerritoryOrThrow(s[0]);
        between(land, other).filter(c -> seen.add(c.key())).ifPresent(out::add);
      }
    }
  }

  /** The passes of narrow crossing lines along {@code route}: each crossing, once per step. */
  public static List<Crossing> passed(final GameState data, final Route route) {
    final List<Crossing> out = new ArrayList<>();
    final List<Territory> all = route.getAllTerritories();
    for (int i = 1; i < all.size(); i++) {
      if (all.get(i - 1).isWater() && all.get(i).isWater()) {
        out.addAll(passed(data, all.get(i - 1), all.get(i)));
      }
    }
    return out;
  }

  /** Surface ships: naval units that are not submarines. */
  public static boolean isSurfaceShip(final Unit unit) {
    final UnitAttachment ua = unit.getUnitAttachment();
    return ua.isSea() && !ua.getCanEvade();
  }

  /**
   * Coastal artillery fire at {@code ships}, now at the end of {@code route}, for each narrow
   * crossing line the route passed: each coastal artillery at the crossing, at war with the ships'
   * owner, fires once at each surface ship while it has shots left this Player Turn ({@code shots}
   * counts them, by unit id). A hit damages a ship that can take one more, and sinks any other with
   * its cargo. Returns whether any shot was fired.
   */
  public static boolean fireAtPassingShips(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Route route,
      final Collection<Unit> ships,
      final Map<String, Integer> shots) {
    final GameData data = bridge.getData();
    final List<Crossing> passes = passed(data, route);
    if (passes.isEmpty()) {
      return false;
    }
    final Territory at = route.getEnd();
    final Set<Unit> targets = new LinkedHashSet<>();
    for (final Unit u : ships) {
      if (isSurfaceShip(u) && at.getUnitCollection().contains(u)) {
        targets.add(u);
      }
    }
    if (targets.isEmpty()) {
      return false;
    }
    boolean fired = false;
    final IntegerMap<Unit> hits = new IntegerMap<>();
    final Set<Unit> sunk = new LinkedHashSet<>();
    for (final Crossing crossing : passes) {
      for (final Unit artillery : coastalArtillery(data, crossing, player)) {
        final UnitAttachment ua = artillery.getUnitAttachment();
        final String id = artillery.getId().toString();
        for (final Unit ship : targets) {
          if (sunk.contains(ship)) {
            continue;
          }
          final int used = shots.getOrDefault(id, 0);
          if (used >= ua.getCoastalDefenseShots()) {
            break;
          }
          shots.put(id, used + 1);
          fired = true;
          final int roll =
              bridge
                  .getRandom(
                      data.getDiceSides(),
                      1,
                      artillery.getOwner(),
                      DiceType.COMBAT,
                      "Coastal artillery at the narrow crossing "
                          + crossing.from().getName()
                          + " - "
                          + crossing.to().getName()
                          + " fires at "
                          + ship.getType().getName())[0];
          final boolean hit = roll < ua.getCoastalDefenseStrength();
          bridge
              .getHistoryWriter()
              .addChildToEvent(
                  String.format(
                      "Coastal artillery at the narrow crossing %s - %s rolls %d at %s: %s",
                      crossing.from().getName(),
                      crossing.to().getName(),
                      roll + 1,
                      ship.getType().getName(),
                      hit ? "hit" : "miss"),
                  List.of(artillery, ship));
          if (!hit) {
            continue;
          }
          final int taken = ship.getHits() + hits.getInt(ship) + 1;
          if (taken < ship.getUnitAttachment().getHitPoints()) {
            hits.add(ship, 1);
          } else {
            sunk.add(ship);
            hits.removeKey(ship);
          }
        }
      }
    }
    final CompositeChange change = new CompositeChange();
    if (!hits.isEmpty()) {
      final IntegerMap<Unit> totals = new IntegerMap<>();
      hits.keySet().forEach(u -> totals.put(u, u.getHits() + hits.getInt(u)));
      change.add(ChangeFactory.unitsHit(totals, List.of(at)));
    }
    if (!sunk.isEmpty()) {
      final Set<Unit> lost = new LinkedHashSet<>(sunk);
      for (final Unit ship : sunk) {
        lost.addAll(at.getMatches(u -> ship.equals(u.getTransportedBy())));
      }
      bridge
          .getHistoryWriter()
          .addChildToEvent(MyFormatter.unitsToTextNoOwner(lost) + " lost", lost);
      change.add(ChangeFactory.removeUnits(at, lost));
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
    return fired;
  }

  /** Marks units that attacked across a narrow crossing as amphibious attackers. */
  public static Change markAmphibious(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    for (final Unit u : units) {
      change.add(ChangeFactory.unitPropertyChange(u, true, Unit.PropertyName.UNLOADED_AMPHIBIOUS));
    }
    return change;
  }
}
