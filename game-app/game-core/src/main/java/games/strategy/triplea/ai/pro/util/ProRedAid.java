package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.LendLease;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import lombok.experimental.UtilityClass;

/**
 * The AI's air transport for Lend-lease deliveries by air (Global War 1936 rule 15.6, International
 * Red Aid). While it wants to help the recipient, it keeps one air transport in a land zone from
 * which the delivery can be flown, and lets it stay there: a transport that moved does not deliver.
 */
@UtilityClass
public final class ProRedAid {
  private static final int MAX_TRIES = 5;

  /**
   * At the start of non-combat movement: moves an air transport towards such a land zone unless one
   * is there. Returns the transports that must not move any more this step.
   */
  public static Set<Unit> station(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    final Set<Unit> staying = new HashSet<>();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || pa.getAirDeliveryTo().isEmpty() || !LendLease.inUse(data)) {
      return staying;
    }
    final List<LendLease.Order> pending = LendLease.pending(data, player);
    for (final String to : pa.getAirDeliveryTo()) {
      final GamePlayer recipient = data.getPlayerList().getPlayerId(to);
      for (final String name : pa.getAirDeliveryCargo()) {
        final UnitType cargo = data.getUnitTypeList().getUnitTypeOrThrow(name);
        // one declared this turn is to be delivered; otherwise be ready for the next turn
        final boolean declared =
            pending.stream()
                .anyMatch(
                    o ->
                        o.recipient().equals(recipient)
                            && o.unit() != null
                            && o.unit().getType().equals(cargo));
        if (declared
            || (LendLease.refusal(data, player, recipient).isEmpty()
                && ProLendLease.wants(data, player, recipient)
                && ProLendLease.canUse(data, recipient, cargo))) {
          stationFor(data, player, recipient, cargo, moveDel).ifPresent(staying::add);
        }
      }
    }
    return staying;
  }

  private static Optional<Unit> stationFor(
      final GameData data,
      final GamePlayer player,
      final GamePlayer recipient,
      final UnitType cargo,
      final IMoveDelegate moveDel) {
    final List<Plan> plans = new ArrayList<>();
    for (final Territory from : data.getMap().getTerritories()) {
      for (final Unit u : from.getMatches(Matches.unitIsOwnedBy(player))) {
        if (!PlayerAttachment.get(player).getAirDeliveryUnits().contains(u.getType().getName())
            || !u.hasMovementLeft()) {
          continue;
        }
        final List<Territory> bases =
            LendLease.airDeliveryBases(data, player, recipient, cargo, u).stream()
                .filter(t -> safe(data, player, t))
                .toList();
        if (bases.contains(from)) {
          return Optional.of(u);
        }
        if (!bases.isEmpty()) {
          addPlans(data, player, u, from, bases, plans);
        }
      }
    }
    plans.sort(
        Comparator.comparingInt(Plan::left)
            .thenComparingInt(p -> p.route().numberOfSteps())
            .thenComparing(p -> p.route().getEnd().getName()));
    for (final Plan plan : plans.subList(0, Math.min(MAX_TRIES, plans.size()))) {
      final Optional<String> error =
          moveDel.performMove(new MoveDescription(List.of(plan.transport()), plan.route()));
      if (error.isEmpty()) {
        ProLogger.info(
            player.getName()
                + " stations "
                + plan.transport().getType().getName()
                + " in "
                + plan.route().getEnd().getName()
                + " for deliveries to "
                + recipient.getName());
        return Optional.of(plan.transport());
      }
      ProLogger.warn("Could not station " + plan.transport() + ": " + error.get());
    }
    return Optional.empty();
  }

  /** A move of {@code transport}, after which the nearest base is {@code left} zones away. */
  private record Plan(Unit transport, Route route, int left) {}

  private static void addPlans(
      final GameData data,
      final GamePlayer player,
      final Unit transport,
      final Territory from,
      final List<Territory> bases,
      final List<Plan> plans) {
    final Predicate<Territory> over = ProMatches.territoryCanFlyOver(data, player, false);
    final int now = nearest(data, from, bases, over);
    for (final Territory t :
        data.getMap().getNeighbors(from, transport.getMovementLeft().intValue())) {
      if (t.isWater()
          || !Matches.airCanLandOnThisAlliedNonConqueredLandTerritory(player).test(t)
          || !safe(data, player, t)) {
        continue;
      }
      final int left = nearest(data, t, bases, over);
      if (left >= now) {
        continue;
      }
      data.getMap()
          .getRouteForUnit(from, t, over, transport, player)
          .filter(r -> r.numberOfSteps() <= transport.getMovementLeft().intValue())
          .ifPresent(r -> plans.add(new Plan(transport, r, left)));
    }
  }

  private static int nearest(
      final GameData data,
      final Territory from,
      final List<Territory> bases,
      final Predicate<Territory> over) {
    return bases.stream()
        .mapToInt(b -> data.getMap().getDistance(from, b, over))
        .filter(d -> d >= 0)
        .min()
        .orElse(Integer.MAX_VALUE);
  }

  /** Whether no enemy land units are next to {@code zone}. */
  private static boolean safe(final GameData data, final GamePlayer player, final Territory zone) {
    return data.getMap().getNeighbors(zone).stream()
        .filter(t -> !t.isWater())
        .noneMatch(
            t ->
                t.anyUnitsMatch(
                    Matches.enemyUnit(player)
                        .and(Matches.unitIsLand())
                        .and(Matches.unitIsNotInfrastructure())));
  }
}
