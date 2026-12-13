package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.UnitAttachment;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Units built over several turns (e.g. Global War 1936 rule 8.3). Buying one gives a unit of its
 * first stage type (UnitAttachment nextBuildStage); each later payment (a unit type with
 * buildStageAdvance) turns it into the next stage, and the last into the finished unit. Ships under
 * construction wait in the player's hand and cannot be placed; facilities under construction are
 * placed on the map, where bombing pushes them back (damagePerBuildStage, previousBuildStage).
 */
@UtilityClass
public final class BuildStages {

  /** A unit under construction and where it is: {@code where} is null for one in hand. */
  public record Queued(Unit unit, @Nullable Territory where) {}

  /** Units under construction. */
  public static Predicate<Unit> unitIsUnderConstruction() {
    return u -> u.getUnitAttachment().getNextBuildStage() != null;
  }

  /**
   * Units that wait in the player's hand, never placed: units under construction there (ships),
   * Lend-lease waiting to be delivered (Unit lendLeaseTo, see LendLease), and a corps' units
   * waiting to go abroad ({@link Dak}).
   */
  public static Predicate<Unit> unitWaitsInBuildQueue() {
    return u -> {
      final UnitAttachment ua = u.getUnitAttachment();
      return (ua.getNextBuildStage() != null && !ua.isInfrastructure())
          || u.getLendLeaseTo() != null
          || Dak.isDak(u);
    };
  }

  /** How many more payments a unit of {@code type} needs to be finished (0 when finished). */
  public static int paymentsLeft(final UnitType type) {
    int left = 0;
    UnitType current = type;
    while (current.getUnitAttachment().getNextBuildStage() != null && left < 20) {
      current = current.getUnitAttachment().getNextBuildStage();
      left++;
    }
    return left;
  }

  /**
   * The units of type {@code stage} that {@code player} may pay a stage for: its own, in hand
   * (ships) or on the map (facilities), undamaged ("damage must be repaired before construction can
   * resume") and not paid for this turn. In hand first, then by territory name.
   */
  public static List<Queued> payable(
      final GameState data,
      final GamePlayer player,
      final UnitType stage,
      final Collection<Unit> paidThisTurn) {
    final Predicate<Unit> match =
        u -> u.getType().equals(stage) && u.getUnitDamage() == 0 && !paidThisTurn.contains(u);
    final List<Queued> result = new ArrayList<>();
    if (!stage.getUnitAttachment().isInfrastructure()) {
      player.getUnitCollection().getMatches(match).stream()
          .sorted(Comparator.comparing(u -> u.getId().toString()))
          .forEach(u -> result.add(new Queued(u, null)));
      return result;
    }
    data.getMap().getTerritories().stream()
        .sorted(Comparator.comparing(Territory::getName))
        .forEach(
            t ->
                t.getMatches(match.and(Matches.unitIsOwnedBy(player))).stream()
                    .sorted(Comparator.comparing(u -> u.getId().toString()))
                    .forEach(u -> result.add(new Queued(u, t))));
    return result;
  }

  /**
   * Adds to {@code change} what replaces {@code queued} by a new unit of {@code type} with {@code
   * damage}, and returns the new unit. It keeps the old one's owner, original owner and border
   * facing. A factory finished this turn produces nothing this turn (e.g. Global War 1936 rule
   * 13.2.1).
   */
  public static Unit replace(
      final CompositeChange change, final Queued queued, final UnitType type, final int damage) {
    final Unit old = queued.unit();
    final GamePlayer owner = old.getOwner();
    final Unit unit = type.create(owner);
    if (queued.where() == null) {
      change.add(ChangeFactory.removeUnits(owner, List.of(old)));
      change.add(ChangeFactory.addUnits(owner, List.of(unit)));
      // Lend-lease for a stage, not yet delivered, pays for a later one
      if (old.getLendLeaseRepair() != null
          && !old.isLendLeaseRepairDelivered()
          && type.getUnitAttachment().getNextBuildStage() != null) {
        change.add(
            ChangeFactory.unitPropertyChange(
                unit, old.getLendLeaseRepair(), Unit.PropertyName.LEND_LEASE_REPAIR));
      }
      return unit;
    }
    final Territory where = queued.where();
    change.add(ChangeFactory.addUnits(where, List.of(unit)));
    change.add(
        OriginalOwnerTracker.addOriginalOwnerChange(
            List.of(unit), old.getOriginalOwner() == null ? owner : old.getOriginalOwner()));
    if (old.getBorderFacing() != null) {
      change.add(
          ChangeFactory.unitPropertyChange(
              unit, old.getBorderFacing(), Unit.PropertyName.BORDER_FACING));
    }
    if (!old.getSeaFacing().isEmpty()) {
      change.add(
          ChangeFactory.unitPropertyChange(unit, old.getSeaFacing(), Unit.PropertyName.SEA_FACING));
    }
    if (damage > 0) {
      change.add(
          ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(unit, damage)), List.of(where)));
    }
    // a factory or shipyard just built produces nothing this turn (rule 13.2.1)
    if (type.getUnitAttachment().getNextBuildStage() == null
        && (type.getUnitAttachment().canProduceUnits() || type.getUnitAttachment().isShipyard())) {
      change.add(ChangeFactory.unitPropertyChange(unit, 0, Unit.PropertyName.PRODUCTION_LIMIT));
    }
    change.add(ChangeFactory.removeUnits(where, List.of(old)));
    return unit;
  }

  /**
   * Pushes back the facilities under construction among {@code units}, in {@code where}, one stage
   * for each damagePerBuildStage damage they have taken, keeping the rest of the damage; one pushed
   * back past its first stage is removed (e.g. Global War 1936 rule 8.3.2: "A Major Factory under
   * construction at stage 2 suffers 5 damage. Consequently, it is moved back to stage 3, with 2 in
   * damage. Had it suffered 6 in damage, it would have been removed from the build queue").
   */
  public static void pushBack(
      final IDelegateBridge bridge, final Collection<Unit> units, final Territory where) {
    final CompositeChange change = new CompositeChange();
    final List<String> lines = new ArrayList<>();
    for (final Unit unit : units) {
      final UnitAttachment ua = unit.getUnitAttachment();
      final int per = ua.getDamagePerBuildStage();
      if (ua.getNextBuildStage() == null || per <= 0 || unit.getUnitDamage() < per) {
        continue;
      }
      int damage = unit.getUnitDamage();
      UnitType type = unit.getType();
      while (type != null && damage >= per) {
        type = type.getUnitAttachment().getPreviousBuildStage();
        damage -= per;
      }
      if (type == null) {
        change.add(ChangeFactory.removeUnits(where, List.of(unit)));
        lines.add(
            unit.getType().getName()
                + " in "
                + where.getName()
                + " is removed from the build queue");
      } else {
        replace(change, new Queued(unit, where), type, damage);
        lines.add(
            unit.getType().getName()
                + " in "
                + where.getName()
                + " is pushed back to "
                + type.getName());
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
      lines.forEach(line -> bridge.getHistoryWriter().addChildToEvent(line));
    }
  }
}
