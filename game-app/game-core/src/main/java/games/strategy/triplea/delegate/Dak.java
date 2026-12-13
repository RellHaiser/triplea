package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import games.strategy.triplea.delegate.data.DakChoice;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * A corps of a nation's land units sent abroad by Supply Path (e.g. Global War 1936 rule 15.1,
 * Germany's Deutsches Afrika Korps: "Once per game, DAK can be created in the Production Phase by
 * moving German units in a Supply Path and already on the board to the place units box").
 *
 * <p>An ability of kind "dak" ({@link Abilities}):
 *
 * <ul>
 *   <li>Its units are twins ("{@code twins}_name" unit types, e.g. dak_infantry), which work as the
 *       unit types they are named after; the game data gives them their own rules (rule 15.1: DAK
 *       units are unaffected by desert terrain rules).
 *   <li>Prerequisite: the nation {@code whileAtWar} is at war with a Major Power of the alliance
 *       {@code withAlliance}.
 *   <li>Creation, once per game, at the start of the nation's purchase step: its land units of the
 *       groups' types ("group1", "group2", ...: a most, then unit types; a unit counts in every
 *       group it is in, and none may hold more than its most) in land zones its Supply Paths reach
 *       go to its units to place as their twins, for {@code costPerUnit} PUs each, at most {@code
 *       maxCost} in all. Offered only when a zone of {@code to} can be reached.
 *   <li>Transfer, at the end of its place step: its twins among its units to place go by Supply
 *       Path ({@link SupplyPaths#deliveryRoute}, from its Home Country) to one land zone of {@code
 *       to} that it or an ally has possessed since the start of the turn, each one a delivery of
 *       its own that interdiction ({@link Interdiction}) may eliminate. With no such zone they
 *       wait.
 *   <li>Replacements, in a later purchase step while the prerequisite holds: each twin eliminated
 *       (lost in any way) may be replaced by one of its type for {@code replacementCost} PUs, sent
 *       the same way.
 *   <li>Recall, at the end of its non-combat movement: twins on the board outside its Home Country
 *       with a Supply Path may go to one land zone of its Home Country, each one a delivery of its
 *       own. They stay twins.
 *   <li>Upgrades: a twin upgraded becomes the twin of the upgrade's type, when there is one.
 * </ul>
 *
 * <p>PlayerAttachment abilitiesUsed records the round of creation under the ability's name and the
 * corps' strength under "name#roster" ("type*count" joined by ","), against which the twins still
 * alive (on the board or to place) are counted for replacements.
 */
@UtilityClass
public final class Dak {

  public static final String KIND = "dak";

  /** A group of the corps' unit types and the most units of them it may have. */
  record Group(int max, Set<String> types) {}

  private static Optional<Ability> ability(final @Nullable GamePlayer nation) {
    return Abilities.of(nation, KIND).stream().findFirst();
  }

  private static String prefix(final Ability a) {
    return a.get("twins") + "_";
  }

  private static boolean isTwin(final Ability a, final Unit u) {
    return u.isOwnedBy(a.nation()) && u.getType().getName().startsWith(prefix(a));
  }

  /** Whether {@code u} is a unit of its owner's corps (a twin). */
  public static boolean isDak(final Unit u) {
    final GamePlayer owner = u.getOwner();
    if (owner == null || owner.isNull()) {
      return false;
    }
    return ability(owner).map(a -> isTwin(a, u)).orElse(false);
  }

  static List<Group> groups(final Ability a) {
    final List<Group> out = new ArrayList<>();
    for (int i = 1; a.get("group" + i) != null; i++) {
      final List<String> parts = a.list("group" + i);
      out.add(
          new Group(Integer.parseInt(parts.get(0)), Set.copyOf(parts.subList(1, parts.size()))));
    }
    return out;
  }

  private static int pus(final GameData data, final GamePlayer player) {
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    return player.getResources().getQuantity(pus);
  }

  private static Change pay(final GameData data, final GamePlayer player, final int cost) {
    return ChangeFactory.changeResourcesChange(
        player, data.getResourceList().getResourceOrThrow(Constants.PUS), -cost);
  }

  /** The cost of a corps of {@code n} units. */
  static int cost(final Ability a, final int n) {
    return Math.min(n * a.integer("costPerUnit"), a.integer("maxCost"));
  }

  /** Whether the prerequisite holds: whileAtWar is at war with a Major Power of withAlliance. */
  public static boolean prerequisite(final GameData data, final Ability a) {
    final GamePlayer nation = data.getPlayerList().getPlayerId(a.get("whileAtWar"));
    if (nation == null) {
      return false;
    }
    return data.getPlayerList().getPlayers().stream()
        .anyMatch(
            q -> {
              final PlayerAttachment pa = PlayerAttachment.get(q);
              return pa != null
                  && pa.isMajorPower()
                  && data.getAllianceTracker()
                      .getAlliancesPlayerIsIn(q)
                      .contains(a.get("withAlliance"))
                  && data.getRelationshipTracker().isAtWar(nation, q);
            });
  }

  // --- where it goes --------------------------------------------------------------------------

  /** {@code player}'s Supply Path from its Home Country to {@code t} (possessed by an ally). */
  static Optional<SupplyPaths.Delivery> route(
      final GameData data, final GamePlayer player, final Territory t) {
    if (!SupplyPaths.inUse(data)) {
      return Optional.of(new SupplyPaths.Delivery(t, List.of()));
    }
    final GamePlayer owner = t.getOwner();
    return SupplyPaths.deliveryRoute(
        data,
        player,
        owner,
        Set.of(t),
        false,
        0,
        Interdiction.seaCost(data, player, owner),
        Interdiction.stepCost(data, player));
  }

  private static boolean friendly(final GameData data, final GamePlayer player, final Territory t) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    return !t.isWater()
        && (t.isOwnedBy(player) || data.getRelationshipTracker().isAllied(player, t.getOwner()))
        && !tracker.wasConquered(t);
  }

  /** The land zones of {@code to} that are Friendly now: possessed since the start of the turn. */
  public static List<Territory> friendlyDestinations(final GameData data, final GamePlayer player) {
    final Optional<Ability> a = ability(player);
    if (a.isEmpty()) {
      return List.of();
    }
    final List<Territory> out = new ArrayList<>();
    for (final String name : a.get().list("to")) {
      final Territory t = data.getMap().getTerritoryOrNull(name);
      if (t != null && friendly(data, player, t)) {
        out.add(t);
      }
    }
    out.sort(Comparator.comparing(Territory::getName));
    return out;
  }

  /** The Friendly land zones of {@code to} a Supply Path reaches now. */
  public static List<Territory> destinations(final GameData data, final GamePlayer player) {
    return friendlyDestinations(data, player).stream()
        .filter(t -> route(data, player, t).isPresent())
        .toList();
  }

  // --- the corps' strength --------------------------------------------------------------------

  private static String rosterKey(final Ability a) {
    return a.name() + "#roster";
  }

  static IntegerMap<String> roster(final Ability a) {
    final IntegerMap<String> out = new IntegerMap<>();
    final String value = Abilities.recorded(a.nation(), rosterKey(a)).orElse("");
    for (final String part : value.split(",")) {
      final String[] tc = part.split("\\*");
      if (tc.length == 2) {
        out.add(tc[0], Integer.parseInt(tc[1]));
      }
    }
    return out;
  }

  private static Change rosterChange(final Ability a, final IntegerMap<String> roster) {
    final String value =
        roster.keySet().stream()
            .filter(t -> roster.getInt(t) > 0)
            .sorted()
            .map(t -> t + "*" + roster.getInt(t))
            .collect(Collectors.joining(","));
    return Abilities.recordChange(a.nation(), rosterKey(a), value);
  }

  /** The twins alive, by type: on the board and among the units to place. */
  static IntegerMap<String> alive(final GameData data, final Ability a) {
    final IntegerMap<String> out = new IntegerMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (isTwin(a, u)) {
          out.add(u.getType().getName(), 1);
        }
      }
    }
    for (final Unit u : a.nation().getUnitCollection()) {
      if (isTwin(a, u)) {
        out.add(u.getType().getName(), 1);
      }
    }
    return out;
  }

  /** The twins eliminated that may be replaced, by type. */
  public static IntegerMap<UnitType> missing(final GameData data, final GamePlayer player) {
    final IntegerMap<UnitType> out = new IntegerMap<>();
    final Optional<Ability> a = ability(player);
    if (a.isEmpty()) {
      return out;
    }
    final IntegerMap<String> roster = roster(a.get());
    final IntegerMap<String> alive = alive(data, a.get());
    for (final String type : roster.keySet().stream().sorted().toList()) {
      final int n = roster.getInt(type) - alive.getInt(type);
      final Optional<UnitType> ut = data.getUnitTypeList().getUnitType(type);
      if (n > 0 && ut.isPresent()) {
        out.put(ut.get(), n);
      }
    }
    return out;
  }

  // --- creation and replacements, at the start of the purchase step ---------------------------

  /** The units {@code player} may move to its corps now, by land zone; empty if it may not. */
  public static Map<Territory, List<Unit>> creationCandidates(
      final GameData data, final GamePlayer player) {
    final Optional<Ability> a = ability(player);
    if (a.isEmpty()
        || Abilities.recorded(player, a.get().name()).isPresent()
        || !prerequisite(data, a.get())
        || pus(data, player) < a.get().integer("costPerUnit")
        || destinations(data, player).isEmpty()) {
      return Map.of();
    }
    final Set<String> types = new HashSet<>();
    groups(a.get()).forEach(g -> types.addAll(g.types()));
    final Set<Territory> supplied =
        SupplyPaths.inUse(data) ? SupplyPaths.of(data, player).land() : null;
    final Map<Territory, List<Unit>> out = new LinkedHashMap<>();
    data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && (supplied == null || supplied.contains(t)))
        .sorted(Comparator.comparing(Territory::getName))
        .forEach(
            t -> {
              final List<Unit> units =
                  t.getUnits().stream()
                      .filter(u -> u.isOwnedBy(player) && types.contains(u.getType().getName()))
                      .sorted(
                          Comparator.comparing((Unit u) -> u.getType().getName())
                              .thenComparing(u -> u.getId().toString()))
                      .toList();
              if (!units.isEmpty()) {
                out.put(t, units);
              }
            });
    return out;
  }

  /** Of {@code chosen}, in order, those that fit the groups and {@code pus}. */
  static List<Unit> fit(
      final Ability a,
      final Collection<Unit> chosen,
      final Map<Territory, List<Unit>> candidates,
      final int pus) {
    final Map<UUID, Unit> allowed = new LinkedHashMap<>();
    candidates.values().forEach(l -> l.forEach(u -> allowed.put(u.getId(), u)));
    final List<Group> groups = groups(a);
    final IntegerMap<Group> used = new IntegerMap<>();
    final List<Unit> out = new ArrayList<>();
    for (final Unit c : chosen == null ? List.<Unit>of() : chosen) {
      final Unit u = c == null ? null : allowed.remove(c.getId());
      if (u == null) {
        continue;
      }
      final List<Group> in =
          groups.stream().filter(g -> g.types().contains(u.getType().getName())).toList();
      if (in.isEmpty()
          || in.stream().anyMatch(g -> used.getInt(g) >= g.max())
          || cost(a, out.size() + 1) > pus) {
        continue;
      }
      in.forEach(g -> used.add(g, 1));
      out.add(u);
    }
    return out;
  }

  private static String limits(final Ability a) {
    return groups(a).stream()
        .map(
            g ->
                "at most "
                    + g.max()
                    + " of "
                    + g.types().stream()
                        .sorted()
                        .map(t -> t.replace('_', ' '))
                        .collect(Collectors.joining(", ")))
        .collect(Collectors.joining("; "));
  }

  /** The start of {@code player}'s purchase step: its corps may be created or replenished. */
  public static void atPurchaseStart(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    if (GameStepPropertiesHelper.isBid(data)) {
      return;
    }
    final Optional<Ability> a = ability(player);
    if (a.isEmpty()) {
      return;
    }
    create(bridge, player, a.get());
    replace(bridge, player, a.get());
  }

  private static void create(
      final IDelegateBridge bridge, final GamePlayer player, final Ability a) {
    final GameData data = bridge.getData();
    final Map<Territory, List<Unit>> candidates = creationCandidates(data, player);
    if (candidates.isEmpty()) {
      return;
    }
    final String question =
        "Create the "
            + a.name()
            + "? Choose the units that join it ("
            + limits(a)
            + "; "
            + a.integer("costPerUnit")
            + " PU each, at most "
            + a.integer("maxCost")
            + " PUs). They go to "
            + String.join(", ", a.list("to"))
            + " at the end of the Place Units Phase. None: not now.";
    final Collection<Unit> chosen =
        bridge
            .getRemotePlayer(player)
            .chooseDakUnits(player, DakChoice.CREATE, question, candidates);
    final List<Unit> units = fit(a, chosen, candidates, pus(data, player));
    if (units.isEmpty()) {
      return;
    }
    final Map<Unit, Territory> from = new LinkedHashMap<>();
    candidates.forEach((t, l) -> l.forEach(u -> from.put(u, t)));
    final int cost = cost(a, units.size());
    final CompositeChange change = new CompositeChange();
    final List<Unit> twins = new ArrayList<>();
    final IntegerMap<String> roster = new IntegerMap<>();
    final List<String> lines = new ArrayList<>();
    for (final Unit u : units) {
      final UnitType twin =
          data.getUnitTypeList().getUnitTypeOrThrow(prefix(a) + u.getType().getName());
      change.add(ChangeFactory.removeUnits(from.get(u), List.of(u)));
      twins.add(twin.create(player));
      roster.add(twin.getName(), 1);
      lines.add(u.getType().getName().replace('_', ' ') + " from " + from.get(u).getName());
    }
    change.add(ChangeFactory.addUnits(player, twins));
    change.add(pay(data, player, cost));
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " creates the "
                + a.name()
                + " for "
                + cost
                + " PUs: "
                + String.join(", ", lines),
            twins);
    bridge.addChange(change);
    // one after the other: each records the whole of abilitiesUsed
    Abilities.record(bridge, player, a.name(), String.valueOf(data.getSequence().getRound()));
    bridge.addChange(rosterChange(a, roster));
  }

  private static void replace(
      final IDelegateBridge bridge, final GamePlayer player, final Ability a) {
    final GameData data = bridge.getData();
    final int round = data.getSequence().getRound();
    final Optional<String> created = Abilities.recorded(player, a.name());
    final int each = a.integer("replacementCost");
    if (created.isEmpty()
        || Integer.parseInt(created.get()) >= round
        || !prerequisite(data, a)
        || pus(data, player) < each) {
      return;
    }
    final IntegerMap<UnitType> missing = missing(data, player);
    if (missing.isEmpty()) {
      return;
    }
    final IntegerMap<UnitType> chosen =
        bridge
            .getRemotePlayer(player)
            .chooseDakReplacements(
                player,
                "Replace eliminated units of the "
                    + a.name()
                    + "? "
                    + each
                    + " PU each; they go to "
                    + String.join(", ", a.list("to"))
                    + " at the end of the Place Units Phase.",
                missing);
    int left = pus(data, player) / each;
    final List<Unit> twins = new ArrayList<>();
    for (final UnitType type :
        missing.keySet().stream().sorted(Comparator.comparing(UnitType::getName)).toList()) {
      final int n =
          Math.min(Math.min(chosen == null ? 0 : chosen.getInt(type), missing.getInt(type)), left);
      for (int i = 0; i < n; i++) {
        twins.add(type.create(player));
      }
      left -= Math.max(n, 0);
    }
    if (twins.isEmpty()) {
      return;
    }
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.addUnits(player, twins));
    change.add(pay(data, player, twins.size() * each));
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " replaces units of the "
                + a.name()
                + " for "
                + twins.size() * each
                + " PUs: "
                + twins.stream()
                    .map(u -> u.getType().getName().replace('_', ' '))
                    .collect(Collectors.joining(", ")),
            twins);
    bridge.addChange(change);
  }

  // --- transfer, at the end of the place step -------------------------------------------------

  private static String by(final SupplyPaths.Delivery delivery) {
    return delivery.seas().isEmpty()
        ? "by land"
        : "by "
            + delivery.seas().stream().map(Territory::getName).collect(Collectors.joining(", "));
  }

  private static Territory valid(final List<Territory> options, final @Nullable Territory chosen) {
    return chosen != null && options.contains(chosen) ? chosen : options.get(0);
  }

  /** Whether interdiction eliminates {@code unit} on its way along {@code delivery}. */
  private static boolean interdicted(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final GamePlayer recipient,
      final SupplyPaths.Delivery delivery,
      final Unit unit,
      final Ability a) {
    final GameData data = bridge.getData();
    return Interdiction.inUse(data)
        && !delivery.seas().isEmpty()
        && Interdiction.roll(
                    bridge,
                    player,
                    recipient,
                    Interdiction.along(data, player, recipient, delivery.seas()),
                    "a " + unit.getType().getName().replace('_', ' ') + " of the " + a.name(),
                    () -> {})
                .hits()
            > 0;
  }

  /** The end of {@code player}'s place step: its corps' units to place go abroad. */
  public static void transfer(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final Optional<Ability> a = ability(player);
    if (a.isEmpty()) {
      return;
    }
    final List<Unit> waiting =
        player.getUnitCollection().getMatches(u -> isTwin(a.get(), u)).stream()
            .sorted(
                Comparator.comparing((Unit u) -> u.getType().getName())
                    .thenComparing(u -> u.getId().toString()))
            .toList();
    if (waiting.isEmpty()) {
      return;
    }
    final List<Territory> zones = destinations(data, player);
    if (zones.isEmpty()) {
      bridge
          .getHistoryWriter()
          .startEvent(
              "The "
                  + a.get().name()
                  + " waits: no Supply Path to "
                  + String.join(", ", a.get().list("to")),
              waiting);
      return;
    }
    final Territory where =
        valid(
            zones,
            bridge
                .getRemotePlayer(player)
                .chooseCivilWarZone(
                    player,
                    CivilWarChoice.DAK,
                    "Where does the " + a.get().name() + " go?",
                    List.copyOf(zones)));
    final SupplyPaths.Delivery delivery = route(data, player, where).orElseThrow();
    bridge
        .getHistoryWriter()
        .startEvent(
            "The " + a.get().name() + " goes to " + where.getName() + " " + by(delivery), waiting);
    final GamePlayer recipient = where.getOwner();
    for (final Unit u : waiting) {
      if (interdicted(bridge, player, recipient, delivery, u, a.get())) {
        bridge
            .getHistoryWriter()
            .addChildToEvent(
                "The " + u.getType().getName().replace('_', ' ') + " is eliminated by interdiction",
                List.of(u));
        bridge.addChange(ChangeFactory.removeUnits(player, List.of(u)));
        continue;
      }
      final CompositeChange change = new CompositeChange();
      change.add(ChangeFactory.removeUnits(player, List.of(u)));
      change.add(ChangeFactory.addUnits(where, List.of(u)));
      bridge.addChange(change);
    }
  }

  // --- recall, at the end of the non-combat movement ------------------------------------------

  /** The corps' units {@code player} may recall now, by land zone. */
  public static Map<Territory, List<Unit>> recallable(
      final GameData data, final GamePlayer player) {
    final Optional<Ability> a = ability(player);
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (a.isEmpty() || pa == null || homeZones(data, player).isEmpty()) {
      return Map.of();
    }
    final Set<Territory> home = Set.copyOf(pa.getHomeCountry());
    final Map<Territory, List<Unit>> out = new LinkedHashMap<>();
    data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && !home.contains(t))
        .sorted(Comparator.comparing(Territory::getName))
        .forEach(
            t -> {
              final List<Unit> units =
                  t.getUnits().stream()
                      .filter(u -> isTwin(a.get(), u))
                      .sorted(
                          Comparator.comparing((Unit u) -> u.getType().getName())
                              .thenComparing(u -> u.getId().toString()))
                      .toList();
              if (!units.isEmpty()
                  && friendly(data, player, t)
                  && route(data, player, t).isPresent()) {
                out.put(t, units);
              }
            });
    return out;
  }

  private static List<Territory> homeZones(final GameData data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    return pa == null
        ? List.of()
        : pa.getHomeCountry().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(player) && !tracker.wasConquered(t))
            .sorted(Comparator.comparing(Territory::getName))
            .toList();
  }

  /** The end of {@code player}'s non-combat movement: it may recall its corps' units. */
  public static void recall(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final Optional<Ability> a = ability(player);
    if (a.isEmpty()) {
      return;
    }
    final Map<Territory, List<Unit>> recallable = recallable(data, player);
    if (recallable.isEmpty()) {
      return;
    }
    final Collection<Unit> chosen =
        bridge
            .getRemotePlayer(player)
            .chooseDakUnits(
                player,
                DakChoice.RECALL,
                "Recall units of the "
                    + a.get().name()
                    + " to "
                    + player.getName().replace('_', ' ')
                    + "'s Home Country? None: not now.",
                recallable);
    final Map<UUID, Territory> at = new LinkedHashMap<>();
    final Map<UUID, Unit> byId = new LinkedHashMap<>();
    recallable.forEach(
        (t, l) ->
            l.forEach(
                u -> {
                  at.put(u.getId(), t);
                  byId.put(u.getId(), u);
                }));
    final List<Unit> units = new ArrayList<>();
    for (final Unit c : chosen == null ? List.<Unit>of() : chosen) {
      final Unit u = c == null ? null : byId.remove(c.getId());
      if (u != null) {
        units.add(u);
      }
    }
    if (units.isEmpty()) {
      return;
    }
    final List<Territory> zones = homeZones(data, player);
    final Territory chosenZone =
        bridge
            .getRemotePlayer(player)
            .chooseCivilWarZone(
                player,
                CivilWarChoice.DAK_RECALL,
                "Where in "
                    + player.getName().replace('_', ' ')
                    + "'s Home Country do they go? None: no recall.",
                List.copyOf(zones));
    if (chosenZone == null || !zones.contains(chosenZone)) {
      return;
    }
    for (final Unit u : units) {
      final Territory from = at.get(u.getId());
      final SupplyPaths.Delivery delivery = route(data, player, from).orElse(null);
      if (delivery == null) {
        continue;
      }
      bridge
          .getHistoryWriter()
          .startEvent(
              player.getName()
                  + " recalls a "
                  + u.getType().getName().replace('_', ' ')
                  + " of the "
                  + a.get().name()
                  + " from "
                  + from.getName()
                  + " to "
                  + chosenZone.getName()
                  + " "
                  + by(delivery),
              List.of(u));
      if (interdicted(bridge, player, from.getOwner(), delivery, u, a.get())) {
        bridge
            .getHistoryWriter()
            .addChildToEvent(
                "The " + u.getType().getName().replace('_', ' ') + " is eliminated by interdiction",
                List.of(u));
        bridge.addChange(ChangeFactory.removeUnits(from, List.of(u)));
        continue;
      }
      final CompositeChange change = new CompositeChange();
      change.add(ChangeFactory.removeUnits(from, List.of(u)));
      change.add(ChangeFactory.addUnits(chosenZone, List.of(u)));
      bridge.addChange(change);
    }
  }

  // --- upgrades -------------------------------------------------------------------------------

  /** The type {@code old}, upgraded to {@code target}, becomes: a twin's is the twin of it. */
  public static UnitType upgradeTarget(final GameData data, final Unit old, final UnitType target) {
    final Optional<Ability> a = ability(old.getOwner());
    if (a.isEmpty() || !isTwin(a.get(), old)) {
      return target;
    }
    return data.getUnitTypeList().getUnitType(prefix(a.get()) + target.getName()).orElse(target);
  }

  /**
   * The change to the corps' strength when the units {@code olds} have been upgraded to the units
   * {@code news} (in the same order).
   */
  public static Change upgraded(final List<Unit> olds, final List<Unit> news) {
    final CompositeChange change = new CompositeChange();
    final Map<GamePlayer, IntegerMap<String>> rosters = new LinkedHashMap<>();
    for (int i = 0; i < olds.size() && i < news.size(); i++) {
      final Unit old = olds.get(i);
      final Optional<Ability> a = ability(old.getOwner());
      if (a.isEmpty() || !isTwin(a.get(), old)) {
        continue;
      }
      final IntegerMap<String> roster =
          rosters.computeIfAbsent(old.getOwner(), p -> roster(a.get()));
      roster.add(old.getType().getName(), -1);
      if (isTwin(a.get(), news.get(i))) {
        roster.add(news.get(i).getType().getName(), 1);
      }
    }
    rosters.forEach((p, r) -> change.add(rosterChange(ability(p).orElseThrow(), r)));
    return change;
  }
}
