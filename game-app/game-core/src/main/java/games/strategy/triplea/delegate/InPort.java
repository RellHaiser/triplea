package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Ships in port (e.g. Global War 1936 rules 11.5, 12.6), when a unit type has UnitAttachment
 * takesInPort, the ship types that may go in port at it.
 *
 * <p>A ship in port is in the land zone of its facility ({@link Unit#getInPort()}), with the land
 * units it carries. Land combat, blitzing and the capture of the zone pass it by ({@link
 * Matches#unitIsInfrastructure()} counts it). It is not in a sea zone, so it neither fights nor
 * blockades there.
 *
 * <ul>
 *   <li>Going in port: a move of one step, in non-combat movement, from a sea zone the facility
 *       faces. It costs no movement and may be made whatever the ship did this turn; the ship may
 *       not leave again this turn. Its cargo stays aboard (unload it first to land it).
 *   <li>The facility is undamaged, takes the ship's type, is not blockaded (rule 9.4.6) and is
 *       friendly ({@link SupplyPaths#friendly}) in a zone held since the start of the turn. At a
 *       neutral's facility (rule 8.8) no units of a player at war with the ship's owner may be
 *       present, and a transport goes in without cargo.
 *   <li>Carriers go in without aircraft: those left in the sea zone must fit on other carriers.
 *   <li>A ship that shore bombarded or unloaded in an amphibious assault that captured its land
 *       zone may go in port only there, and only if it was used against that zone alone (rule
 *       10.8.3).
 *   <li>Leaving: a move of one step to any sea zone the facility faces, in combat or non-combat
 *       movement. It costs no movement, and the ship moves on from there.
 *   <li>Damage: ships may not leave a damaged facility until it is repaired, except at once, when a
 *       raid or rocket damages it ({@link games.strategy.triplea.delegate.battle.PortEvacuation}).
 *   <li>Aircraft attack ships in port ({@link PortAttacks}), ships in port scramble ({@link
 *       games.strategy.triplea.delegate.battle.ScrambleLogic}) and their crews defend the land zone
 *       ({@link ShipCrews}).
 *   <li>Capture (rule 12.6): at the end of its place step, a player rolls a D12 for each enemy ship
 *       in port in a land zone it captured this turn: 1-9 scuttled, 10-12 captured as it is. The
 *       units aboard are lost either way.
 * </ul>
 *
 * <p>APPROX: units board and leave a transport in port by way of the sea zone; those of another
 * player aboard go ashore at the start of their owner's next turn.
 */
@UtilityClass
public final class InPort {

  private static final int SCUTTLED = 9;

  public static boolean inUse(final GameState data) {
    return data.getUnitTypeList().stream()
        .anyMatch(t -> !t.getUnitAttachment().getTakesInPort().isEmpty());
  }

  /**
   * Whether the unit, a ship or a unit it carries, is in port. One that has scrambled is at sea
   * until it returns.
   */
  public static boolean isInPort(final Unit unit) {
    return unit.getInPort() != null && !unit.getWasScrambled();
  }

  /** Whether the move is ships going in port: from a sea zone to a land zone. */
  public static boolean isEntry(final Collection<Unit> units, final Route route) {
    return route.numberOfSteps() == 1
        && route.getStart().isWater()
        && !route.getEnd().isWater()
        && units.stream().anyMatch(Matches.unitIsSea())
        && inUse(route.getStart().getData());
  }

  /** Whether the move is of units in port. */
  public static boolean isFromPort(final Collection<Unit> units) {
    return units.stream().anyMatch(InPort::isInPort);
  }

  /** Whether the move is one into or out of port, judged by {@link #error}. */
  public static boolean isPortMove(final Collection<Unit> units, final Route route) {
    return isFromPort(units) || isEntry(units, route);
  }

  /** Why {@code units} may not go into or out of port along {@code route} now, or null. */
  public static @Nullable String error(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route,
      final boolean nonCombat,
      final List<UndoableMove> moves) {
    if (!route.getStart().getUnitCollection().containsAll(units)) {
      return "Not enough units";
    }
    return isFromPort(units)
        ? exitError(data, player, units, route, nonCombat, moves)
        : entryError(data, player, units, route, nonCombat);
  }

  private static @Nullable String entryError(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route,
      final boolean nonCombat) {
    if (!nonCombat) {
      return "Ships go in port in non-combat movement";
    }
    final Territory sea = route.getStart();
    final Territory land = route.getEnd();
    final String wrongUnits = unitsError(player, units, sea);
    if (wrongUnits != null) {
      return wrongUnits;
    }
    final List<Unit> ships = ships(units);
    for (final Unit ship : ships) {
      final String error = facilityError(data, player, ship, sea, land);
      if (error != null) {
        return error;
      }
    }
    return aircraftFit(player, ships, sea)
        ? null
        : "Carriers go in port without aircraft: land them elsewhere first";
  }

  private static @Nullable String exitError(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route,
      final boolean nonCombat,
      final List<UndoableMove> moves) {
    if (!units.stream().allMatch(InPort::isInPort)) {
      return "Move ships out of port by themselves";
    }
    final Territory land = route.getStart();
    final Territory sea = route.getSteps().get(0);
    for (final Unit ship : units) {
      if (!seas(data, ship.getInPort(), land).contains(sea)) {
        return "Ships in port leave it to a sea zone its facility faces: "
            + String.join(
                ", ", seas(data, ship.getInPort(), land).stream().map(Territory::getName).toList());
      }
    }
    final String kept = keptError(units);
    if (kept != null) {
      return kept;
    }
    if (route.numberOfSteps() != 1) {
      return "Move the ships out of port to " + sea.getName() + " first, then on from there";
    }
    final String wrongUnits = unitsError(player, units, land);
    if (wrongUnits != null) {
      return wrongUnits;
    }
    if (entered(moves).stream().anyMatch(units::contains)) {
      return "Ships that went in port this turn may not leave it again";
    }
    if (nonCombat && enemiesBar(player, units, sea)) {
      return "Cannot advance to battle in non combat";
    }
    return null;
  }

  /** The ships, and the land units they carry, all of them, belong in the move; nothing else. */
  private static @Nullable String unitsError(
      final GamePlayer player, final Collection<Unit> units, final Territory from) {
    final List<Unit> ships = ships(units);
    if (ships.isEmpty()) {
      return "The units are aboard ships in port";
    }
    if (!ships.stream().allMatch(Matches.unitIsOwnedBy(player))) {
      return "Can only move your own ships";
    }
    if (units.stream().anyMatch(Matches.unitIsAir())) {
      return "Aircraft do not go in port";
    }
    if (units.stream()
        .anyMatch(u -> !Matches.unitIsSea().test(u) && !ships.contains(u.getTransportedBy()))) {
      return "Only units aboard the ships move with them";
    }
    return new HashSet<>(units).containsAll(withCargo(ships, from))
        ? null
        : "The ships' cargo goes with them";
  }

  /** Whether enemies in {@code sea} keep the ships from entering it in non-combat movement. */
  private static boolean enemiesBar(
      final GamePlayer player, final Collection<Unit> units, final Territory sea) {
    final List<Unit> enemies =
        sea.getMatches(Matches.enemyUnit(player).and(Matches.unitIsSubmerged().negate()));
    if (enemies.isEmpty()) {
      return false;
    }
    if (enemies.stream().allMatch(Matches.unitCanBeMovedThroughByEnemies())) {
      return false;
    }
    final List<Unit> ships = ships(units);
    return !(Properties.getSubsCanEndNonCombatMoveWithEnemies(player.getData().getProperties())
        && ships.stream().allMatch(Matches.unitCanMoveThroughEnemies())
        && (AirPatrol.inUse(player.getData())
            || enemies.stream().noneMatch(Matches.unitIsDestroyer())));
  }

  private static @Nullable String keptError(final Collection<Unit> units) {
    if (units.stream().anyMatch(u -> u.getSkeletonCrew() > 0)) {
      return "Ships with a skeleton crew may not leave port";
    }
    return units.stream().anyMatch(u -> u.getInPort().getUnitDamage() > 0)
        ? "Ships may not leave a damaged facility until it is repaired"
        : null;
  }

  /** Whether damage to its facility or a skeleton crew keeps the ship in port. */
  public static boolean isKept(final Unit ship) {
    return isInPort(ship) && keptError(List.of(ship)) != null;
  }

  /** The ships that went in port in these moves. */
  private static Set<Unit> entered(final List<UndoableMove> moves) {
    final Set<Unit> out = new HashSet<>();
    for (final UndoableMove move : moves) {
      if (move.isPortMove() && move.getRoute().getStart().isWater()) {
        out.addAll(move.getUnits());
      }
    }
    return out;
  }

  private static List<Unit> ships(final Collection<Unit> units) {
    return units.stream().filter(Matches.unitIsSea()).toList();
  }

  /** The ships and the land units they carry in {@code at}. */
  public static List<Unit> withCargo(final Collection<Unit> ships, final Territory at) {
    final Set<Unit> out = new LinkedHashSet<>(ships);
    for (final Unit u : at.getUnits()) {
      if (u.getTransportedBy() != null
          && ships.contains(u.getTransportedBy())
          && Matches.unitIsLand().test(u)) {
        out.add(u);
      }
    }
    return new ArrayList<>(out);
  }

  /** The sea zones a facility in {@code land} faces. */
  public static List<Territory> seas(
      final GameState data, final Unit facility, final Territory land) {
    return ShipyardProduction.seas(data, facility, land);
  }

  private static boolean takes(final Unit facility, final UnitType ship) {
    return facility.getUnitAttachment().getTakesInPort().contains(ship);
  }

  private static boolean undamaged(final Unit facility) {
    return facility.getUnitDamage() == 0 && Matches.unitIsNotDisabled().test(facility);
  }

  /** The facility {@code ship} would go in port at in {@code land} from {@code sea} now, if any. */
  public static Optional<Unit> facility(
      final GameData data,
      final GamePlayer player,
      final Unit ship,
      final Territory sea,
      final Territory land) {
    return facilityError(data, player, ship, sea, land) == null
        ? Optional.of(best(ship, facing(data, ship.getType(), sea, land)))
        : Optional.empty();
  }

  /** The undamaged facilities in {@code land} that face {@code sea} and take the ship type. */
  private static List<Unit> facing(
      final GameState data, final UnitType ship, final Territory sea, final Territory land) {
    return land.getMatches(
        f -> takes(f, ship) && undamaged(f) && seas(data, f, land).contains(sea));
  }

  /** A damaged ship takes the facility that repairs most; any other the one hardest to damage. */
  private static Unit best(final Unit ship, final Collection<Unit> facilities) {
    final Comparator<Unit> byRepair =
        Comparator.comparingInt(
            f ->
                ship.getHits() > 0
                        && f.getUnitAttachment().getRepairsUnits().getInt(ship.getType()) > 0
                    ? -f.getUnitAttachment().getRepairSlots()
                    : 0);
    return facilities.stream()
        .min(
            byRepair
                .thenComparingInt(f -> -f.getUnitAttachment().getMaxDamage())
                .thenComparing(f -> f.getId().toString()))
        .orElseThrow();
  }

  private static @Nullable String facilityError(
      final GameData data,
      final GamePlayer player,
      final Unit ship,
      final Territory sea,
      final Territory land) {
    if (EscortsAndRaiders.isRaider(ship)) {
      return "Raiders may not go in port";
    }
    final String name = ship.getType().getName();
    final List<Unit> facilities = facing(data, ship.getType(), sea, land);
    if (facilities.isEmpty()) {
      return "No undamaged facility in " + land.getName() + " takes a " + name + " in port";
    }
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    final Set<Territory> assaulted = assaulted(ship);
    if (assaulted.stream().anyMatch(t -> captured(tracker, t, player))) {
      if (!assaulted.equals(Set.of(land))) {
        return "After an amphibious assault that captured its land zone, ships used in it may go"
            + " in port only there";
      }
    } else if (tracker.wasConquered(land)) {
      return land.getName() + " was captured this turn";
    }
    final GamePlayer owner = land.getOwner();
    if (!SupplyPaths.friendly(data, owner, player)
        || facilities.stream().noneMatch(f -> SupplyPaths.friendly(data, f.getOwner(), player))) {
      return land.getName() + " is not friendly";
    }
    if (isNeutrals(data, owner, player)) {
      if (land.anyUnitsMatch(Matches.enemyUnit(player))) {
        return "Enemy units are present in " + land.getName();
      }
      if (!ship.getTransporting(sea).isEmpty()) {
        return "Transports go in port at a neutral's facility without cargo";
      }
    }
    if (facilities.stream().allMatch(f -> blockaded(data, player, f, land))) {
      return "The facility in " + land.getName() + " is blockaded";
    }
    return null;
  }

  /**
   * A neutral's land zone, open to the player by diplomacy ({@link Diplomacy#supplies}) or as the
   * controller of the winner of a civil war ({@link CivilWar#opensFacilities}).
   */
  private static boolean isNeutrals(
      final GameState data, final GamePlayer owner, final GamePlayer player) {
    return !owner.equals(player)
        && (Diplomacy.supplies(data, owner, player)
            || CivilWar.opensFacilities(data, owner, player));
  }

  /** Whether every sea zone the facility faces is blockaded against {@code player}. */
  private static boolean blockaded(
      final GameState data, final GamePlayer player, final Unit facility, final Territory land) {
    return SupplyPaths.inUse(data)
        && seas(data, facility, land).stream()
            .allMatch(sea -> SupplyPaths.isBlockaded(data, sea, player));
  }

  /** The land zones the ship shore bombarded, or unloaded into in combat movement, this turn. */
  private static Set<Territory> assaulted(final Unit ship) {
    final Set<Territory> out = new HashSet<>();
    if (ship.getShoreBombarded() != null) {
      out.add(ship.getShoreBombarded());
    }
    for (final Unit u : ship.getUnloaded()) {
      if (u.getWasUnloadedInCombatPhase() && u.getUnloadedTo() != null) {
        out.add(u.getUnloadedTo());
      }
    }
    return out;
  }

  private static boolean captured(
      final BattleTracker tracker, final Territory land, final GamePlayer player) {
    return tracker.wasConquered(land) && Matches.isTerritoryAllied(player).test(land);
  }

  /** Whether the carrier aircraft in {@code sea} fit on the carriers left when {@code ships} go. */
  public static boolean aircraftFit(
      final GamePlayer player, final Collection<Unit> ships, final Territory sea) {
    if (ships.stream().noneMatch(Matches.unitIsCarrier())) {
      return true;
    }
    int capacity = 0;
    int needed = 0;
    for (final Unit u : sea.getMatches(Matches.sharesCarriersWith(player))) {
      final UnitAttachment ua = u.getUnitAttachment();
      if (Matches.unitIsCarrier().test(u) && !ships.contains(u)) {
        capacity += ua.getCarrierCapacity();
      } else if (Matches.unitIsAir().test(u) && ua.getCarrierCost() > 0) {
        needed += ua.getCarrierCost();
      }
    }
    return needed <= capacity;
  }

  /**
   * The land zones whose facilities take {@code ship} in port from {@code sea} now, by name; none
   * for a ship that is not {@code player}'s.
   */
  public static List<Territory> ports(
      final GameData data, final GamePlayer player, final Unit ship, final Territory sea) {
    if (!sea.isWater() || !ship.isOwnedBy(player) || !Matches.unitIsSea().test(ship)) {
      return List.of();
    }
    return data.getMap().getNeighbors(sea, Matches.territoryIsLand()).stream()
        .filter(land -> facility(data, player, ship, sea, land).isPresent())
        .sorted(Comparator.comparing(Territory::getName))
        .toList();
  }

  /** Whether {@code player} has a ship that may go in port now. */
  public static boolean anyMayEnter(final GameData data, final GamePlayer player) {
    return inUse(data)
        && data.getMap().getTerritories().stream()
            .filter(Territory::isWater)
            .anyMatch(
                sea ->
                    sea.getMatches(Matches.unitIsOwnedBy(player)).stream()
                        .anyMatch(u -> !ports(data, player, u, sea).isEmpty()));
  }

  /** {@code units} (ships and their cargo) in {@code sea} are in port in {@code land}. */
  static Change enter(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Territory sea,
      final Territory land) {
    final CompositeChange change = new CompositeChange();
    for (final Unit ship : ships(units)) {
      final Unit facility = facility(data, player, ship, sea, land).orElseThrow();
      for (final Unit u : withCargo(List.of(ship), sea)) {
        change.add(inPort(u, facility));
      }
    }
    return change;
  }

  /** {@code units} are no longer in port. */
  public static Change leave(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    units.forEach(u -> change.add(inPort(u, null)));
    return change;
  }

  /** {@code unit} is in port at {@code facility}, or with null at sea. */
  public static Change inPort(final Unit unit, final @Nullable Unit facility) {
    return ChangeFactory.unitPropertyChange(unit, facility, Unit.PropertyName.IN_PORT);
  }

  /** {@code ships} bombarded {@code land}: {@link #assaulted} remembers it for the turn. */
  public static Change shoreBombarded(final Collection<Unit> ships, final Territory land) {
    final CompositeChange change = new CompositeChange();
    ships.forEach(
        u ->
            change.add(
                ChangeFactory.unitPropertyChange(u, land, Unit.PropertyName.SHORE_BOMBARDED)));
    return change;
  }

  /**
   * Ships in port at {@code from} are in port at {@code to}, the facility it was upgraded to; in
   * {@code land}.
   */
  static Change moveShips(final Unit from, final Unit to, final Territory land) {
    final CompositeChange change = new CompositeChange();
    land.getMatches(u -> from.equals(u.getInPort())).forEach(u -> change.add(inPort(u, to)));
    return change;
  }

  /**
   * The facility in {@code land} a new ship of type {@code ship} would be delivered in port at from
   * {@code sea} (e.g. Global War 1936 rule 12.4), for its owner {@code player}.
   */
  static Optional<Unit> delivery(
      final GameData data,
      final GamePlayer player,
      final UnitType ship,
      final Territory sea,
      final Territory land) {
    return facing(data, ship, sea, land).stream()
        .filter(f -> f.isOwnedBy(player) && !blockaded(data, player, f, land))
        .min(
            Comparator.comparingInt((Unit f) -> -f.getUnitAttachment().getMaxDamage())
                .thenComparing(f -> f.getId().toString()));
  }

  /**
   * Start of {@code player}'s turn: its units aboard another player's transports in port go ashore.
   */
  static void unloadGuests(final IDelegateBridge bridge, final GamePlayer player) {
    for (final Territory land : bridge.getData().getMap().getTerritories()) {
      if (land.isWater()) {
        continue;
      }
      final List<Unit> guests =
          land.getMatches(
              Matches.unitIsOwnedBy(player)
                  .and(InPort::isInPort)
                  .and(
                      u ->
                          u.getTransportedBy() != null && !u.getTransportedBy().isOwnedBy(player)));
      if (guests.isEmpty()) {
        continue;
      }
      final CompositeChange change = new CompositeChange();
      change.add(leave(guests));
      guests.forEach(
          u ->
              change.add(
                  ChangeFactory.unitPropertyChange(u, null, Unit.PropertyName.TRANSPORTED_BY)));
      bridge
          .getHistoryWriter()
          .startEvent(
              player.getName() + "'s units unload from ships in port in " + land.getName(),
              new ArrayList<>(guests));
      bridge.addChange(change);
    }
  }

  /**
   * End of {@code player}'s place step (e.g. Global War 1936 rule 12.6): rolls for each enemy ship
   * in port in the land zones captured this turn.
   */
  static void rollForCapturedShips(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker(data);
    final Predicate<Unit> enemyInPort = Matches.enemyUnit(player).and(InPort::isInPort);
    for (final Territory land : data.getMap().getTerritories()) {
      if (land.isWater() || !captured(tracker, land, player)) {
        continue;
      }
      final List<Unit> ships =
          land.getMatches(enemyInPort.and(Matches.unitIsSea())).stream()
              .sorted(
                  Comparator.comparing((Unit u) -> u.getType().getName())
                      .thenComparing(u -> u.getId().toString()))
              .toList();
      if (ships.isEmpty()) {
        continue;
      }
      final String what = "ships in port in " + land.getName();
      final int[] dice =
          bridge.getRandom(
              data.getDiceSides(),
              ships.size(),
              player,
              DiceType.NONCOMBAT,
              player.getName() + " rolls for the captured " + what);
      final List<Unit> captured = new ArrayList<>();
      final List<Unit> scuttled = new ArrayList<>();
      for (int i = 0; i < ships.size(); i++) {
        (dice[i] + 1 > SCUTTLED ? captured : scuttled).add(ships.get(i));
      }
      final List<Unit> lost = new ArrayList<>(withCargo(ships, land));
      lost.removeAll(captured);
      bridge
          .getHistoryWriter()
          .startEvent(
              player.getName()
                  + " rolls for the captured "
                  + what
                  + ": "
                  + captured.size()
                  + " captured, "
                  + scuttled.size()
                  + " scuttled",
              new ArrayList<>(ships));
      final CompositeChange change = new CompositeChange();
      if (!lost.isEmpty()) {
        change.add(ChangeFactory.removeUnits(land, lost));
      }
      if (!captured.isEmpty()) {
        change.add(ChangeFactory.changeOwner(captured, player, land));
      }
      bridge.addChange(change);
    }
  }
}
