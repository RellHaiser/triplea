package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Civil wars (e.g. Global War 1936 rules 14.1, 4.10, 15.1), on with the property "Civil Wars". The
 * two sides are players with PlayerAttachment civilWarZones and civilWarOpponent.
 *
 * <ul>
 *   <li>During the war the sides move only where their RulesAttachment
 *       movementRestrictionTerritories allow (property "Movement By Territory Restricted"), and
 *       nobody else may declare war on them (data/rules/war.toml).
 *   <li>The end ({@link #afterCombat}): at the end of any Combat Phase, when one side possesses all
 *       its civilWarZones. The other side "ceases to exist": its units are removed, its land zones
 *       and facilities pass to the winner (the user's reading), and every damaged facility of the
 *       winner is repaired. The winner records civilWarWon, its Home Country becomes its
 *       civilWarZones, it counts only land zones joined to them for recruitment rolls, and its
 *       movement is no longer restricted. Lend-lease waiting for either side is cancelled; it gets
 *       no more (the user's reading).
 *   <li>After the war: its civilWarController uses the winner's naval facilities as a neutral's
 *       ({@link #opensFacilities}), and gets the civilWarVolunteers free at the end of each of its
 *       Place Units Phases ({@link #volunteers}), in a civilWarVolunteersIn land zone or its own
 *       capital, until a civilWarVolunteersIn land zone has been captured by an Enemy.
 *   <li>The Condor Legion (rule 15.1, PlayerAttachment condorLegion): once a game, while the war
 *       goes on, at the start of its purchase step a player may pay condorLegionCost and take one
 *       of its condorLegionUnits from a land zone in its Supply Paths to its units to place ({@link
 *       #offerCondorLegion}); condorLegionExtraRollFor gets an extra recruitment roll. At the end
 *       of its place step it goes, by Supply Path with the Lend-lease range bonus and subject to
 *       interdiction, to a land zone the side possesses, and becomes the side's unit ({@link
 *       #transferCondorLegion}). If that side wins, it may be recalled to the player's Home Country
 *       at the end of its non-combat movement, the same way ({@link #recallCondorLegion}).
 * </ul>
 */
@UtilityClass
public final class CivilWar {

  public static boolean inUse(final GameState data) {
    return Properties.getCivilWars(data.getProperties());
  }

  private static @Nullable PlayerAttachment attachment(final @Nullable GamePlayer player) {
    return player == null || player.isNull() ? null : PlayerAttachment.get(player);
  }

  /** Whether {@code player} is a side of a civil war. */
  public static boolean isSide(final @Nullable GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    return pa != null && !pa.getCivilWarZones().isEmpty();
  }

  /** The other side of {@code player}'s civil war. */
  public static Optional<GamePlayer> opponent(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    return pa == null || pa.getCivilWarOpponent() == null
        ? Optional.empty()
        : Optional.ofNullable(data.getPlayerList().getPlayerId(pa.getCivilWarOpponent()));
  }

  /** Whether {@code player} has won its civil war. */
  public static boolean won(final @Nullable GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    return pa != null && pa.isCivilWarWon();
  }

  /** Whether {@code player}'s civil war goes on. */
  public static boolean ongoing(final GameState data, final @Nullable GamePlayer player) {
    return player != null
        && inUse(data)
        && isSide(player)
        && !won(player)
        && opponent(data, player).map(o -> !won(o)).orElse(true);
  }

  /** Whether {@code player}'s civil war is over, whoever won it. */
  public static boolean over(final GameState data, final @Nullable GamePlayer player) {
    return inUse(data) && isSide(player) && !ongoing(data, player);
  }

  /**
   * Whether {@code player} uses {@code owner}'s naval facilities as a neutral's (rule 4.10: "for
   * repairs, tracing supply, in port and movement bonus"): {@code owner} has won its civil war and
   * {@code player} is its civilWarController.
   */
  public static boolean opensFacilities(
      final GameState data, final @Nullable GamePlayer owner, final @Nullable GamePlayer player) {
    if (player == null || !inUse(data) || !won(owner) || owner.equals(player)) {
      return false;
    }
    return player.getName().equals(attachment(owner).getCivilWarController());
  }

  /** {@code player}'s civilWarZones. */
  public static List<Territory> zones(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    if (pa == null) {
      return List.of();
    }
    return pa.getCivilWarZones().stream()
        .map(n -> data.getMap().getTerritoryOrNull(n))
        .filter(Objects::nonNull)
        .toList();
  }

  private static String name(final GamePlayer player) {
    return player.getName().replace('_', ' ');
  }

  // --- the end of the war ---------------------------------------------------------------------

  /**
   * At the end of a Combat Phase: a side that possesses all its civilWarZones wins; a land zone of
   * civilWarVolunteersIn captured by an Enemy ends the volunteers.
   */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    if (!inUse(data)) {
      return;
    }
    for (final GamePlayer side : data.getPlayerList().getPlayers()) {
      if (!ongoing(data, side)) {
        continue;
      }
      final List<Territory> zones = zones(data, side);
      if (!zones.isEmpty() && zones.stream().allMatch(t -> t.isOwnedBy(side))) {
        opponent(data, side).ifPresent(loser -> resolve(bridge, side, loser));
      }
    }
    endVolunteers(bridge);
  }

  /** {@code winner} has won its civil war against {@code loser}. */
  public static void resolve(
      final IDelegateBridge bridge, final GamePlayer winner, final GamePlayer loser) {
    final GameData data = bridge.getData();
    final PlayerAttachment wpa = attachment(winner);
    final PlayerAttachment lpa = attachment(loser);
    final String controller = wpa.getCivilWarController();
    bridge
        .getHistoryWriter()
        .startEvent(
            String.format(
                "%s possess %s: they win the civil war. %s cease to exist; %s becomes a neutral"
                    + " Minor Power%s",
                name(winner),
                String.join(", ", wpa.getCivilWarZones()),
                name(loser),
                name(winner),
                controller == null ? "" : " controlled by " + controller.replace('_', ' ')));
    final CompositeChange change = new CompositeChange();
    final Set<Territory> winners = new LinkedHashSet<>();
    final List<Unit> removed = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isOwnedBy(loser)) {
        change.add(ChangeFactory.changeOwner(t, winner));
        winners.add(t);
      } else if (t.isOwnedBy(winner)) {
        winners.add(t);
      }
      final List<Unit> facilities = new ArrayList<>();
      final List<Unit> others = new ArrayList<>();
      for (final Unit u : t.getUnits()) {
        if (!u.isOwnedBy(loser)) {
          continue;
        }
        if (u.getUnitAttachment().isInfrastructure() && u.getInPort() == null) {
          facilities.add(u);
        } else {
          others.add(u);
        }
      }
      if (!others.isEmpty()) {
        change.add(ChangeFactory.removeUnits(t, others));
        removed.addAll(others);
      }
      if (!facilities.isEmpty()) {
        change.add(ChangeFactory.changeOwner(facilities, winner, t));
      }
    }
    if (!loser.getUnitCollection().isEmpty()) {
      change.add(ChangeFactory.removeUnits(loser, loser.getUnitCollection().getUnits()));
    }
    // the winner's facilities are repaired
    final IntegerMap<Unit> repaired = new IntegerMap<>();
    for (final Territory t : winners) {
      for (final Unit u : t.getUnits()) {
        if ((u.isOwnedBy(winner) || u.isOwnedBy(loser))
            && u.getUnitAttachment().isInfrastructure()
            && !CityBombing.isCity(u)
            && Matches.unitHasTakenSomeBombingUnitDamage().test(u)) {
          repaired.put(u, 0);
        }
      }
    }
    if (!repaired.isEmpty()) {
      change.add(ChangeFactory.bombingUnitDamage(repaired, winners));
    }
    change.add(ChangeFactory.attachmentPropertyChange(wpa, true, "civilWarWon"));
    change.add(ChangeFactory.attachmentPropertyChange(wpa, false, "recruitmentCountsAllZones"));
    change.add(
        ChangeFactory.attachmentPropertyChange(
            wpa, new LinkedHashSet<>(zones(data, winner)), "homeCountry"));
    change.add(ChangeFactory.attachmentPropertyChange(lpa, true, "eliminated"));
    for (final GamePlayer p : List.of(winner, loser)) {
      final RulesAttachment ra = p.getRulesAttachment();
      if (ra != null && ra.getMovementRestrictionTerritories() != null) {
        change.add(ChangeFactory.attachmentPropertyReset(ra, "movementRestrictionTerritories"));
      }
    }
    change.add(cancelLendLease(bridge, Set.of(winner, loser)));
    bridge.addChange(change);
    if (!removed.isEmpty()) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              "Removed: " + MyFormatter.unitsToTextNoOwner(removed), new ArrayList<>(removed));
    }
    if (!repaired.isEmpty()) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              "Repaired: "
                  + repaired.keySet().stream()
                      .map(u -> u.getType().getName())
                      .sorted()
                      .collect(Collectors.joining(", ")));
    }
  }

  /**
   * Lend-lease waiting for {@code sides} is cancelled (the units sent are removed, the repairs
   * forgotten); a Condor Legion waiting to go to them stays with its player as an ordinary unit.
   */
  static CompositeChange cancelLendLease(
      final IDelegateBridge bridge, final Set<GamePlayer> sides) {
    final GameData data = bridge.getData();
    final CompositeChange change = new CompositeChange();
    for (final GamePlayer sender : data.getPlayerList().getPlayers()) {
      final PlayerAttachment spa = attachment(sender);
      final String legion = spa == null ? null : spa.getCondorLegionUnit();
      final List<Unit> cancelled = new ArrayList<>();
      for (final Unit u : sender.getUnitCollection()) {
        if (u.getLendLeaseTo() == null || !sides.contains(u.getLendLeaseTo())) {
          continue;
        }
        if (u.getId().toString().equals(legion)) {
          change.add(ChangeFactory.unitPropertyChange(u, null, Unit.PropertyName.LEND_LEASE_TO));
          change.add(ChangeFactory.attachmentPropertyReset(spa, "condorLegionUnit"));
          bridge
              .getHistoryWriter()
              .addChildToEvent(
                  "The Condor Legion stays with " + name(sender) + " as a unit to place");
        } else {
          cancelled.add(u);
        }
      }
      if (!cancelled.isEmpty()) {
        change.add(ChangeFactory.removeUnits(sender, cancelled));
        bridge
            .getHistoryWriter()
            .addChildToEvent(
                name(sender)
                    + "'s Lend-lease is cancelled: "
                    + MyFormatter.unitsToTextNoOwner(cancelled));
      }
    }
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (u.getLendLeaseRepair() != null && sides.contains(u.getOwner())) {
          change.add(
              ChangeFactory.unitPropertyChange(u, null, Unit.PropertyName.LEND_LEASE_REPAIR));
          change.add(
              ChangeFactory.unitPropertyChange(
                  u, false, Unit.PropertyName.LEND_LEASE_REPAIR_DELIVERED));
        }
      }
    }
    return change;
  }

  // --- volunteers (rule 4.10) -----------------------------------------------------------------

  private static boolean getsVolunteers(final GamePlayer winner) {
    final PlayerAttachment pa = attachment(winner);
    return pa != null
        && pa.isCivilWarWon()
        && !pa.isCivilWarVolunteersEnded()
        && !pa.getCivilWarVolunteers().isEmpty();
  }

  private static Optional<GamePlayer> controller(final GameState data, final GamePlayer winner) {
    final PlayerAttachment pa = attachment(winner);
    return pa == null || pa.getCivilWarController() == null
        ? Optional.empty()
        : Optional.ofNullable(data.getPlayerList().getPlayerId(pa.getCivilWarController()));
  }

  /**
   * "Until Madrid is captured by an Enemy Alliance": an owner at war with the winner or its
   * controller.
   */
  private static void endVolunteers(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    for (final GamePlayer winner : data.getPlayerList().getPlayers()) {
      if (!getsVolunteers(winner)) {
        continue;
      }
      final Optional<GamePlayer> controller = controller(data, winner);
      for (final String n : attachment(winner).getCivilWarVolunteersIn()) {
        final Territory t = data.getMap().getTerritoryOrNull(n);
        if (t == null) {
          continue;
        }
        final GamePlayer owner = t.getOwner();
        if (owner.isAtWar(winner) || controller.map(owner::isAtWar).orElse(false)) {
          bridge
              .getHistoryWriter()
              .startEvent(
                  n
                      + " has been captured by "
                      + name(owner)
                      + ": no more volunteers from "
                      + name(winner));
          bridge.addChange(
              ChangeFactory.attachmentPropertyChange(
                  attachment(winner), true, "civilWarVolunteersEnded"));
          break;
        }
      }
    }
  }

  /** Where {@code player} may place the volunteers of {@code winner}. */
  public static List<Territory> volunteerZones(
      final GameState data, final GamePlayer player, final GamePlayer winner) {
    final List<Territory> out = new ArrayList<>();
    for (final String n : attachment(winner).getCivilWarVolunteersIn()) {
      final Territory t = data.getMap().getTerritoryOrNull(n);
      if (t != null && (t.isOwnedBy(winner) || t.isOwnedBy(player))) {
        out.add(t);
      }
    }
    for (final Territory t :
        TerritoryAttachment.getAllCurrentlyOwnedCapitals(player, data.getMap())) {
      if (!out.contains(t)) {
        out.add(t);
      }
    }
    return out;
  }

  /** End of {@code player}'s place step: the volunteers of the civil wars it has won. */
  public static void volunteers(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    if (!inUse(data) || player == null) {
      return;
    }
    endVolunteers(bridge);
    for (final GamePlayer winner : data.getPlayerList().getPlayers()) {
      if (!getsVolunteers(winner) || !controller(data, winner).filter(player::equals).isPresent()) {
        continue;
      }
      final List<UnitType> types =
          attachment(winner).getCivilWarVolunteers().stream()
              .map(n -> data.getUnitTypeList().getUnitType(n).orElse(null))
              .filter(Objects::nonNull)
              .toList();
      final List<Territory> zones = volunteerZones(data, player, winner);
      if (types.isEmpty() || zones.isEmpty()) {
        continue;
      }
      final Territory where =
          valid(
              zones,
              bridge
                  .getRemotePlayer(player)
                  .chooseCivilWarZone(
                      player,
                      CivilWarChoice.VOLUNTEERS,
                      "Where do the volunteers from " + name(winner) + " go?",
                      List.copyOf(zones)),
              true);
      final List<Unit> units = new ArrayList<>();
      types.forEach(type -> units.addAll(type.create(1, player)));
      bridge
          .getHistoryWriter()
          .startEvent(
              name(player)
                  + " gets volunteers from "
                  + name(winner)
                  + ": "
                  + MyFormatter.unitsToTextNoOwner(units)
                  + " in "
                  + where.getName(),
              units);
      bridge.addChange(ChangeFactory.addUnits(where, units));
    }
  }

  /** {@code answer} if one of {@code options}; otherwise the first, or null if not required. */
  private static @Nullable Territory valid(
      final List<Territory> options, final @Nullable Territory answer, final boolean required) {
    if (answer != null && options.contains(answer)) {
      return answer;
    }
    return required ? options.get(0) : null;
  }

  // --- the Condor Legion (rule 15.1) ----------------------------------------------------------

  private static Optional<GamePlayer> legionSide(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    return pa == null || pa.getCondorLegion() == null
        ? Optional.empty()
        : Optional.ofNullable(data.getPlayerList().getPlayerId(pa.getCondorLegion()));
  }

  private static int pus(final GameState data, final GamePlayer player) {
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    return player.getResources().getQuantity(pus);
  }

  /** The land zones from which {@code player} may create the Condor Legion now. */
  public static List<Territory> condorLegionZones(final GameData data, final GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    final Optional<GamePlayer> side = legionSide(data, player);
    if (!inUse(data)
        || pa == null
        || pa.isCondorLegionCreated()
        || side.isEmpty()
        || !ongoing(data, side.get())
        || pus(data, player) < pa.getCondorLegionCost()) {
      return List.of();
    }
    final Set<Territory> supplied =
        SupplyPaths.inUse(data) ? SupplyPaths.of(data, player).land() : null;
    return data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater())
        .filter(t -> supplied == null || supplied.contains(t))
        .filter(t -> !t.getMatches(legionUnit(player)).isEmpty())
        .sorted(Comparator.comparing(Territory::getName))
        .toList();
  }

  private static java.util.function.Predicate<Unit> legionUnit(final GamePlayer player) {
    final List<String> types = attachment(player).getCondorLegionUnits();
    return u -> u.isOwnedBy(player) && types.contains(u.getType().getName());
  }

  /** Start of {@code player}'s purchase step: it may create the Condor Legion. */
  public static void offerCondorLegion(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final List<Territory> zones = condorLegionZones(data, player);
    if (zones.isEmpty()) {
      return;
    }
    final PlayerAttachment pa = attachment(player);
    final GamePlayer side = legionSide(data, player).orElseThrow();
    final Territory from =
        valid(
            zones,
            bridge
                .getRemotePlayer(player)
                .chooseCivilWarZone(
                    player,
                    CivilWarChoice.CONDOR_LEGION,
                    "Create the Condor Legion for "
                        + name(side)
                        + " ("
                        + pa.getCondorLegionCost()
                        + " PUs)? Choose the land zone of the unit that becomes it.",
                    List.copyOf(zones)),
            false);
    if (from == null) {
      return;
    }
    final Unit unit =
        from.getMatches(legionUnit(player)).stream()
            .sorted(Comparator.comparing(u -> u.getId().toString()))
            .findFirst()
            .orElseThrow();
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.removeUnits(from, List.of(unit)));
    change.add(ChangeFactory.addUnits(player, List.of(unit)));
    change.add(ChangeFactory.unitPropertyChange(unit, side, Unit.PropertyName.LEND_LEASE_TO));
    change.add(
        ChangeFactory.changeResourcesChange(
            player,
            data.getResourceList().getResourceOrThrow(Constants.PUS),
            -pa.getCondorLegionCost()));
    change.add(ChangeFactory.attachmentPropertyChange(pa, true, "condorLegionCreated"));
    change.add(
        ChangeFactory.attachmentPropertyChange(pa, unit.getId().toString(), "condorLegionUnit"));
    bridge
        .getHistoryWriter()
        .startEvent(
            name(player)
                + " creates the Condor Legion: a "
                + unit.getType().getName()
                + " from "
                + from.getName()
                + ", for "
                + pa.getCondorLegionCost()
                + " PUs",
            List.of(unit));
    final GamePlayer extra =
        pa.getCondorLegionExtraRollFor() == null
            ? null
            : data.getPlayerList().getPlayerId(pa.getCondorLegionExtraRollFor());
    final PlayerAttachment epa = attachment(extra);
    if (epa != null) {
      change.add(
          ChangeFactory.attachmentPropertyChange(
              epa, epa.getExtraRecruitmentRolls() + 1, "extraRecruitmentRolls"));
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              name(extra) + " get an extra recruitment roll in their next Player Turn");
    }
    bridge.addChange(change);
  }

  /** {@code player}'s Condor Legion unit, wherever it is. */
  public static Optional<Unit> condorLegion(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = attachment(player);
    final String id = pa == null ? null : pa.getCondorLegionUnit();
    if (id == null) {
      return Optional.empty();
    }
    for (final Unit u : player.getUnitCollection()) {
      if (u.getId().toString().equals(id)) {
        return Optional.of(u);
      }
    }
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (u.getId().toString().equals(id)) {
          return Optional.of(u);
        }
      }
    }
    return Optional.empty();
  }

  /** Whether {@code unit} is {@code sender}'s Condor Legion, waiting to go (not Lend-lease). */
  public static boolean isWaitingCondorLegion(final GamePlayer sender, final Unit unit) {
    final PlayerAttachment pa = attachment(sender);
    return pa != null && unit.getId().toString().equals(pa.getCondorLegionUnit());
  }

  private static Optional<SupplyPaths.Delivery> route(
      final GameData data,
      final GamePlayer player,
      final GamePlayer side,
      final Territory destination) {
    if (!SupplyPaths.inUse(data)) {
      return Optional.of(new SupplyPaths.Delivery(destination, List.of()));
    }
    final PlayerAttachment pa = attachment(player);
    return SupplyPaths.deliveryRoute(
        data,
        player,
        side,
        Set.of(destination),
        false,
        pa == null ? 0 : pa.getLendLeaseRangeBonus(side),
        Interdiction.seaCost(data, player, side),
        Interdiction.stepCost(data, player));
  }

  /** Whether interdiction eliminates the Condor Legion on {@code delivery}. */
  private static boolean interdicted(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final GamePlayer side,
      final SupplyPaths.Delivery delivery) {
    final GameData data = bridge.getData();
    return Interdiction.inUse(data)
        && Interdiction.roll(
                    bridge,
                    player,
                    side,
                    Interdiction.along(data, player, side, delivery.seas()),
                    name(player) + "'s Condor Legion",
                    () -> {})
                .hits()
            > 0;
  }

  private static String by(final SupplyPaths.Delivery delivery) {
    return delivery.seas().isEmpty()
        ? "by land"
        : "by "
            + delivery.seas().stream().map(Territory::getName).collect(Collectors.joining(", "));
  }

  /** The land zones the Condor Legion may go to now, with its route. */
  public static List<Territory> transferZones(
      final GameData data, final GamePlayer player, final GamePlayer side) {
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    return data.getMap().getTerritoriesOwnedBy(side).stream()
        .filter(t -> !t.isWater() && !tracker.wasConquered(t))
        .filter(t -> route(data, player, side, t).isPresent())
        .sorted(Comparator.comparing(Territory::getName))
        .toList();
  }

  /** End of {@code player}'s place step: the Condor Legion goes to Spain. */
  public static void transferCondorLegion(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final Optional<GamePlayer> side = legionSide(data, player);
    final Optional<Unit> legion = condorLegion(data, player);
    if (!inUse(data)
        || side.isEmpty()
        || legion.isEmpty()
        || legion.get().getLendLeaseTo() == null
        || !player.getUnitCollection().contains(legion.get())
        || !ongoing(data, side.get())) {
      return;
    }
    final Unit unit = legion.get();
    final List<Territory> zones = transferZones(data, player, side.get());
    if (zones.isEmpty()) {
      bridge
          .getHistoryWriter()
          .startEvent(
              name(player) + "'s Condor Legion waits: no Supply Path to " + name(side.get()));
      return;
    }
    final Territory where =
        valid(
            zones,
            bridge
                .getRemotePlayer(player)
                .chooseCivilWarZone(
                    player,
                    CivilWarChoice.CONDOR_LEGION_TRANSFER,
                    "Where does the Condor Legion go?",
                    List.copyOf(zones)),
            true);
    final SupplyPaths.Delivery delivery = route(data, player, side.get(), where).orElseThrow();
    bridge
        .getHistoryWriter()
        .startEvent(
            name(player) + "'s Condor Legion goes to " + where.getName() + " " + by(delivery),
            List.of(unit));
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.removeUnits(player, List.of(unit)));
    if (interdicted(bridge, player, side.get(), delivery)) {
      bridge.getHistoryWriter().addChildToEvent("The Condor Legion is eliminated by interdiction");
      change.add(ChangeFactory.attachmentPropertyReset(attachment(player), "condorLegionUnit"));
      bridge.addChange(change);
      return;
    }
    change.add(ChangeFactory.unitPropertyChange(unit, null, Unit.PropertyName.LEND_LEASE_TO));
    change.add(ChangeFactory.addUnits(where, List.of(unit)));
    change.add(ChangeFactory.changeOwner(List.of(unit), side.get(), where));
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            "The Condor Legion is a unit of " + name(side.get()) + " in " + where.getName(),
            List.of(unit));
    bridge.addChange(change);
  }

  /** Where {@code player} may recall its Condor Legion to now; empty if it may not. */
  public static List<Territory> recallZones(final GameData data, final GamePlayer player) {
    final Optional<GamePlayer> side = legionSide(data, player);
    final Optional<Unit> legion = condorLegion(data, player);
    if (!inUse(data) || side.isEmpty() || legion.isEmpty() || !won(side.get())) {
      return List.of();
    }
    final Unit unit = legion.get();
    final Territory at = territoryOf(data, unit).orElse(null);
    if (at == null || at.isWater() || !unit.isOwnedBy(side.get())) {
      return List.of();
    }
    if (route(data, player, side.get(), at).isEmpty()) {
      return List.of();
    }
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    final PlayerAttachment pa = attachment(player);
    return pa.getHomeCountry().stream()
        .filter(t -> t.isOwnedBy(player) && !tracker.wasConquered(t))
        .sorted(Comparator.comparing(Territory::getName))
        .toList();
  }

  private static Optional<Territory> territoryOf(final GameState data, final Unit unit) {
    return data.getMap().getTerritories().stream()
        .filter(t -> t.getUnitCollection().contains(unit))
        .findFirst();
  }

  /** End of {@code player}'s non-combat movement: it may recall the Condor Legion. */
  public static void recallCondorLegion(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final List<Territory> zones = recallZones(data, player);
    if (zones.isEmpty()) {
      return;
    }
    final GamePlayer side = legionSide(data, player).orElseThrow();
    final Unit unit = condorLegion(data, player).orElseThrow();
    final Territory at = territoryOf(data, unit).orElseThrow();
    final Territory where =
        valid(
            zones,
            bridge
                .getRemotePlayer(player)
                .chooseCivilWarZone(
                    player,
                    CivilWarChoice.CONDOR_LEGION_RECALL,
                    "Recall the Condor Legion from "
                        + at.getName()
                        + "? Choose where it goes in "
                        + name(player)
                        + "'s Home Country.",
                    List.copyOf(zones)),
            false);
    if (where == null) {
      return;
    }
    final SupplyPaths.Delivery delivery = route(data, player, side, at).orElseThrow();
    bridge
        .getHistoryWriter()
        .startEvent(
            name(player)
                + " recalls the Condor Legion from "
                + at.getName()
                + " to "
                + where.getName()
                + " "
                + by(delivery),
            List.of(unit));
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.removeUnits(at, List.of(unit)));
    change.add(ChangeFactory.attachmentPropertyReset(attachment(player), "condorLegionUnit"));
    if (interdicted(bridge, player, side, delivery)) {
      bridge.getHistoryWriter().addChildToEvent("The Condor Legion is eliminated by interdiction");
      bridge.addChange(change);
      return;
    }
    change.add(ChangeFactory.addUnits(where, List.of(unit)));
    change.add(ChangeFactory.changeOwner(List.of(unit), player, where));
    bridge.addChange(change);
  }
}
