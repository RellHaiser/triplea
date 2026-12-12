package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.Constants;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.BuildStages;
import games.strategy.triplea.delegate.Interdiction;
import games.strategy.triplea.delegate.LendLease;
import games.strategy.triplea.delegate.SupplyPaths;
import games.strategy.triplea.delegate.data.PlaceableUnits;
import games.strategy.triplea.delegate.remote.IAbstractPlaceDelegate;
import games.strategy.triplea.delegate.remote.IPurchaseDelegate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The AI and Lend-lease (e.g. Global War 1936 rules 8.7, 12.4; {@link LendLease}).
 *
 * <ul>
 *   <li>Declaring, before it purchases: to each nation it may send to that is at war, in its own
 *       alliance or at war with one of its enemies, it sends the cheapest land unit that fights,
 *       while the Lend-lease costs no more than a quarter of its IPP and the delivery's Supply Path
 *       meets less than half an expected interdiction hit. Where an air transport could fly one
 *       (e.g. Global War 1936 rule 15.6, International Red Aid: a Militia upgrade to CCP), it sends
 *       the cheapest such instead, for up to half of its IPP, if the recipient can use it. Where it
 *       may pay for a ship on the recipient's build queue (rule 4.11.2, Vichy's), it does that
 *       first.
 *   <li>Receiving: it places the bases and upgrades it received where the place step allows, in the
 *       zones of its Home Country that produce most first.
 * </ul>
 */
@UtilityClass
public final class ProLendLease {

  /** Declares the AI's Lend-lease; whether it declared any. */
  public static boolean declare(
      final IPurchaseDelegate purchaseDelegate, final GameData data, final GamePlayer player) {
    if (!LendLease.inUse(data)) {
      return false;
    }
    final int ipp =
        player.getResources().getQuantity(data.getResourceList().getResourceOrThrow(Constants.PUS));
    int budget = ipp / 4;
    int spent = 0;
    final List<LendLease.Order> orders = new ArrayList<>();
    for (final GamePlayer recipient : LendLease.recipients(data, player)) {
      if (!wants(data, player, recipient)) {
        continue;
      }
      final Optional<LendLease.Choice> byAir =
          LendLease.choices(data, player, recipient).stream()
              .filter(
                  c ->
                      c.order().kind() == LendLease.Kind.BUY
                          && canUse(data, recipient, c.order().type())
                          && LendLease.couldDeliverByAir(data, player, recipient, c.order().type()))
              .min(Comparator.comparingInt(LendLease.Choice::cost));
      if (byAir.isPresent() && spent + byAir.get().cost() <= ipp / 2) {
        budget -= byAir.get().cost();
        spent += byAir.get().cost();
        orders.add(byAir.get().order());
        continue;
      }
      // the next stage of a ship on its build queue, one nearest completion first
      final Optional<LendLease.Choice> stage =
          LendLease.choices(data, player, recipient).stream()
              .filter(c -> c.order().kind() == LendLease.Kind.ADVANCE)
              .min(
                  Comparator.comparingInt(
                          (LendLease.Choice c) ->
                              BuildStages.paymentsLeft(c.order().unit().getType()))
                      .thenComparingInt(LendLease.Choice::cost));
      if (stage.isPresent() && stage.get().cost() <= budget && !exposed(data, player, recipient)) {
        budget -= stage.get().cost();
        spent += stage.get().cost();
        orders.add(stage.get().order());
        continue;
      }
      final Optional<LendLease.Choice> choice =
          LendLease.choices(data, player, recipient).stream()
              .filter(
                  c -> c.order().kind() == LendLease.Kind.BUY && fights(c.order().type(), player))
              .min(
                  Comparator.comparingInt(LendLease.Choice::cost)
                      .thenComparing(
                          c -> -c.order().type().getUnitAttachment().getDefense(player)));
      if (choice.isEmpty() || choice.get().cost() > budget || exposed(data, player, recipient)) {
        continue;
      }
      budget -= choice.get().cost();
      spent += choice.get().cost();
      orders.add(choice.get().order());
    }
    if (orders.isEmpty()) {
      return false;
    }
    final String error = purchaseDelegate.declareLendLease(orders);
    if (error != null) {
      ProLogger.warn("Lend-lease not declared: " + error);
      return false;
    }
    ProLogger.info(player.getName() + " declares " + orders.size() + " Lend-lease");
    return true;
  }

