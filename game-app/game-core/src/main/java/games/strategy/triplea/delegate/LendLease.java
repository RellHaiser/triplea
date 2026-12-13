package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.RepairRule;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TechAbilityAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Lend-lease (e.g. Global War 1936 rules 8.7, 12.4), on with the properties "Lend-lease" and
 * "Supply Paths": a Major Power (PlayerAttachment majorPower) sends units, facility repairs and
 * upgrades to other players.
 *
 * <ul>
 *   <li>Declared in the sender's purchase step ({@link #declare}), one per recipient a turn: a unit
 *       bought for it (a type with UnitAttachment canBeLendLeased, at its production rule's cost),
 *       one waiting in the sender's units to place (e.g. finished on the build queue), or the full
 *       repair of one of the recipient's damaged facilities (at its repair cost). The units wait,
 *       marked for the recipient (Unit lendLeaseTo), in the sender's units to place; it does not
 *       place them.
 *   <li>Who may send to whom: PlayerAttachment lendLease ("recipient:yes|no|atWar|group:name"),
 *       lendLeaseMinimumIncome; and always one per recipient a turn, never to a player without a
 *       Home Country, at war with a member of the sender's alliance, in the alliance of a Major
 *       Power at war with one of the sender's alliance, or that has attempted to interdict
 *       Lend-lease of the sender's alliance. "group:name": one sender of the sender's alliance per
 *       round for all the recipients of the group.
 *   <li>Delivered at the end of the sender's place step ({@link #deliver}), along the Supply Path
 *       of {@link SupplyPaths#lendLeaseRoute} with the fewest expected interdiction hits, plus
 *       PlayerAttachment lendLeaseRangeBonus for the recipient. {@link Interdiction}: one hit
 *       eliminates it. A delivery with no path, or barred now, waits for the next turn. By air
 *       instead, uninterdicted, whenever {@link #airDelivery} finds a flight (e.g. Global War 1936
 *       rule 15.6, International Red Aid).
 *   <li>Arrival: a unit becomes the recipient's in the destination land zone (a naval unit in the
 *       sea zone it arrives by), as its lendLeasedAs type, then as the recipient's technology turns
 *       that type (TechAbilityAttachment unitsBecome); a base or an upgrade goes to the recipient's
 *       units to place (Unit lendLeased: placed without a factory, only in its Home Country); a
 *       repair is made at the start of the recipient's next purchase step.
 *   <li>To players in PlayerAttachment lendLeaseAdvances also IPP for the next stage of a ship on
 *       their build queue (e.g. Global War 1936 rule 4.11.2, Vichy's). It is delivered like a
 *       repair, and the ship advances at the start of the recipient's next purchase step: its
 *       payment for that turn.
 * </ul>
 */
@UtilityClass
public final class LendLease {

  /** What a Lend-lease is. */
  public enum Kind {
    /** A unit bought for it. */
    BUY,
    /** A unit waiting in the sender's units to place. */
    HELD,
    /** The full repair of one of the recipient's facilities. */
    REPAIR,
    /** The payment of one stage of one of the recipient's ships on its build queue. */
    ADVANCE
  }

  /**
   * One Lend-lease: to whom, and the unit type (BUY), unit (HELD), facility (REPAIR) or ship on the
   * recipient's build queue (ADVANCE).
   */
  public record Order(GamePlayer recipient, Kind kind, @Nullable UnitType type, @Nullable Unit unit)
      implements Serializable {
    @Serial private static final long serialVersionUID = 1L;

    public static Order buy(final GamePlayer recipient, final UnitType type) {
      return new Order(recipient, Kind.BUY, type, null);
    }

    public static Order held(final GamePlayer recipient, final Unit unit) {
      return new Order(recipient, Kind.HELD, null, unit);
    }

    public static Order repair(final GamePlayer recipient, final Unit facility) {
      return new Order(recipient, Kind.REPAIR, null, facility);
    }

    public static Order advance(final GamePlayer recipient, final Unit ship) {
      return new Order(recipient, Kind.ADVANCE, null, ship);
    }

    /** Whether it pays for something of the recipient's rather than sending it a unit. */
    boolean isPayment() {
      return kind == Kind.REPAIR || kind == Kind.ADVANCE;
    }
  }

  /** A Lend-lease the sender may declare, its cost and a description. */
  public record Choice(Order order, int cost, String text) {}

  public static boolean inUse(final GameState data) {
    return Properties.getLendLease(data.getProperties()) && SupplyPaths.inUse(data);
  }

  /** The recipients {@code sender} may declare Lend-lease to now, each with its choices. */
  public static List<GamePlayer> recipients(final GameData data, final GamePlayer sender) {
    final List<GamePlayer> out = new ArrayList<>();
    if (!inUse(data)) {
      return out;
    }
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      if (refusal(data, sender, p).isEmpty() && !choices(data, sender, p).isEmpty()) {
        out.add(p);
      }
    }
    return out;
  }

  /** What {@code sender} may declare to {@code recipient}, whatever it costs. */
  public static List<Choice> choices(
      final GameData data, final GamePlayer sender, final GamePlayer recipient) {
    final List<Choice> out = new ArrayList<>();
    final boolean hasTurn = hasTurn(data, recipient);
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    if (sender.getProductionFrontier() != null) {
      for (final ProductionRule rule : sender.getProductionFrontier().getRules()) {
        final Optional<UnitType> type = singleUnit(rule);
        if (type.isPresent()
            && lendable(type.get())
            && (hasTurn || placedOnArrival(type.get()))
            && rule.getCosts().keySet().stream().allMatch(pus::equals)) {
          out.add(
              new Choice(
                  Order.buy(recipient, type.get()),
                  rule.getCosts().getInt(pus),
                  "Buy " + type.get().getName()));
        }
      }
    }
    final Set<UnitType> held = new LinkedHashSet<>();
    for (final Unit u : sender.getUnitCollection()) {
      if (u.getLendLeaseTo() == null
          && lendable(u.getType())
          && (hasTurn || placedOnArrival(u.getType()))
          && held.add(u.getType())) {
        out.add(
            new Choice(Order.held(recipient, u), 0, "Send a " + u.getType().getName() + " held"));
      }
    }
    if (hasTurn) {
      for (final Territory t : data.getMap().getTerritories()) {
        for (final Unit u : t.getUnits()) {
          if (u.isOwnedBy(recipient)
              && u.getUnitDamage() > 0
              && u.getLendLeaseRepair() == null
              && u.getUnitAttachment().isInfrastructure()
              && !CityBombing.isCity(u)) {
            out.add(
                new Choice(
                    Order.repair(recipient, u),
                    repairCost(data, u),
                    "Repair " + u.getType().getName() + " in " + t.getName()));
          }
        }
      }
      final PlayerAttachment pa = PlayerAttachment.get(sender);
      if (pa != null && pa.getLendLeaseAdvances().contains(recipient.getName())) {
        final Set<UnitType> ships = new LinkedHashSet<>();
        for (final Unit u : recipient.getUnitCollection()) {
          final int cost = stageCost(data, u.getType());
          if (cost > 0
              && BuildStages.unitIsUnderConstruction().test(u)
              && u.getLendLeaseRepair() == null
              && ships.add(u.getType())) {
            out.add(
                new Choice(
                    Order.advance(recipient, u), cost, "Advance its " + u.getType().getName()));
          }
        }
      }
    }
    return out;
  }

  /** Why {@code sender} may not declare Lend-lease to {@code recipient} now; empty if it may. */
  public static Optional<String> refusal(
      final GameData data, final GamePlayer sender, final GamePlayer recipient) {
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    if (!inUse(data) || pa == null || !pa.isMajorPower()) {
      return Optional.of(sender.getName() + " is not a Major Power");
    }
    if (recipient.equals(sender) || recipient.isNull()) {
      return Optional.of("No Lend-lease to oneself");
    }
    if (StagedTechnology.income(data, sender) < pa.getLendLeaseMinimumIncome()) {
      return Optional.of(
          sender.getName()
              + " sends Lend-lease from "
              + pa.getLendLeaseMinimumIncome()
              + " IPP income");
    }
    final String condition = condition(sender, recipient);
    if (condition.equals("no")) {
      return Optional.of(sender.getName() + " may not send Lend-lease to " + recipient.getName());
    }
    if (condition.equals("atWar") && !atWarWithMajorPower(data, recipient)) {
      return Optional.of(recipient.getName() + " is not at war with a Major Power");
    }
    final int round = data.getSequence().getRound();
    if (pa.getLendLeaseDeclared().contains(round + ":" + recipient.getName())) {
      return Optional.of("One Lend-lease to " + recipient.getName() + " a turn");
    }
    if (condition.startsWith("group:")) {
      for (final GamePlayer other : alliance(data, sender)) {
        if (other.equals(sender)) {
          continue;
        }
        final PlayerAttachment opa = PlayerAttachment.get(other);
        if (opa == null) {
          continue;
        }
        for (final String entry : opa.getLendLeaseDeclared()) {
          final String[] parts = entry.split(":", 2);
          final GamePlayer to = data.getPlayerList().getPlayerId(parts[1]);
          if (parts[0].equals(String.valueOf(round))
              && to != null
              && condition(other, to).equals(condition)) {
            return Optional.of(
                other.getName()
                    + " has sent Lend-lease to "
                    + to.getName()
                    + ": one sender of the alliance a Calendar Turn");
          }
        }
      }
    }
    return barred(data, sender, recipient);
  }

  /**
   * The rules that also stop a delivery: the recipient has no Home Country, is at war with the
   * sender's alliance or allied with a Major Power at war with it, or has attempted to interdict
   * Lend-lease of the sender's alliance.
   */
  public static Optional<String> barred(
      final GameState data, final GamePlayer sender, final GamePlayer recipient) {
    final PlayerAttachment rpa = PlayerAttachment.get(recipient);
    if (rpa == null || rpa.getHomeCountry().isEmpty()) {
      return Optional.of(recipient.getName() + " has no Home Country");
    }
    // e.g. Global War 1936: the sheets' Lend-lease to the Spanish factions ends with their war
    if (CivilWar.over(data, recipient)) {
      return Optional.of(recipient.getName() + "'s civil war is over");
    }
    final Set<GamePlayer> ours = alliance(data, sender);
    for (final GamePlayer p : ours) {
      if (data.getRelationshipTracker().isAtWar(recipient, p)) {
        return Optional.of(recipient.getName() + " is at war with " + p.getName());
      }
      if (rpa.getLendLeaseInterdictionAttempts().contains(p)) {
        return Optional.of(
            recipient.getName() + " has attempted to interdict Lend-lease of " + p.getName());
      }
    }
    final Optional<String> treaty = Treaties.barsLendLease(data, sender, recipient);
    if (treaty.isPresent()) {
      return treaty;
    }
    for (final GamePlayer p : ours) {
      for (final GamePlayer q : alliance(data, recipient)) {
        if (isMajorPower(p) && isMajorPower(q) && data.getRelationshipTracker().isAtWar(p, q)) {
          return Optional.of(p.getName() + " is at war with " + q.getName());
        }
      }
    }
    return Optional.empty();
  }

  /**
   * Declares {@code orders} for {@code sender}: pays for them and marks them. An error, and nothing
   * done, if any may not be declared.
   */
  public static Optional<String> declare(
      final IDelegateBridge bridge, final GamePlayer sender, final List<Order> orders) {
    final GameData data = bridge.getData();
    final Set<GamePlayer> recipients = new HashSet<>();
    int total = 0;
    for (final Order o : orders) {
      if (!recipients.add(o.recipient())) {
        return Optional.of("One Lend-lease to " + o.recipient().getName() + " a turn");
      }
      final Optional<String> refused = refusal(data, sender, o.recipient());
      if (refused.isPresent()) {
        return refused;
      }
      final Optional<Choice> choice =
          choices(data, sender, o.recipient()).stream()
              .filter(c -> matches(c.order(), o))
              .findFirst();
      if (choice.isEmpty()) {
        return Optional.of("Not a Lend-lease " + sender.getName() + " may send now");
      }
      total += choice.get().cost();
    }
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    if (total > sender.getResources().getQuantity(pus)) {
      return Optional.of("Not enough IPP: the Lend-lease costs " + total);
    }
    if (orders.isEmpty()) {
      return Optional.empty();
    }
    final CompositeChange change = new CompositeChange();
    if (total > 0) {
      change.add(ChangeFactory.changeResourcesChange(sender, pus, -total));
    }
    final List<String> declared = new ArrayList<>();
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    final List<String> record = new ArrayList<>(pa.getLendLeaseDeclared());
    final int round = data.getSequence().getRound();
    final Set<Unit> shown = new HashSet<>();
    final Set<GamePlayer> enemies = new LinkedHashSet<>(pa.getLendLeaseToEnemiesOf());
    for (final Order o : orders) {
      final GamePlayer r = o.recipient();
      data.getPlayerList().getPlayers().stream()
          .filter(p -> data.getRelationshipTracker().isAtWar(p, r))
          .forEach(enemies::add);
      switch (o.kind()) {
        case BUY -> {
          final Unit u = o.type().create(1, sender).get(0);
          change.add(ChangeFactory.addUnits(sender, List.of(u)));
          change.add(ChangeFactory.unitPropertyChange(u, r, Unit.PropertyName.LEND_LEASE_TO));
          declared.add("a new " + u.getType().getName() + " to " + r.getName());
          shown.add(u);
        }
        case HELD -> {
          change.add(
              ChangeFactory.unitPropertyChange(o.unit(), r, Unit.PropertyName.LEND_LEASE_TO));
          declared.add("a " + o.unit().getType().getName() + " to " + r.getName());
          shown.add(o.unit());
        }
        case REPAIR -> {
          change.add(
              ChangeFactory.unitPropertyChange(
                  o.unit(), sender, Unit.PropertyName.LEND_LEASE_REPAIR));
          declared.add(
              "the repair of "
                  + o.unit().getType().getName()
                  + " in "
                  + territoryOf(data, o.unit()).map(Territory::getName).orElse("?")
                  + " to "
                  + r.getName());
        }
        case ADVANCE -> {
          change.add(
              ChangeFactory.unitPropertyChange(
                  o.unit(), sender, Unit.PropertyName.LEND_LEASE_REPAIR));
          declared.add("IPP to advance " + r.getName() + "'s " + o.unit().getType().getName());
        }
      }
      record.add(round + ":" + r.getName());
    }
    change.add(ChangeFactory.attachmentPropertyChange(pa, record, "lendLeaseDeclared"));
    if (enemies.size() > pa.getLendLeaseToEnemiesOf().size()) {
      // recorded for conditions on declaring war (rule 5.1)
      change.add(
          ChangeFactory.attachmentPropertyChange(
              pa, new ArrayList<>(enemies), "lendLeaseToEnemiesOf"));
    }
    bridge
        .getHistoryWriter()
        .startEvent(
            sender.getName()
                + " declares Lend-lease: "
                + String.join("; ", declared)
                + (total > 0 ? " (" + total + " IPP)" : ""),
            shown);
    bridge.addChange(change);
    return Optional.empty();
  }

  /** The Lend-lease {@code sender} has declared and not yet delivered. */
  public static List<Order> pending(final GameData data, final GamePlayer sender) {
    final List<Order> out = new ArrayList<>();
    for (final Unit u : sender.getUnitCollection()) {
      if (u.getLendLeaseTo() != null && !CivilWar.isWaitingCondorLegion(sender, u)) {
        out.add(Order.held(u.getLendLeaseTo(), u));
      }
    }
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (sender.equals(u.getLendLeaseRepair()) && !u.isLendLeaseRepairDelivered()) {
          out.add(Order.repair(u.getOwner(), u));
        }
      }
    }
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      for (final Unit u : p.getUnitCollection()) {
        if (sender.equals(u.getLendLeaseRepair()) && !u.isLendLeaseRepairDelivered()) {
          out.add(Order.advance(p, u));
        }
      }
    }
    return out;
  }

  /**
   * Delivers {@code sender}'s declared Lend-lease (end of its place step): each along its cheapest
   * Supply Path, interdicted on the way; one with no path, or barred now, waits.
   */
  public static void deliver(final IDelegateBridge bridge, final GamePlayer sender) {
    final GameData data = bridge.getData();
    for (final Order o : pending(data, sender)) {
      deliver(bridge, sender, o);
    }
  }

  private static void deliver(
      final IDelegateBridge bridge, final GamePlayer sender, final Order o) {
    final GameData data = bridge.getData();
    final GamePlayer r = o.recipient();
    final Unit u = o.unit();
    final String what =
        o.kind() == Kind.REPAIR
            ? "Lend-lease repair of " + u.getType().getName() + " for " + r.getName()
            : o.kind() == Kind.ADVANCE
                ? "Lend-lease of IPP for " + r.getName() + "'s " + u.getType().getName()
                : "Lend-lease " + u.getType().getName() + " for " + r.getName();
    if (o.kind() == Kind.REPAIR
        && (!u.isOwnedBy(r) || u.getUnitDamage() == 0 || territoryOf(data, u).isEmpty())) {
      bridge.getHistoryWriter().startEvent(sender.getName() + "'s " + what + " is not needed");
      bridge.addChange(
          ChangeFactory.unitPropertyChange(u, null, Unit.PropertyName.LEND_LEASE_REPAIR));
      return;
    }
    final Optional<String> barred = barred(data, sender, r);
    if (barred.isPresent()) {
      bridge
          .getHistoryWriter()
          .startEvent(sender.getName() + "'s " + what + " waits: " + barred.get());
      return;
    }
    // rule 15.6 International Red Aid: by air transport, whenever one may fly it
    if (!o.isPayment()) {
      final Optional<AirDelivery> air = airDelivery(data, sender, r, u.getType());
      if (air.isPresent()) {
        deliverByAir(bridge, sender, o, what, air.get());
        return;
      }
    }
    final boolean naval = !o.isPayment() && Matches.unitIsSea().test(u);
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    final Optional<SupplyPaths.Delivery> route =
        SupplyPaths.lendLeaseRoute(
            data,
            sender,
            r,
            naval,
            pa == null ? 0 : pa.getLendLeaseRangeBonus(r),
            Interdiction.seaCost(data, sender, r),
            Interdiction.stepCost(data, sender));
    if (route.isEmpty()) {
      bridge
          .getHistoryWriter()
          .startEvent(
              sender.getName() + "'s " + what + " waits: no Supply Path to its Home Country");
      return;
    }
    final SupplyPaths.Delivery delivery = route.get();
    // a ship goes straight in port where it can
    final Optional<Unit> port =
        naval
            ? InPort.delivery(
                data,
                r,
                arrivingAs(data, u.getType(), r),
                delivery.lastSea().orElseThrow(),
                delivery.destination())
            : Optional.empty();
    final Territory place =
        naval && port.isEmpty() ? delivery.lastSea().orElseThrow() : delivery.destination();
    final String where = place.getName() + (port.isPresent() ? " (in port)" : "");
    bridge
        .getHistoryWriter()
        .startEvent(
            sender.getName()
                + " delivers "
                + what
                + " to "
                + where
                + (delivery.seas().isEmpty()
                    ? " by land"
                    : " by "
                        + String.join(
                            ", ", delivery.seas().stream().map(Territory::getName).toList())),
            o.isPayment() ? null : Set.of(u));
    final Interdiction.Rolls rolls =
        Interdiction.inUse(data)
            ? Interdiction.roll(
                bridge,
                sender,
                r,
                Interdiction.along(data, sender, r, delivery.seas()),
                sender.getName() + "'s " + what,
                () -> {})
            : new Interdiction.Rolls(0, Set.of(), Set.of());
    record(bridge, sender, rolls);
    final CompositeChange change = new CompositeChange();
    if (rolls.hits() > 0) {
      bridge.getHistoryWriter().addChildToEvent(what + " eliminated by interdiction");
      if (o.isPayment()) {
        change.add(ChangeFactory.unitPropertyChange(u, null, Unit.PropertyName.LEND_LEASE_REPAIR));
      } else {
        change.add(ChangeFactory.removeUnits(sender, List.of(u)));
      }
      bridge.addChange(change);
      return;
    }
    if (o.isPayment()) {
      change.add(
          ChangeFactory.unitPropertyChange(u, true, Unit.PropertyName.LEND_LEASE_REPAIR_DELIVERED));
      bridge.addChange(change);
      return;
    }
    final UnitType type = arrivingAs(data, u.getType(), r);
    final Unit arrived = type.create(1, r).get(0);
    change.add(ChangeFactory.removeUnits(sender, List.of(u)));
    if (placedOnArrival(u.getType())) {
      change.add(ChangeFactory.addUnits(place, List.of(arrived)));
      port.ifPresent(f -> change.add(InPort.inPort(arrived, f)));
    } else {
      change.add(ChangeFactory.addUnits(r, List.of(arrived)));
      change.add(ChangeFactory.unitPropertyChange(arrived, true, Unit.PropertyName.LEND_LEASED));
    }
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            r.getName()
                + " receives a "
                + type.getName()
                + (placedOnArrival(u.getType()) ? " in " + where : " to place in its Home Country"),
            Set.of(arrived));
    bridge.addChange(change);
  }

  /**
   * Rule 15.6 International Red Aid: an air delivery, by {@code transport} from its land zone over
   * {@code to} (a land zone of the recipient) to {@code landing} (one of the sender's).
   */
  public record AirDelivery(Unit transport, Territory from, Territory to, Territory landing) {}

  /**
   * Rule 15.6: how {@code sender} may fly a {@code cargo} to {@code recipient} now: one of its
   * airDeliveryUnits that did not move this turn (airDeliveryReady), in a land zone its Supply
   * Paths reach, flies within its movement to a land zone the recipient possesses and on to land in
   * one of the sender's. It flies over sea zones, land zones of its own, its allies', the nations
   * it Controls, enemies' and those of airDeliveryOver and the recipient; not over other neutrals
   * or impassable zones. The shortest flight is chosen.
   */
  public static Optional<AirDelivery> airDelivery(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final UnitType cargo) {
    return airDelivery(data, sender, recipient, cargo, false);
  }

  /**
   * Whether {@code sender} could fly a {@code cargo} to {@code recipient} if its air transports did
   * not move this turn (for the AI, before it moves).
   */
  public static boolean couldDeliverByAir(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final UnitType cargo) {
    return airDelivery(data, sender, recipient, cargo, true).isPresent();
  }

  /**
   * The land zones of {@code sender} in its Supply Paths from which {@code transport} could fly a
   * {@code cargo} to {@code recipient}, the shortest flights first (for the AI).
   */
  public static List<Territory> airDeliveryBases(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final UnitType cargo,
      final Unit transport) {
    final Optional<Flights> flights = flights(data, sender, recipient, cargo);
    if (flights.isEmpty()) {
      return List.of();
    }
    return SupplyPaths.of(data, sender).land().stream()
        .filter(t -> t.isOwnedBy(sender))
        .flatMap(t -> flights.get().shortest(transport, t).stream())
        .sorted(
            Comparator.comparingInt(Flight::distance)
                .thenComparing(f -> f.delivery().from().getName()))
        .map(f -> f.delivery().from())
        .toList();
  }

  private record Flight(AirDelivery delivery, int distance) {}

  /** Where air deliveries may fly, and from each land zone of the recipient the nearest landing. */
  private record Flights(
      GameData data, Predicate<Territory> over, Map<Territory, Territory> landings) {

    private Optional<Flight> shortest(final Unit transport, final Territory from) {
      final int movement = transport.getMaxMovementAllowed();
      Flight best = null;
      for (final Map.Entry<Territory, Territory> e : landings.entrySet()) {
        final int out = data.getMap().getDistance(from, e.getKey(), over);
        if (out < 0 || out >= movement) {
          continue;
        }
        final int all = out + data.getMap().getDistance(e.getKey(), e.getValue(), over);
        if (all <= movement && (best == null || all < best.distance())) {
          best = new Flight(new AirDelivery(transport, from, e.getKey(), e.getValue()), all);
        }
      }
      return Optional.ofNullable(best);
    }
  }

  private static Optional<Flights> flights(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final UnitType cargo) {
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    if (pa == null
        || !pa.getAirDeliveryTo().contains(recipient.getName())
        || !pa.getAirDeliveryCargo().contains(cargo.getName())
        || !SupplyPaths.inUse(data)) {
      return Optional.empty();
    }
    final Set<String> over = new HashSet<>(pa.getAirDeliveryOver());
    over.add(recipient.getName());
    final Predicate<Territory> flies =
        t -> {
          if (TerritoryAttachment.get(t).map(TerritoryAttachment::getIsImpassable).orElse(false)) {
            return false;
          }
          if (t.isWater()) {
            return true;
          }
          final GamePlayer owner = t.getOwner();
          return owner != null
              && !owner.isNull()
              && (owner.equals(sender)
                  || sender.isAllied(owner)
                  || sender.isAtWar(owner)
                  || Control.controls(data, sender, owner)
                  || over.contains(owner.getName()));
        };
    final List<Territory> own =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(sender) && flies.test(t))
            .toList();
    final Map<Territory, Territory> landings = new LinkedHashMap<>();
    for (final Territory to : data.getMap().getTerritories()) {
      if (to.isWater() || !to.isOwnedBy(recipient) || !flies.test(to)) {
        continue;
      }
      int nearest = Integer.MAX_VALUE;
      for (final Territory landing : own) {
        final int back = data.getMap().getDistance(to, landing, flies);
        if (back >= 0 && back < nearest) {
          nearest = back;
          landings.put(to, landing);
        }
      }
    }
    return Optional.of(new Flights(data, flies, landings));
  }

  private static Optional<AirDelivery> airDelivery(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final UnitType cargo,
      final boolean anyTransport) {
    final Optional<Flights> flights = flights(data, sender, recipient, cargo);
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    if (flights.isEmpty()
        || (!anyTransport && pa.getAirDeliveryRound() != data.getSequence().getRound())) {
      return Optional.empty();
    }
    Flight best = null;
    for (final Territory from : SupplyPaths.of(data, sender).land()) {
      for (final Unit transport :
          from.getMatches(
              u ->
                  u.isOwnedBy(sender)
                      && pa.getAirDeliveryUnits().contains(u.getType().getName())
                      && (anyTransport
                          || pa.getAirDeliveryReady().contains(u.getId().toString())))) {
        final Optional<Flight> flight = flights.get().shortest(transport, from);
        if (flight.isPresent() && (best == null || flight.get().distance() < best.distance())) {
          best = flight.get();
        }
      }
    }
    return Optional.ofNullable(best).map(Flight::delivery);
  }

  private static void deliverByAir(
      final IDelegateBridge bridge,
      final GamePlayer sender,
      final Order o,
      final String what,
      final AirDelivery air) {
    final GameData data = bridge.getData();
    final GamePlayer r = o.recipient();
    final Unit u = o.unit();
    bridge
        .getHistoryWriter()
        .startEvent(
            String.format(
                "%s delivers %s by air (International Red Aid): %s flies from %s to %s and lands"
                    + " in %s",
                sender.getName(),
                what,
                air.transport().getType().getName(),
                air.from().getName(),
                air.to().getName(),
                air.landing().getName()),
            Set.of(u));
    final CompositeChange change = new CompositeChange();
    if (!air.landing().equals(air.from())) {
      change.add(ChangeFactory.moveUnits(air.from(), air.landing(), List.of(air.transport())));
    }
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    final List<String> ready = new ArrayList<>(pa.getAirDeliveryReady());
    ready.remove(air.transport().getId().toString());
    change.add(ChangeFactory.attachmentPropertyChange(pa, ready, "airDeliveryReady"));
    final UnitType type = arrivingAs(data, u.getType(), r);
    final Unit arrived = type.create(1, r).get(0);
    change.add(ChangeFactory.removeUnits(sender, List.of(u)));
    if (placedOnArrival(u.getType())) {
      change.add(ChangeFactory.addUnits(air.to(), List.of(arrived)));
    } else {
      change.add(ChangeFactory.addUnits(r, List.of(arrived)));
      change.add(ChangeFactory.unitPropertyChange(arrived, true, Unit.PropertyName.LEND_LEASED));
    }
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            r.getName()
                + " receives a "
                + type.getName()
                + (placedOnArrival(u.getType())
                    ? " in " + air.to().getName()
                    : " to place in its Home Country"),
            Set.of(arrived));
    bridge.addChange(change);
  }

  /**
   * Rule 15.6, at the end of {@code player}'s non-combat movement: records its airDeliveryUnits on
   * the board that did not move this turn.
   */
  public static void recordAirDelivery(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final PlayerAttachment pa = player == null ? null : PlayerAttachment.get(player);
    if (pa == null || pa.getAirDeliveryUnits().isEmpty()) {
      return;
    }
    final List<String> ready = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (u.isOwnedBy(player)
            && pa.getAirDeliveryUnits().contains(u.getType().getName())
            && u.getAlreadyMoved().signum() == 0
            && !u.isMovedEarlier()) {
          ready.add(u.getId().toString());
        }
      }
    }
    bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, ready, "airDeliveryReady"));
    bridge.addChange(
        ChangeFactory.attachmentPropertyChange(
            pa, data.getSequence().getRound(), "airDeliveryRound"));
  }

  /** Records who attempted, and who succeeded, to interdict {@code sender}'s Lend-lease. */
  private static void record(
      final IDelegateBridge bridge, final GamePlayer sender, final Interdiction.Rolls rolls) {
    final CompositeChange change = new CompositeChange();
    for (final GamePlayer p : rolls.rolled()) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa == null) {
        continue;
      }
      if (!pa.getLendLeaseInterdictionAttempts().contains(sender)) {
        final List<GamePlayer> attempts = new ArrayList<>(pa.getLendLeaseInterdictionAttempts());
        attempts.add(sender);
        change.add(
            ChangeFactory.attachmentPropertyChange(pa, attempts, "lendLeaseInterdictionAttempts"));
      }
      if (rolls.hit().contains(p) && !pa.getLendLeaseInterdictions().contains(sender)) {
        final List<GamePlayer> done = new ArrayList<>(pa.getLendLeaseInterdictions());
        done.add(sender);
        change.add(ChangeFactory.attachmentPropertyChange(pa, done, "lendLeaseInterdictions"));
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  /**
   * Start of {@code player}'s purchase step: repairs its facilities whose Lend-lease repair was
   * delivered. Returns the repaired facilities.
   */
  public static Collection<Unit> delivered(final GameData data, final GamePlayer player) {
    final List<Unit> out = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (u.isOwnedBy(player) && u.isLendLeaseRepairDelivered()) {
          out.add(u);
        }
      }
    }
    return out;
  }

  /** The type a Lend-leased unit of {@code type} arrives as, for {@code recipient}. */
  public static UnitType arrivingAs(
      final GameData data, final UnitType type, final GamePlayer recipient) {
    final UnitType as =
        Optional.ofNullable(type.getUnitAttachment().getLendLeasedAs()).orElse(type);
    if (recipient.getTechAttachment() == null) {
      return as;
    }
    for (final TechAdvance a :
        TechTracker.getCurrentTechAdvances(recipient, data.getTechnologyFrontier())) {
      final TechAbilityAttachment taa = TechAbilityAttachment.get(a);
      if (taa != null && taa.getUnitsBecome().containsKey(as)) {
        return taa.getUnitsBecome().get(as);
      }
    }
    return as;
  }

  /** Whether a Lend-leased unit of {@code type} is placed when it arrives (not a base, upgrade). */
  public static boolean placedOnArrival(final UnitType type) {
    final UnitAttachment ua = type.getUnitAttachment();
    return !ua.isInfrastructure() && ua.getUpgradesTo() == null;
  }

  private static boolean lendable(final UnitType type) {
    return type.getUnitAttachment().isCanBeLendLeased();
  }

  private static boolean matches(final Order a, final Order b) {
    return a.kind() == b.kind()
        && a.recipient().equals(b.recipient())
        && (a.kind() == Kind.BUY
            ? a.type().equals(b.type())
            : a.isPayment()
                ? a.unit().equals(b.unit())
                : b.unit() != null
                    && b.unit().getType().equals(a.unit().getType())
                    && b.unit().getLendLeaseTo() == null
                    && b.unit().getOwner().equals(a.unit().getOwner())
                    && a.unit().getOwner().getUnitCollection().contains(b.unit()));
  }

  private static Optional<UnitType> singleUnit(final ProductionRule rule) {
    if (rule.getResults().size() != 1) {
      return Optional.empty();
    }
    final var entry = rule.getResults().entrySet().iterator().next();
    return entry.getKey() instanceof UnitType type && entry.getValue() == 1
        ? Optional.of(type)
        : Optional.empty();
  }

  /** The ships of {@code player} whose advance on its build queue was paid by Lend-lease. */
  public static Collection<Unit> advancesDelivered(final GamePlayer player) {
    return player.getUnitCollection().getMatches(Unit::isLendLeaseRepairDelivered);
  }

  /** What the next stage of {@code stage}, a ship on the build queue, costs; 0 if it has none. */
  public static int stageCost(final GameState data, final UnitType stage) {
    if (stage.getUnitAttachment().isInfrastructure()) {
      return 0;
    }
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    return data.getProductionRuleList().getProductionRules().stream()
        .filter(
            r ->
                singleUnit(r)
                    .filter(t -> stage.equals(t.getUnitAttachment().getBuildStageAdvance()))
                    .isPresent())
        .mapToInt(r -> r.getCosts().getInt(pus))
        .max()
        .orElse(0);
  }

  /**
   * The IPP cost of a full repair of {@code facility}: its repair rule's, else 1 a damage point.
   */
  public static int repairCost(final GameState data, final Unit facility) {
    for (final RepairRule rule : data.getRepairRules().getRepairRules()) {
      final int per = rule.getResults().getInt(facility.getType());
      if (per > 0) {
        final int cost = rule.getCosts().totalValues();
        return (facility.getUnitDamage() * cost + per - 1) / per;
      }
    }
    return facility.getUnitDamage();
  }

  private static String condition(final GamePlayer sender, final GamePlayer recipient) {
    final PlayerAttachment pa = PlayerAttachment.get(sender);
    if (pa == null) {
      return "no";
    }
    String any = "no";
    for (final String entry : pa.getLendLease()) {
      final String[] parts = entry.split(":", 2);
      if (parts[0].equals(recipient.getName())) {
        return parts[1];
      }
      if (parts[0].equals("*")) {
        any = parts[1];
      }
    }
    return any;
  }

  private static boolean atWarWithMajorPower(final GameState data, final GamePlayer p) {
    return data.getPlayerList().getPlayers().stream()
        .anyMatch(q -> isMajorPower(q) && data.getRelationshipTracker().isAtWar(p, q));
  }

  private static boolean isMajorPower(final GamePlayer p) {
    final PlayerAttachment pa = PlayerAttachment.get(p);
    return pa != null && pa.isMajorPower();
  }

  /** The player and the members of its alliances. */
  private static Set<GamePlayer> alliance(final GameState data, final GamePlayer p) {
    final Set<GamePlayer> out = new LinkedHashSet<>();
    out.add(p);
    for (final String a : data.getAllianceTracker().getAlliancesPlayerIsIn(p)) {
      out.addAll(data.getAllianceTracker().getPlayersInAlliance(a));
    }
    return out;
  }

  /** Whether {@code p} has steps of its own (a turn to place and repair in). */
  private static boolean hasTurn(final GameState data, final GamePlayer p) {
    for (final GameStep step : data.getSequence()) {
      if (p.equals(step.getPlayerId())) {
        return true;
      }
    }
    return false;
  }

  private static Optional<Territory> territoryOf(final GameState data, final Unit u) {
    return data.getMap().getTerritories().stream()
        .filter(t -> t.getUnitCollection().contains(u))
        .findFirst();
  }
}
