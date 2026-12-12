package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipTracker;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import games.strategy.triplea.formatter.MyFormatter;
import games.strategy.triplea.util.TransportUtils;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * The fall of a nation that lives on as another (e.g. Global War 1936 rule 4.11: France surrenders,
 * Vichy is created and the rest becomes Free French), for a player with PlayerAttachment fall:
 * "key=value" entries, lists split by "+" ({@link Rules}).
 *
 * <ul>
 *   <li>It surrenders once a game, at the end of the Combat Phase (the user's reading of
 *       "immediately") in which its enemies possess its surrendersWithout land zones, or all the
 *       land zones around them. Its IPP go to the conqueror: the player whose Combat Phase it is.
 *   <li>In the Player Turn of puppetOf, the puppet is created: the puppetZones become its, with the
 *       puppetArmy; the rest of the Home Country becomes puppetOf's; the fallen nation's units
 *       there are removed, except its ships. Each of its ships, each ship on its build queue and
 *       each group of its offshore land zones is rolled for. In any other turn there is no puppet
 *       (the user's reading): the land zones it still possesses in its Home Country become
 *       unpossessed and the units in them are removed.
 *   <li>Everything left is the successor's, which is at war with the puppet and with all the nation
 *       was at war with, and chooses a Capital.
 *   <li>Units of the conqueror's alliance leave the puppet's land zones for the nearest land zone
 *       of their alliance. Units of others in the land zones lost may move out with their full
 *       movement, also onto their transports beside the coast; those that cannot are eliminated.
 *       Those in a surrounded capital surrender with it.
 *   <li>A conqueror that surrounded the capital may move land units beside it there in its
 *       non-combat movement even if they have no movement left ({@link #moveError}).
 *   <li>The puppet does not attack in the Player Turn it is created in ({@link #createdNow}).
 *   <li>Its IPP stay its own when another captures its Capital, until it falls ({@link
 *       #keepsPusUntilItFalls}).
 *   <li>It is resurrected at the end of the Combat Phase (the user's reading) in which the
 *       successor's side possesses all its surrendersWithout land zones: rule 4.11, "If French
 *       surrender conditions are reversed (i.e. Paris is liberated), Free France will become
 *       "France" again with Paris as its Capital". See {@link Rise}.
 * </ul>
 *
 * <p>APPROX: units that must leave go only onto transports of their own nation, and aircraft do not
 * land on carriers.
 */
@UtilityClass
public final class NationFall {

  /** The fall entries of a player. */
  private record Rules(Map<String, List<String>> values, List<List<String>> groups) {
    static Optional<Rules> of(final @Nullable GamePlayer player) {
      final PlayerAttachment pa =
          player == null || player.isNull() ? null : PlayerAttachment.get(player);
      if (pa == null || pa.getFall().isEmpty()) {
        return Optional.empty();
      }
      final Map<String, List<String>> values = new HashMap<>();
      final List<List<String>> groups = new ArrayList<>();
      for (final String entry : pa.getFall()) {
        final int eq = entry.indexOf('=');
        final List<String> list = Arrays.asList(entry.substring(eq + 1).split("\\+"));
        if (entry.startsWith("group=")) {
          groups.add(list);
        } else {
          values.put(entry.substring(0, eq), list);
        }
      }
      return Optional.of(new Rules(values, groups));
    }

    List<String> list(final String key) {
      return values.getOrDefault(key, List.of());
    }

    @Nullable
    GamePlayer player(final GameState data, final String key) {
      final List<String> names = list(key);
      return names.isEmpty() ? null : data.getPlayerList().getPlayerId(names.get(0));
    }

    List<Territory> zones(final GameState data, final String key) {
      return territories(data, list(key));
    }

    int number(final String key, final int index) {
      return Integer.parseInt(list(key).get(index));
    }
  }

  private static List<Territory> territories(final GameState data, final List<String> names) {
    return names.stream().map(n -> data.getMap().getTerritoryOrThrow(n)).toList();
  }

  private static String name(final GamePlayer player) {
    return player.getName().replace('_', ' ');
  }

  private static String names(final Collection<Territory> zones) {
    return zones.stream().map(Territory::getName).sorted().collect(Collectors.joining(", "));
  }

  /** Whether {@code player} has fallen, perhaps to be resurrected since. */
  public static boolean hasFallen(final @Nullable GamePlayer player) {
    final PlayerAttachment pa =
        player == null || player.isNull() ? null : PlayerAttachment.get(player);
    return pa != null && pa.getFallenRound() > 0;
  }

  /** Whether {@code player} falls rather than surrenders (it has fall rules). */
  public static boolean hasFallRules(final @Nullable GamePlayer player) {
    return Rules.of(player).isPresent();
  }

  /**
   * Whether {@code player} keeps its PUs when its Capital is captured: it has not fallen yet, and
   * its fall gives them to the conqueror (rules 4.11.1, 10.10.2).
   */
  public static boolean keepsPusUntilItFalls(final @Nullable GamePlayer player) {
    return hasFallRules(player) && !hasFallen(player);
  }

  /**
   * Whether {@code nation}, fallen, is resurrected now: its successor or an ally of it possesses
   * all of its surrendersWithout land zones.
   */
  public static boolean isLiberated(final GameState data, final GamePlayer nation) {
    final Optional<Rules> rules = Rules.of(nation);
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    if (rules.isEmpty() || !pa.isSurrendered() || !hasFallen(nation)) {
      return false;
    }
    final GamePlayer successor = rules.get().player(data, "successor");
    final Set<Territory> capitals = pa.getSurrendersWithout();
    return successor != null
        && !capitals.isEmpty()
        && capitals.stream()
            .allMatch(
                t ->
                    !t.getOwner().isNull()
                        && (t.isOwnedBy(successor) || friends(data, successor, t.getOwner())));
  }

  /** Whether {@code b} is of {@code a}'s Alliance and not at war with it ("the Allies"). */
  private static boolean friends(final GameState data, final GamePlayer a, final GamePlayer b) {
    return a.isAllied(b) || (Alignment.sameAlliance(data, a, b) && !a.isAtWar(b));
  }

  private static boolean enemys(final GamePlayer nation, final Territory t) {
    return !t.getOwner().isNull() && nation.isAtWar(t.getOwner());
  }

  /** Why {@code nation} surrenders now, if it does. */
  public static Optional<String> reason(final GameState data, final GamePlayer nation) {
    if (Rules.of(nation).isEmpty() || hasFallen(nation)) {
      return Optional.empty();
    }
    final Set<Territory> capitals = PlayerAttachment.get(nation).getSurrendersWithout();
    if (capitals.isEmpty()) {
      return Optional.empty();
    }
    if (capitals.stream().allMatch(t -> enemys(nation, t))) {
      return Optional.of("its enemies possess " + names(capitals));
    }
    return surrounded(data, nation, capitals)
        ? Optional.of("its enemies possess all land zones around " + names(capitals))
        : Optional.empty();
  }

  private static boolean surrounded(
      final GameState data, final GamePlayer nation, final Set<Territory> capitals) {
    return capitals.stream()
        .allMatch(
            t -> {
              final Set<Territory> around =
                  data.getMap().getNeighbors(t, Matches.territoryIsLand());
              return !around.isEmpty() && around.stream().allMatch(n -> enemys(nation, n));
            });
  }

  /** The end of a Combat Phase: the nations that fall. */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer attacker = bridge.getGamePlayer();
    if (attacker == null || attacker.isNull()) {
      return;
    }
    for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
      reason(data, nation).ifPresent(why -> new Fall(bridge, nation, attacker).happen(why));
    }
    for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
      if (isLiberated(data, nation)) {
        new Rise(bridge, nation).happen();
      }
    }
  }

  private static @Nullable PlayerAttachment fallenThisRound(
      final GameState data, final Predicate<Rules> match) {
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa != null
          && pa.getFallenRound() > 0
          && pa.getFallenRound() == data.getSequence().getRound()
          && Rules.of(p).filter(match).isPresent()) {
        return pa;
      }
    }
    return null;
  }

  /** Whether {@code player} is a puppet created in this Player Turn: it does not attack. */
  public static boolean createdNow(final GameState data, final GamePlayer player) {
    return fallenThisRound(data, r -> r.list("puppet").contains(player.getName())) != null
        && !data.getMap().getTerritoriesOwnedBy(player).isEmpty();
  }

  /**
   * The surrounded capital that surrendered this turn, for a land unit of the conqueror that had no
   * movement left and may still move there, and only there, in non-combat movement.
   */
  public static Optional<Territory> onlyInto(final GameState data, final Unit unit) {
    final PlayerAttachment pa = fallenThisRound(data, r -> true);
    return pa != null && pa.getFallEntrants().contains(unit.getId().toString())
        ? pa.getSurrendersWithout().stream().findFirst()
        : Optional.empty();
  }

  /** Why {@code unit} may not move along {@code route}, if so ({@link #onlyInto}). */
  public static Optional<String> moveError(
      final GameState data, final Unit unit, final Route route) {
    return onlyInto(data, unit)
        .filter(only -> route.numberOfSteps() != 1 || !route.getEnd().equals(only))
        .map(only -> "Units that have no movement left may only move into " + only.getName());
  }

  /** One nation's fall. */
  private static final class Fall {
    private final IDelegateBridge bridge;
    private final GameData data;
    private final GamePlayer nation;
    private final Rules rules;
    private final GamePlayer successor;

    /** The puppet, if one is created. */
    private final @Nullable GamePlayer puppet;

    /** Whose Player Turn it is, or the possessor of the capital in the nation's own side's turn. */
    private final GamePlayer conqueror;

    /** Who gets the ships in the otherSeas and the otherZones in place of the conqueror. */
    private final @Nullable GamePlayer other;

    private final Set<Territory> home;

    /** The land zones that were the nation's: units that must leave may cross them. */
    private final Set<Territory> former = new HashSet<>();

    Fall(final IDelegateBridge bridge, final GamePlayer nation, final GamePlayer attacker) {
      this.bridge = bridge;
      this.data = bridge.getData();
      this.nation = nation;
      this.rules = Rules.of(nation).orElseThrow();
      this.successor = rules.player(data, "successor");
      this.conqueror = conqueror(Control.actingFor(data, attacker));
      this.puppet =
          conqueror.equals(rules.player(data, "puppetOf")) ? rules.player(data, "puppet") : null;
      this.other = rules.player(data, "other");
      this.home = PlayerAttachment.get(nation).getHomeCountry();
      for (final Territory t : data.getMap().getTerritories()) {
        if (!t.isWater() && (t.isOwnedBy(nation) || home.contains(t))) {
          former.add(t);
        }
      }
    }

    private GamePlayer conqueror(final GamePlayer attacker) {
      if (nation.isAtWar(attacker)) {
        return attacker;
      }
      final Set<Territory> zones = new LinkedHashSet<>();
      for (final Territory t : PlayerAttachment.get(nation).getSurrendersWithout()) {
        zones.add(t);
        zones.addAll(data.getMap().getNeighbors(t, Matches.territoryIsLand()));
      }
      return zones.stream()
          .filter(t -> enemys(nation, t))
          .map(Territory::getOwner)
          .findFirst()
          .orElseThrow();
    }

    private void event(final String text) {
      bridge.getHistoryWriter().addChildToEvent(text);
    }

    private void event(final String text, final Collection<Unit> units) {
      bridge.getHistoryWriter().addChildToEvent(text, new ArrayList<>(units));
    }

    private void apply(final CompositeChange change) {
      if (!change.isEmpty()) {
        bridge.addChange(change);
      }
    }

    void happen(final String why) {
      final PlayerAttachment pa = PlayerAttachment.get(nation);
      final Set<Territory> capitals = pa.getSurrendersWithout();
      final boolean encircled = capitals.stream().noneMatch(t -> enemys(nation, t));
      bridge.getHistoryWriter().startEvent(name(nation) + " surrenders: " + why);
      final CompositeChange first = new CompositeChange();
      first.add(ChangeFactory.attachmentPropertyChange(pa, true, "surrendered"));
      first.add(
          ChangeFactory.attachmentPropertyChange(pa, data.getSequence().getRound(), "fallenRound"));
      first.add(CivilWar.cancelLendLease(bridge, Set.of(nation)));
      bridge.addChange(first);
      spoils();
      // where the ships are, and what is aboard them, before anything changes hands
      final List<Ship> ships = ships();
      relationships();
      if (encircled) {
        garrison(capitals);
      }
      final Set<Territory> lost = new LinkedHashSet<>(homeCountry(capitals, encircled, ships));
      if (puppet == null) {
        Surrender.takeBuildQueue(bridge, nation, conqueror);
      } else {
        army();
        navy(ships);
        queue();
        lost.addAll(offshore());
      }
      remainder();
      controlledMinors();
      leavePorts(bridge, lost, u -> !u.isOwnedBy(u.getInPort().getOwner()) && !atHome(u));
      conquerorsLeave();
      lost.forEach(this::evacuate);
      capital();
      if (encircled) {
        openCapital(pa, capitals);
      }
      bridge
          .getDisplayChannelBroadcaster()
          .reportMessageToAll(
              "<html>"
                  + name(nation)
                  + " has surrendered to "
                  + name(conqueror)
                  + ": "
                  + why
                  + ".<br>"
                  + (puppet == null ? "" : name(puppet) + " has been created. ")
                  + "The rest of its land zones and units are "
                  + name(successor)
                  + "'s.<br>The game history lists the die rolls.</html>",
              name(nation) + " surrenders",
              false,
              false,
              false);
    }

    /** "All IPP currently in Possession of the French player are surrendered" to the conqueror. */
    private void spoils() {
      final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
      final int amount = nation.getResources().getQuantity(pus);
      if (amount > 0) {
        final CompositeChange change = new CompositeChange();
        change.add(ChangeFactory.changeResourcesChange(nation, pus, -amount));
        change.add(ChangeFactory.changeResourcesChange(conqueror, pus, amount));
        bridge.addChange(change);
        event(name(conqueror) + " takes its " + amount + MyFormatter.pluralize(" PU", amount));
      }
    }

    /**
     * The successor is at war with all the nation was at war with, and with the puppet, and allied
     * with the nation's allies; puppetOf Controls the puppet.
     */
    private void relationships() {
      final RelationshipType war = data.getRelationshipTypeList().getDefaultWarRelationship();
      for (final GamePlayer p : data.getPlayerList().getPlayers()) {
        if (p.equals(nation) || p.equals(successor)) {
          continue;
        }
        if (p.isAtWar(nation) || p.equals(puppet)) {
          relate(successor, p, war);
        } else if (p.isAllied(nation)) {
          relate(successor, p, data.getRelationshipTracker().getRelationshipType(nation, p));
        }
      }
      if (puppet != null && Control.inUse(data)) {
        bridge.addChange(Control.change(data, puppet, conqueror));
      }
    }

    private void relate(final GamePlayer a, final GamePlayer b, final RelationshipType type) {
      relate(bridge, a, b, type);
    }

    private static void relate(
        final IDelegateBridge bridge,
        final GamePlayer a,
        final GamePlayer b,
        final RelationshipType type) {
      final GameData data = bridge.getData();
      final RelationshipType old = data.getRelationshipTracker().getRelationshipType(a, b);
      if (old.equals(type)) {
        return;
      }
      bridge.addChange(ChangeFactory.relationshipChange(a, b, old, type));
      AbstractMoveDelegate.getBattleTracker(data).addRelationshipChangesThisTurn(a, b, old, type);
    }

    private static Predicate<Unit> facility() {
      return Matches.unitIsInfrastructureAndNotInPort();
    }

    /** "If Paris is encircled with Allies' units in it, those units surrender with Paris". */
    private void garrison(final Set<Territory> capitals) {
      for (final Territory t : capitals) {
        final List<Unit> units =
            t.getMatches(
                facility()
                    .negate()
                    .and(u -> !u.isOwnedBy(nation) && !friendOfConqueror(u.getOwner())));
        if (!units.isEmpty()) {
          event("The units in " + t.getName() + " surrender with it", units);
          bridge.addChange(ChangeFactory.removeUnits(t, units));
        }
      }
    }

    /** New owners for the Home Country and the puppet's zones; returns those that changed hands. */
    private List<Territory> homeCountry(
        final Set<Territory> capitals, final boolean encircled, final List<Ship> ships) {
      final List<Territory> puppets = puppet == null ? List.of() : rules.zones(data, "puppetZones");
      final Set<Territory> zones = new LinkedHashSet<>(puppets);
      home.stream().sorted(Comparator.comparing(Territory::getName)).forEach(zones::add);
      // the ships and those aboard are rolled for; with no puppet they go with the land zone
      final Set<Unit> afloat = new HashSet<>();
      if (puppet != null) {
        ships.forEach(
            s -> {
              afloat.add(s.unit());
              afloat.addAll(s.aboard());
            });
      }
      final CompositeChange change = new CompositeChange();
      final List<Unit> removed = new ArrayList<>();
      final Map<GamePlayer, List<Territory>> gained = new LinkedHashMap<>();
      final List<Territory> changed = new ArrayList<>();
      final List<Territory> captured = new ArrayList<>();
      for (final Territory t : zones) {
        final GamePlayer owner;
        if (puppets.contains(t)) {
          owner = puppet;
        } else if (puppet != null) {
          // "a German roundel on all remaining land zones in French Home Country"
          owner = conqueror;
        } else if (!t.isOwnedBy(nation)) {
          continue;
        } else if (encircled && capitals.contains(t)) {
          owner = conqueror;
        } else {
          owner = data.getPlayerList().getNullPlayer();
        }
        final List<Unit> units =
            t.getMatches(
                u ->
                    (u.isOwnedBy(nation) || aboardNations(u))
                        && !facility().test(u)
                        && !afloat.contains(u));
        if (!units.isEmpty()) {
          change.add(ChangeFactory.removeUnits(t, units));
          removed.addAll(units);
        }
        if (!t.isOwnedBy(owner)) {
          change.add(ChangeFactory.changeOwner(t, owner));
          gained.computeIfAbsent(owner, k -> new ArrayList<>()).add(t);
          changed.add(t);
        }
        if (owner.equals(conqueror) && t.isOwnedBy(nation)) {
          captured.add(t);
          continue;
        }
        final List<Unit> facilities = t.getMatches(facility().and(u -> !u.isOwnedBy(owner)));
        if (!facilities.isEmpty()) {
          change.add(ChangeFactory.changeOwner(facilities, owner, t));
        }
      }
      apply(change);
      // factories are downgraded and fortifications destroyed, as in any capture
      captured.forEach(
          t -> BattleTracker.captureOrDestroyUnits(t, conqueror, conqueror, bridge, null));
      if (!removed.isEmpty()) {
        event("Removed: " + MyFormatter.unitsToTextNoOwner(removed), removed);
      }
      gained.forEach(
          (p, list) ->
              event(
                  p.isNull()
                      ? "No longer possessed: " + names(list)
                      : name(p) + " possesses " + names(list)));
      return changed;
    }

    /**
     * Whether {@code unit}, perhaps another's, is aboard a ship of the nation: it shares its fate.
     */
    private boolean aboardNations(final Unit unit) {
      return unit.getTransportedBy() != null && unit.getTransportedBy().isOwnedBy(nation);
    }

    private void army() {
      final List<Unit> units = new ArrayList<>();
      for (final String entry : rules.list("puppetArmy")) {
        final String[] parts = entry.split("\\*");
        final UnitType type = data.getUnitTypeList().getUnitTypeOrThrow(parts[0]);
        units.addAll(type.create(parts.length > 1 ? Integer.parseInt(parts[1]) : 1, puppet));
      }
      final Territory in = rules.zones(data, "puppetArmyIn").get(0);
      bridge.addChange(ChangeFactory.addUnits(in, units));
      event(
          name(puppet)
              + "'s army in "
              + in.getName()
              + ": "
              + MyFormatter.unitsToTextNoOwner(units),
          units);
    }

    // --- the navy -----------------------------------------------------------------------------

    /**
     * A ship of the nation in {@code at}, with what is {@code aboard}. {@code held}: in port in the
     * Home Country or a captured land zone; {@code far}: in, or in port beside, the otherSeas.
     */
    private record Ship(Unit unit, Territory at, List<Unit> aboard, boolean held, boolean far) {
      List<Unit> all() {
        final List<Unit> out = new ArrayList<>(List.of(unit));
        out.addAll(aboard);
        return out;
      }
    }

    private List<Ship> ships() {
      final Set<Territory> otherSeas = new HashSet<>(rules.zones(data, "otherSeas"));
      final List<Ship> out = new ArrayList<>();
      for (final Territory t :
          data.getMap().getTerritories().stream()
              .sorted(Comparator.comparing(Territory::getName))
              .toList()) {
        // aircraft that may be aboard the carriers here, which are filled in order
        final List<Unit> aircraft =
            t.isWater()
                ? t.getMatches(
                    Matches.unitIsOwnedBy(nation)
                        .and(Matches.unitIsAir())
                        .and(u -> !AirPatrol.isOnPatrol(u) && u.getTransportedBy() == null)
                        .and(u -> u.getUnitAttachment().getCarrierCost() > 0))
                : new ArrayList<>();
        final List<Unit> ships =
            t
                .getMatches(
                    Matches.unitIsOwnedBy(nation).and(Matches.unitIsSea()).and(facility().negate()))
                .stream()
                .sorted(
                    Comparator.comparing((Unit u) -> u.getType().getName())
                        .thenComparing(u -> u.getId().toString()))
                .toList();
        for (final Unit u : ships) {
          final List<Unit> aboard =
              new ArrayList<>(t.getMatches(c -> u.equals(c.getTransportedBy())));
          int space = u.getUnitAttachment().getCarrierCapacity();
          for (final Unit a : List.copyOf(aircraft)) {
            final int cost = a.getUnitAttachment().getCarrierCost();
            if (cost <= space) {
              space -= cost;
              aboard.add(a);
              aircraft.remove(a);
            }
          }
          final Collection<Territory> seas =
              t.isWater()
                  ? List.of(t)
                  : InPort.isInPort(u) ? InPort.seas(data, u.getInPort(), t) : List.of();
          out.add(
              new Ship(
                  u,
                  t,
                  aboard,
                  !t.isWater() && (home.contains(t) || enemys(nation, t)),
                  seas.stream().anyMatch(otherSeas::contains)));
        }
      }
      return out;
    }

    private void navy(final List<Ship> ships) {
      if (ships.isEmpty()) {
        return;
      }
      final int[] dice = roll(ships.size(), "ships");
      final List<Ship> acquired = new ArrayList<>();
      final List<Unit> fleet = new ArrayList<>();
      final Territory sea = rules.zones(data, "puppetSea").get(0);
      for (int i = 0; i < dice.length; i++) {
        final Ship ship = ships.get(i);
        final int die = dice[i] + 1;
        // the dice from which a ship is scuttled, goes to the puppet and joins the conqueror
        final String key = ship.held() ? "shipsInPort" : "ships";
        final CompositeChange change = new CompositeChange();
        final String what;
        if (die < rules.number(key, 0)) {
          what = "becomes " + name(successor) + "'s";
          change.add(ChangeFactory.changeOwner(ship.all(), successor, ship.at()));
        } else if (die < rules.number(key, 1)) {
          what = "scuttled";
          change.add(ChangeFactory.removeUnits(ship.at(), ship.all()));
        } else if (die < rules.number(key, 2)) {
          what = "becomes " + name(puppet) + "'s and goes to " + sea.getName();
          // first, for a move puts units down as their owner's when the change was made
          bridge.addChange(ChangeFactory.changeOwner(ship.all(), puppet, ship.at()));
          sail(change, ship.all(), ship.at(), sea);
          fleet.add(ship.unit());
        } else {
          final GamePlayer to = ship.far() && other != null ? other : conqueror;
          what = "joins " + name(to);
          change.add(ChangeFactory.changeOwner(ship.all(), to, ship.at()));
          acquired.add(ship);
        }
        bridge.addChange(change);
        event(
            ship.unit().getType().getName().replace('_', ' ')
                + " in "
                + ship.at().getName()
                + ": "
                + die
                + ", "
                + what,
            ship.all());
      }
      fleetInPort(fleet, sea);
      // "This must be decided after the rolling for all French naval units has ended."
      acquired.forEach(this::sailHome);
    }

    /** {@code units}, a ship and those aboard, go to {@code sea}, with no movement left. */
    private void sail(
        final CompositeChange change,
        final Collection<Unit> units,
        final Territory from,
        final Territory sea) {
      change.add(InPort.leave(units));
      if (!from.equals(sea)) {
        change.add(ChangeFactory.moveUnits(from, sea, units));
      }
      units.forEach(u -> change.add(ChangeFactory.markNoMovementChange(u)));
    }

    /** "Eligible Surface Ships may go in port in Southern France". */
    private void fleetInPort(final List<Unit> fleet, final Territory sea) {
      final List<Territory> ports = rules.zones(data, "puppetPort");
      final List<Unit> eligible =
          fleet.stream()
              .filter(
                  u ->
                      ports.stream()
                          .anyMatch(
                              p -> InPort.delivery(data, puppet, u.getType(), sea, p).isPresent()))
              .toList();
      if (eligible.isEmpty()) {
        return;
      }
      final List<Territory> options = new ArrayList<>(ports);
      options.add(sea);
      final Territory to =
          ask(
              puppet,
              CivilWarChoice.PUPPET_FLEET,
              name(puppet)
                  + " has "
                  + MyFormatter.unitsToTextNoOwner(eligible)
                  + " that may go in port in "
                  + names(ports)
                  + ". Where do they go?",
              options);
      if (to.isWater()) {
        return;
      }
      final CompositeChange change = new CompositeChange();
      eligible.forEach(
          u ->
              InPort.delivery(data, puppet, u.getType(), sea, to)
                  .ifPresent(f -> enterPort(change, u, sea, to, f)));
      apply(change);
      event("In port in " + to.getName(), eligible);
    }

    private void enterPort(
        final CompositeChange change,
        final Unit ship,
        final Territory sea,
        final Territory land,
        final Unit facility) {
      final List<Unit> units = InPort.withCargo(List.of(ship), sea);
      change.add(ChangeFactory.moveUnits(sea, land, units));
      units.forEach(u -> change.add(InPort.inPort(u, facility)));
    }

    /**
     * "The Axis players can decide to let some or all of their newly acquired ships be placed
     * immediately in a sea zone adjacent to, or in port at, their Home Country"; then they cannot
     * move further this turn. A carrier with aircraft aboard does not go in port.
     */
    private void sailHome(final Ship ship) {
      final Unit unit = ship.unit();
      final GamePlayer owner = unit.getOwner();
      final boolean mayDock =
          ship.aboard().stream().noneMatch(Matches.unitIsAir()) || !ship.at().isWater();
      final Map<Territory, Territory> ports = new LinkedHashMap<>();
      final Set<Territory> seas = new LinkedHashSet<>();
      for (final Territory land :
          PlayerAttachment.get(owner).getHomeCountry().stream()
              .filter(t -> t.isOwnedBy(owner))
              .sorted(Comparator.comparing(Territory::getName))
              .toList()) {
        for (final Territory sea :
            data.getMap().getNeighbors(land, Matches.territoryIsWater()).stream()
                .sorted(Comparator.comparing(Territory::getName))
                .toList()) {
          seas.add(sea);
          if (mayDock && InPort.delivery(data, owner, unit.getType(), sea, land).isPresent()) {
            ports.putIfAbsent(land, sea);
          }
        }
      }
      final Set<Territory> options = new LinkedHashSet<>(List.of(ship.at()));
      options.addAll(ports.keySet());
      options.addAll(seas);
      final Territory to =
          ask(
              owner,
              CivilWarChoice.ACQUIRED_SHIP,
              "The "
                  + unit.getType().getName().replace('_', ' ')
                  + " in "
                  + ship.at().getName()
                  + " is now "
                  + name(owner)
                  + "'s. It may stay there, or go at once in port in your Home Country or to a sea"
                  + " zone beside it, with no movement left this turn. Where does it go?",
              List.copyOf(options));
      if (to.equals(ship.at())) {
        return;
      }
      final Territory sea = to.isWater() ? to : ports.get(to);
      final CompositeChange change = new CompositeChange();
      sail(change, ship.all(), ship.at(), sea);
      bridge.addChange(change);
      if (!to.isWater()) {
        final CompositeChange in = new CompositeChange();
        InPort.delivery(data, owner, unit.getType(), sea, to)
            .ifPresent(f -> enterPort(in, unit, sea, to, f));
        apply(in);
      }
      event(unit.getType().getName().replace('_', ' ') + " goes to " + to.getName(), ship.all());
    }

    /** "For ships on the French build queue, roll a D12"; nothing else in hand is kept. */
    private void queue() {
      final List<Unit> inHand = new ArrayList<>(nation.getUnits());
      final List<Unit> ships = inHand.stream().filter(Surrender.unitIsShipBeingBuilt()).toList();
      if (!inHand.isEmpty()) {
        bridge.addChange(ChangeFactory.removeUnits(nation, inHand));
      }
      if (ships.isEmpty()) {
        return;
      }
      final int[] dice = roll(ships.size(), "ships on its build queue");
      for (int i = 0; i < dice.length; i++) {
        final UnitType type = ships.get(i).getType();
        final int die = dice[i] + 1;
        final GamePlayer to =
            die < rules.number("queue", 0)
                ? null
                : die < rules.number("queue", 1) ? puppet : conqueror;
        if (to != null) {
          bridge.addChange(ChangeFactory.addUnits(to, type.create(1, to)));
        }
        event(
            type.getName().replace('_', ' ')
                + " on the build queue: "
                + die
                + ", "
                + (to == null ? "scuttled" : "goes to " + name(to) + "'s build queue"));
      }
    }

    private int[] roll(final int count, final String what) {
      return bridge.getRandom(
          data.getDiceSides(),
          count,
          conqueror,
          DiceType.NONCOMBAT,
          name(conqueror) + " rolls for " + name(nation) + "'s " + what);
    }

    // --- offshore land zones ------------------------------------------------------------------

    /**
     * Rolls for the groups of offshore land zones the nation still possesses; returns those that do
     * not become the successor's.
     */
    private List<Territory> offshore() {
      final List<List<Territory>> groups = new ArrayList<>();
      for (final List<String> g : rules.groups()) {
        final List<Territory> owned =
            territories(data, g).stream().filter(t -> t.isOwnedBy(nation)).toList();
        if (!owned.isEmpty()) {
          groups.add(owned);
        }
      }
      final List<Territory> lost = new ArrayList<>();
      if (groups.isEmpty()) {
        return lost;
      }
      final Set<Territory> otherZones = new HashSet<>(rules.zones(data, "otherZones"));
      final int[] dice = roll(groups.size(), "offshore land zones");
      for (int i = 0; i < dice.length; i++) {
        final List<Territory> zones = groups.get(i);
        final int die = dice[i] + 1;
        final GamePlayer to =
            die < rules.number("zones", 0)
                ? successor
                : other != null && otherZones.containsAll(zones) ? other : puppet;
        final CompositeChange change = new CompositeChange();
        zones.forEach(t -> give(change, t, to));
        bridge.addChange(change);
        event(names(zones) + ": " + die + ", " + name(to) + " possesses " + them(zones));
        // "If a land zone contains a Naval Facility with ships in port, move these ships out"
        leavePorts(bridge, zones, u -> true);
        if (!to.equals(successor)) {
          lost.addAll(zones);
        }
      }
      return lost;
    }

    private static String them(final Collection<Territory> zones) {
      return zones.size() == 1 ? "it" : "them";
    }

    /** {@code t} and the nation's units in it become {@code to}'s. */
    private void give(final CompositeChange change, final Territory t, final GamePlayer to) {
      final List<Unit> units = t.getMatches(Matches.unitIsOwnedBy(nation));
      if (!units.isEmpty()) {
        change.add(ChangeFactory.changeOwner(units, to, t));
      }
      if (!t.isWater() && t.isOwnedBy(nation)) {
        change.add(ChangeFactory.changeOwner(t, to));
      }
    }

    /** All the nation still has is the successor's: the land zones it captured, its other units. */
    private void remainder() {
      final CompositeChange change = new CompositeChange();
      final List<Territory> zones = new ArrayList<>();
      final List<Unit> units = new ArrayList<>();
      for (final Territory t : data.getMap().getTerritories()) {
        if (!t.isWater() && t.isOwnedBy(nation)) {
          zones.add(t);
        }
        units.addAll(t.getMatches(Matches.unitIsOwnedBy(nation).and(facility().negate())));
        give(change, t, successor);
      }
      apply(change);
      if (!zones.isEmpty()) {
        event(name(successor) + " possesses " + names(zones));
      }
      if (!units.isEmpty()) {
        event(
            "Units that become " + name(successor) + "'s: " + MyFormatter.unitsToTextNoOwner(units),
            units);
      }
    }

    /** "Its controlled Minor Powers become controlled by another member of their Alliance". */
    private void controlledMinors() {
      for (final GamePlayer minor : data.getPlayerList().getPlayers()) {
        if (Control.controls(data, nation, minor)) {
          Control.handOver(bridge, minor, nation);
        }
      }
    }

    // --- units that must leave ----------------------------------------------------------------

    private static boolean atHome(final Unit ship) {
      final GamePlayer host = ship.getInPort().getOwner();
      return !host.isNull() && ship.getOwner().isAllied(host);
    }

    /** The ships in port in {@code zones} that match put to sea. */
    private static void leavePorts(
        final IDelegateBridge bridge,
        final Collection<Territory> zones,
        final Predicate<Unit> match) {
      final GameData data = bridge.getData();
      for (final Territory land : zones) {
        final Map<Unit, List<Unit>> inPort = new LinkedHashMap<>();
        for (final Unit u : land.getMatches(u -> InPort.isInPort(u) && match.test(u))) {
          inPort.computeIfAbsent(u.getInPort(), k -> new ArrayList<>()).add(u);
        }
        inPort.forEach(
            (facility, units) ->
                InPort.seas(data, facility, land).stream()
                    .min(
                        Comparator.comparing(
                                (Territory t) ->
                                    t.anyUnitsMatch(Matches.enemyUnit(units.get(0).getOwner())))
                            .thenComparing(Territory::getName))
                    .ifPresent(
                        sea -> {
                          final CompositeChange change = new CompositeChange();
                          change.add(InPort.leave(units));
                          change.add(ChangeFactory.moveUnits(land, sea, units));
                          bridge.addChange(change);
                          bridge
                              .getHistoryWriter()
                              .addChildToEvent(
                                  "Ships leave " + land.getName() + " for " + sea.getName(),
                                  new ArrayList<>(units));
                        }));
      }
    }

    private boolean friendOfConqueror(final GamePlayer player) {
      return !player.isNull()
          && (player.equals(conqueror)
              || data.getAllianceTracker().getAllies(conqueror).contains(player));
    }

    /** "Move all Axis units out of Vichy land zones to the closest Axis-possessed land zone." */
    private void conquerorsLeave() {
      if (puppet == null) {
        return;
      }
      for (final Territory t : data.getMap().getTerritoriesOwnedBy(puppet)) {
        final Map<GamePlayer, List<Unit>> byOwner = new LinkedHashMap<>();
        t.getMatches(
                facility()
                    .negate()
                    .and(u -> !InPort.isInPort(u) && !u.isOwnedBy(puppet))
                    .and(u -> friendOfConqueror(u.getOwner())))
            .forEach(u -> byOwner.computeIfAbsent(u.getOwner(), k -> new ArrayList<>()).add(u));
        byOwner.forEach(
            (owner, units) ->
                nearest(t, z -> z.isOwnedBy(owner) || owner.isAllied(z.getOwner()))
                    .or(() -> nearest(t, z -> friendOfConqueror(z.getOwner())))
                    .ifPresent(
                        to -> {
                          bridge.addChange(ChangeFactory.moveUnits(t, to, units));
                          event(
                              name(owner)
                                  + "'s units leave "
                                  + t.getName()
                                  + " for "
                                  + to.getName(),
                              units);
                        }));
      }
    }

    private Optional<Territory> nearest(final Territory from, final Predicate<Territory> match) {
      final Set<Territory> seen = new HashSet<>(Set.of(from));
      Set<Territory> edge = Set.of(from);
      while (!edge.isEmpty()) {
        final Set<Territory> next = new HashSet<>();
        edge.forEach(t -> next.addAll(data.getMap().getNeighbors(t)));
        next.removeAll(seen);
        seen.addAll(next);
        final Optional<Territory> found =
            next.stream()
                .filter(t -> !t.isWater() && !t.getOwner().isNull() && !t.isOwnedBy(puppet))
                .filter(match)
                .min(Comparator.comparing(Territory::getName));
        if (found.isPresent()) {
          return found;
        }
        edge = next;
      }
      return Optional.empty();
    }

    /**
     * Others' units in {@code from}, a land zone lost: "are allowed to use their full movement
     * range to move to a Friendly-possessed land zone, potentially onto naval transports. If they
     * cannot, they are eliminated."
     */
    private void evacuate(final Territory from) {
      final GamePlayer holder = from.getOwner();
      final Set<GamePlayer> owners = new LinkedHashSet<>();
      from.getMatches(facility().negate().and(u -> !InPort.isInPort(u)))
          .forEach(u -> owners.add(u.getOwner()));
      for (final GamePlayer owner : owners) {
        if (owner.isNull()
            || owner.equals(holder)
            || friendOfConqueror(owner)
            || (!holder.isNull() && owner.isAllied(holder))) {
          continue;
        }
        List<Unit> left = leaving(from, owner);
        while (!left.isEmpty()) {
          // those that can go to the same places go together
          final List<Territory> options = exits(left.get(0), from);
          final List<Unit> units =
              left.stream().filter(u -> exits(u, from).equals(options)).toList();
          if (options.isEmpty()) {
            bridge.addChange(ChangeFactory.removeUnits(from, units));
            event(
                name(owner) + "'s units that cannot leave " + from.getName() + " are eliminated",
                units);
          } else {
            final Territory to =
                ask(
                    owner,
                    CivilWarChoice.EVACUATION,
                    name(nation)
                        + " has surrendered. "
                        + name(owner)
                        + "'s "
                        + MyFormatter.unitsToTextNoOwner(units)
                        + " must leave "
                        + from.getName()
                        + " (for a sea zone: as many as fit on your transports there). Where do"
                        + " they go?",
                    options);
            leave(units, from, to);
          }
          left = leaving(from, owner);
        }
      }
    }

    private List<Unit> leaving(final Territory from, final GamePlayer owner) {
      return from.getMatches(
          Matches.unitIsOwnedBy(owner).and(facility().negate()).and(u -> !InPort.isInPort(u)));
    }

    private void leave(final List<Unit> units, final Territory from, final Territory to) {
      final List<Unit> moved = new ArrayList<>();
      for (final Unit u : units) {
        final CompositeChange change = new CompositeChange();
        if (to.isWater()) {
          final Optional<Unit> transport = transport(u, to);
          if (transport.isEmpty()) {
            continue;
          }
          change.add(TransportTracker.loadTransportChange(transport.get(), u));
        }
        change.add(ChangeFactory.moveUnits(from, to, List.of(u)));
        change.add(ChangeFactory.markNoMovementChange(u));
        bridge.addChange(change);
        moved.add(u);
      }
      event("Units leave " + from.getName() + " for " + to.getName(), moved);
    }

    private Optional<Unit> transport(final Unit unit, final Territory sea) {
      final int cost = TransportUtils.getTransportCost(List.of(unit));
      return sea
          .getMatches(Matches.unitIsOwnedBy(unit.getOwner()).and(Matches.unitIsSeaTransport()))
          .stream()
          .filter(t -> TransportTracker.getAvailableCapacity(t) >= cost)
          .findFirst();
    }

    /** Where {@code unit} can go from {@code from} with its full movement. */
    private List<Territory> exits(final Unit unit, final Territory from) {
      final GamePlayer owner = unit.getOwner();
      final boolean air = Matches.unitIsAir().test(unit);
      final Predicate<Territory> friendly =
          t -> !t.isWater() && (t.isOwnedBy(owner) || owner.isAllied(t.getOwner()));
      final Predicate<Territory> over =
          air
              ? Matches.airCanFlyOver(owner, true)
              : Matches.territoryIsLand()
                  .and(Matches.territoryIsNotImpassable())
                  .and(friendly.or(former::contains))
                  .and(t -> !t.anyUnitsMatch(Matches.enemyUnit(owner).and(facility().negate())));
      final boolean ships = !air && unit.getUnitAttachment().getTransportCost() > 0;
      final Set<Territory> found = new LinkedHashSet<>();
      final Set<Territory> seen = new HashSet<>(Set.of(from));
      Set<Territory> edge = Set.of(from);
      for (int i = unit.getUnitAttachment().getMovement(owner); i > 0; i--) {
        final Set<Territory> next = new LinkedHashSet<>();
        for (final Territory t : edge) {
          for (final Territory n : data.getMap().getNeighbors(t)) {
            final boolean passes = over.test(n);
            if (passes && friendly.test(n) && !n.equals(from)) {
              found.add(n);
            }
            if (ships && n.isWater() && transport(unit, n).isPresent()) {
              found.add(n);
            }
            if (passes && seen.add(n)) {
              next.add(n);
            }
          }
        }
        edge = next;
      }
      return found.stream()
          .sorted(
              Comparator.comparing(Territory::isWater)
                  .thenComparing(t -> !t.isOwnedBy(owner))
                  .thenComparing(Territory::getName))
          .toList();
    }

    // --- afterwards ---------------------------------------------------------------------------

    /** The successor "must choose" its Capital among its land zones. */
    private void capital() {
      final List<Territory> options = Evolution.capitalOptions(data, successor);
      if (options.isEmpty()) {
        return;
      }
      final Territory capital =
          ask(
              successor,
              CivilWarChoice.CAPITAL,
              "Which land zone becomes " + name(successor) + "'s Capital?",
              options);
      TerritoryAttachment.get(capital)
          .ifPresent(
              ta ->
                  bridge.addChange(
                      ChangeFactory.attachmentPropertyChange(ta, successor.getName(), "capital")));
      event(name(successor) + "'s Capital is " + capital.getName());
    }

    /**
     * "If France surrenders due to Paris being surrounded, the conquering nation may non-combat
     * move land units into Paris, even if these have moved": those beside it without movement left
     * get one, for that move only.
     */
    private void openCapital(final PlayerAttachment pa, final Set<Territory> capitals) {
      final CompositeChange change = new CompositeChange();
      final List<String> entrants = new ArrayList<>();
      for (final Territory capital : capitals) {
        for (final Territory t : data.getMap().getNeighbors(capital, Matches.territoryIsLand())) {
          for (final Unit u :
              t.getMatches(
                  Matches.unitIsOwnedBy(conqueror)
                      .and(Matches.unitIsLand())
                      .and(Matches.unitIsNotInfrastructure())
                      .and(u -> !u.hasMovementLeft() && u.getMaxMovementAllowed() > 0))) {
            entrants.add(u.getId().toString());
            change.add(
                ChangeFactory.unitPropertyChange(
                    u,
                    new BigDecimal(u.getMaxMovementAllowed() - 1),
                    Unit.PropertyName.ALREADY_MOVED));
          }
        }
      }
      if (!entrants.isEmpty()) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, entrants, "fallEntrants"));
        bridge.addChange(change);
      }
    }

    /** {@code player}'s answer, or the first option. */
    private Territory ask(
        final GamePlayer player,
        final CivilWarChoice choice,
        final String question,
        final List<Territory> options) {
      if (options.size() == 1) {
        return options.get(0);
      }
      final Player remote = bridge.getRemotePlayer(player);
      final Territory answer =
          remote == null
              ? null
              : remote.chooseCivilWarZone(player, choice, question, List.copyOf(options));
      return answer != null && options.contains(answer) ? answer : options.get(0);
    }
  }

  /**
   * Rule 4.11: "Free France will become "France" again with Paris as its Capital"; "Vichy: If Paris
   * is liberated. All remaining Vichy units and land zones subsequently join France."
   *
   * <ul>
   *   <li>The nation is no longer surrendered; it does not surrender again ({@link #reason}).
   *   <li>It takes over the successor's relationships, and its land zones, units, units in hand,
   *       PUs and controlled Minor Powers; the successor's Capital is no longer one.
   *   <li>The puppet's land zones, units and units in hand become the nation's; its PUs are lost
   *       (the user's reading); Lend-lease to it is cancelled.
   *   <li>Rule 10.10.1: the land zones it Originally owned that its allies possess are returned to
   *       it, with the facilities in them ("As soon as Paris is liberated and Free France becomes
   *       France (a Major Power), Aquitaine would be immediately returned to France").
   *   <li>Units at war with the possessor of the land zone they are in, where the nation is one of
   *       the two, go to the nearest land zone of their own or an ally's, ships in port put to sea,
   *       and its enemies' facilities in its land zones become its own (my readings).
   * </ul>
   *
   * <p>APPROX: France keeps its own technologies and records; Free France's are not passed on.
   */
  private static final class Rise {
    private final IDelegateBridge bridge;
    private final GameData data;
    private final GamePlayer nation;
    private final GamePlayer successor;
    private final @Nullable GamePlayer puppet;

    Rise(final IDelegateBridge bridge, final GamePlayer nation) {
      this.bridge = bridge;
      this.data = bridge.getData();
      this.nation = nation;
      final Rules rules = Rules.of(nation).orElseThrow();
      this.successor = rules.player(data, "successor");
      this.puppet = rules.player(data, "puppet");
    }

    private void event(final String text, final Collection<Unit> units) {
      bridge.getHistoryWriter().addChildToEvent(text, new ArrayList<>(units));
    }

    void happen() {
      final PlayerAttachment pa = PlayerAttachment.get(nation);
      bridge
          .getHistoryWriter()
          .startEvent(
              name(nation) + " is resurrected: " + names(pa.getSurrendersWithout()) + " liberated");
      bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, false, "surrendered"));
      relationships();
      join(successor, true);
      noCapital(successor);
      for (final GamePlayer minor : data.getPlayerList().getPlayers()) {
        if (Control.controls(data, successor, minor)) {
          bridge.addChange(Control.change(data, minor, nation));
          bridge.getHistoryWriter().addChildToEvent(name(nation) + " Controls " + name(minor));
        }
      }
      if (puppet != null) {
        join(puppet, false);
      }
      returned();
      sortOut();
      bridge
          .getDisplayChannelBroadcaster()
          .reportMessageToAll(
              "<html>"
                  + name(nation)
                  + " is resurrected: "
                  + names(pa.getSurrendersWithout())
                  + " has been liberated.<br>"
                  + name(successor)
                  + (puppet == null ? "" : " and " + name(puppet))
                  + " join "
                  + name(nation)
                  + ".</html>",
              name(nation) + " is resurrected",
              false,
              false,
              false);
    }

    private void relationships() {
      final RelationshipTracker tracker = data.getRelationshipTracker();
      for (final GamePlayer p : data.getPlayerList().getPlayers()) {
        if (p.equals(nation) || p.equals(successor)) {
          continue;
        }
        Fall.relate(bridge, nation, p, tracker.getRelationshipType(successor, p));
      }
    }

    /** {@code from}'s land zones and units become the nation's, and its PUs if {@code pus}. */
    private void join(final GamePlayer from, final boolean pus) {
      final CompositeChange change = new CompositeChange();
      final List<Territory> zones = new ArrayList<>();
      final List<Unit> units = new ArrayList<>();
      for (final Territory t : data.getMap().getTerritories()) {
        final List<Unit> here = t.getMatches(Matches.unitIsOwnedBy(from));
        if (!here.isEmpty()) {
          change.add(ChangeFactory.changeOwner(here, nation, t));
          units.addAll(here);
        }
        if (!t.isWater() && t.isOwnedBy(from)) {
          change.add(ChangeFactory.changeOwner(t, nation));
          zones.add(t);
        }
      }
      if (!change.isEmpty()) {
        bridge.addChange(change);
      }
      if (!zones.isEmpty()) {
        bridge
            .getHistoryWriter()
            .addChildToEvent(
                name(from) + "'s land zones join " + name(nation) + ": " + names(zones));
      }
      if (!units.isEmpty()) {
        event(
            name(from)
                + "'s units join "
                + name(nation)
                + ": "
                + MyFormatter.unitsToTextNoOwner(units),
            units);
      }
      MinorAlignments.absorb(bridge, from, nation, pus);
    }

    private void noCapital(final GamePlayer player) {
      final CompositeChange change = new CompositeChange();
      for (final Territory t : TerritoryAttachment.getAllCapitals(player, data.getMap())) {
        TerritoryAttachment.get(t)
            .ifPresent(ta -> change.add(ChangeFactory.attachmentPropertyReset(ta, "capital")));
      }
      if (!change.isEmpty()) {
        bridge.addChange(change);
      }
    }

    /** Rule 10.10.1: its allies return the land zones it Originally owned. */
    private void returned() {
      final List<Territory> zones = new ArrayList<>();
      for (final Territory t : OriginalOwnerTracker.getOriginallyOwned(data, nation)) {
        final GamePlayer holder = t.getOwner();
        if (t.isWater()
            || holder.isNull()
            || holder.equals(nation)
            || !friends(data, nation, holder)) {
          continue;
        }
        final CompositeChange change = new CompositeChange();
        change.add(ChangeFactory.changeOwner(t, nation));
        final List<Unit> facilities =
            t.getMatches(
                Matches.unitIsOwnedBy(holder).and(Matches.unitIsInfrastructureAndNotInPort()));
        if (!facilities.isEmpty()) {
          change.add(ChangeFactory.changeOwner(facilities, nation, t));
        }
        bridge.addChange(change);
        zones.add(t);
      }
      if (!zones.isEmpty()) {
        bridge
            .getHistoryWriter()
            .addChildToEvent("Returned to " + name(nation) + ": " + names(zones));
      }
    }

    /** Units at war with where they are, where the nation is one of the two. */
    private void sortOut() {
      for (final Territory t : data.getMap().getTerritories()) {
        final GamePlayer holder = t.getOwner();
        if (t.isWater() || holder.isNull()) {
          continue;
        }
        final Predicate<Unit> misplaced =
            u -> u.getOwner().isAtWar(holder) && (u.isOwnedBy(nation) || holder.equals(nation));
        if (holder.equals(nation)) {
          final List<Unit> facilities =
              t.getMatches(misplaced.and(Matches.unitIsInfrastructureAndNotInPort()));
          if (!facilities.isEmpty()) {
            bridge.addChange(ChangeFactory.changeOwner(facilities, nation, t));
            event("Facilities in " + t.getName() + " become " + name(nation) + "'s", facilities);
          }
        }
        Fall.leavePorts(bridge, List.of(t), misplaced);
        final Map<GamePlayer, List<Unit>> byOwner = new LinkedHashMap<>();
        t.getMatches(misplaced.and(Matches.unitIsNotInfrastructure()).and(u -> !InPort.isInPort(u)))
            .forEach(u -> byOwner.computeIfAbsent(u.getOwner(), k -> new ArrayList<>()).add(u));
        byOwner.forEach(
            (owner, units) -> {
              final Optional<Territory> to =
                  nearest(t, z -> z.isOwnedBy(owner) || owner.isAllied(z.getOwner()));
              if (to.isPresent()) {
                bridge.addChange(ChangeFactory.moveUnits(t, to.get(), units));
                event(
                    name(owner) + "'s units leave " + t.getName() + " for " + to.get().getName(),
                    units);
              } else {
                bridge.addChange(ChangeFactory.removeUnits(t, units));
                event(
                    name(owner)
                        + "'s units with nowhere to go from "
                        + t.getName()
                        + " are eliminated",
                    units);
              }
            });
      }
    }

    private Optional<Territory> nearest(final Territory from, final Predicate<Territory> match) {
      final Set<Territory> seen = new HashSet<>(Set.of(from));
      Set<Territory> edge = Set.of(from);
      while (!edge.isEmpty()) {
        final Set<Territory> next = new HashSet<>();
        edge.forEach(t -> next.addAll(data.getMap().getNeighbors(t)));
        next.removeAll(seen);
        seen.addAll(next);
        final Optional<Territory> found =
            next.stream()
                .filter(t -> !t.isWater() && !t.getOwner().isNull())
                .filter(match)
                .min(Comparator.comparing(Territory::getName));
        if (found.isPresent()) {
          return found;
        }
        edge = next;
      }
      return Optional.empty();
    }
  }
}