  /** Whether the AI wants to help {@code recipient}: at war, and a friend or an enemy's enemy. */
  static boolean wants(final GameState data, final GamePlayer player, final GamePlayer recipient) {
    final var relationships = data.getRelationshipTracker();
    final boolean atWar =
        data.getPlayerList().getPlayers().stream()
            .anyMatch(p -> relationships.isAtWar(recipient, p));
    if (!atWar) {
      return false;
    }
    final boolean sameAlliance =
        data.getAllianceTracker().getAlliancesPlayerIsIn(player).stream()
            .anyMatch(a -> data.getAllianceTracker().getPlayersInAlliance(a).contains(recipient));
    return sameAlliance
        || data.getPlayerList().getPlayers().stream()
            .anyMatch(p -> relationships.isAtWar(player, p) && relationships.isAtWar(recipient, p));
  }

  /** Whether {@code recipient} has a unit for {@code type} to upgrade, if it is an upgrade. */
  static boolean canUse(final GameState data, final GamePlayer recipient, final UnitType type) {
    final UnitAttachment ua = type.getUnitAttachment();
    if (ua.getUpgradesTo() == null) {
      return true;
    }
    final long upgradable =
        data.getMap().getTerritories().stream()
            .flatMap(t -> t.getUnits().stream())
            .filter(u -> u.isOwnedBy(recipient) && ua.getUpgradesFrom().contains(u.getType()))
            .count();
    return upgradable > recipient.getUnitCollection().countMatches(u -> u.getType().equals(type));
  }

  private static boolean fights(final UnitType type, final GamePlayer player) {
    final UnitAttachment ua = type.getUnitAttachment();
    return !ua.isSea()
        && !ua.isAir()
        && !ua.isInfrastructure()
        && ua.getUpgradesTo() == null
        && (ua.getAttack(player) > 0 || ua.getDefense(player) > 0);
  }

  /** Whether the delivery to {@code recipient} has no Supply Path or a risky one. */
  private static boolean exposed(
      final GameData data, final GamePlayer player, final GamePlayer recipient) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final Optional<SupplyPaths.Delivery> route =
        SupplyPaths.lendLeaseRoute(
            data,
            player,
            recipient,
            false,
            pa == null ? 0 : pa.getLendLeaseRangeBonus(recipient),
            Interdiction.seaCost(data, player, recipient),
            Interdiction.stepCost(data, player));
    if (route.isEmpty()) {
      return true;
    }
    final double sides = data.getDiceSides();
    final double expected =
        Interdiction.along(data, player, recipient, route.get().seas()).stream()
            .mapToDouble(i -> i.hitOn() / sides)
            .sum();
    return expected >= 0.5;
  }

  /** Places the bases and upgrades {@code player} received by Lend-lease. */
  public static void place(
      final IAbstractPlaceDelegate placeDelegate, final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || !LendLease.inUse(data)) {
      return;
    }
    final List<Territory> home = new ArrayList<>(pa.getHomeCountry());
    home.sort(
        Comparator.comparingInt(
                (Territory t) ->
                    -TerritoryAttachment.get(t).map(TerritoryAttachment::getProduction).orElse(0))
            .thenComparing(Territory::getName));
    final Collection<Unit> received = player.getUnitCollection().getMatches(Unit::isLendLeased);
    for (final Unit u : received) {
      for (final Territory t : home) {
        final PlaceableUnits placeable = placeDelegate.getPlaceableUnits(List.of(u), t);
        if (placeable.isError()
            || placeable.getUnits() == null
            || !placeable.getUnits().contains(u)) {
          continue;
        }
        // (the two-argument placeUnits cannot be called remotely)
        if (placeDelegate
            .placeUnits(List.of(u), t, IAbstractPlaceDelegate.BidMode.NOT_BID)
            .isEmpty()) {
          ProLogger.info(
              player.getName()
                  + " places Lend-lease "
                  + u.getType().getName()
                  + " in "
                  + t.getName());
          break;
        }
      }
    }
  }
}
