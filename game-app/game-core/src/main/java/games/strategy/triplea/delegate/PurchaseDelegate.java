package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.NamedAttachable;
import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.RepairRule;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.posted.game.pbem.PbemMessagePoster;
import games.strategy.triplea.Properties;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.attachments.AbstractTriggerAttachment;
import games.strategy.triplea.attachments.FireTriggerParams;
import games.strategy.triplea.attachments.ICondition;
import games.strategy.triplea.attachments.TechAbilityAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.TriggerAttachment;
import games.strategy.triplea.attachments.UnitTypeComparator;
import games.strategy.triplea.delegate.remote.IAbstractForumPosterDelegate;
import games.strategy.triplea.delegate.remote.IPurchaseDelegate;
import games.strategy.triplea.formatter.MyFormatter;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.Getter;
import org.triplea.java.collections.CollectionUtils;
import org.triplea.java.collections.IntegerMap;

/**
 * Logic for purchasing units. Subclasses can override canAfford(...) to test if a purchase can be
 * made Subclasses can over ride addToPlayer(...) and removeFromPlayer(...) to change how the adding
 * or removing of resources is done.
 */
public class PurchaseDelegate extends BaseTripleADelegate
    implements IPurchaseDelegate, IAbstractForumPosterDelegate {
  public static final String NOT_ENOUGH_RESOURCES = "Not enough resources";
  private static final Comparator<RepairRule> repairRuleComparator =
      Comparator.comparing(o -> (UnitType) o.getAnyResultKey(), new UnitTypeComparator());

  private boolean needToInitialize = true;
  @Getter private @Nullable IntegerMap<ProductionRule> pendingProductionRules;
  // units bought this turn, by unit type name (UnitAttachment maxBuiltPerTurn)
  private IntegerMap<String> boughtThisTurn = new IntegerMap<>();
  // units under construction paid for or started this turn: one payment a turn each
  private Set<Unit> stagePaidThisTurn = new HashSet<>();

  @Override
  public void start() {
    super.start();
    final GameState data = getData();
    // the units strategic objectives give to place at a factory (e.g. Global War 1936 rule 3.3),
    // in hand before buying
    if (ObjectivePlacements.inUse(data)) {
      ObjectivePlacements.hand(bridge, bridge.getGamePlayer());
    }
    // strategic objectives' cheaper units (e.g. Global War 1936 rule 3.3, Kido Butai)
    if (Objectives.inUse(data)) {
      ObjectiveBonuses.syncCheaperRules(bridge, bridge.getGamePlayer());
    }
    // units cheaper in the first Production Phase at war (e.g. rule 15.3, For the Motherland)
    WarDiscount.purchaseStart(bridge, bridge.getGamePlayer());
    if (needToInitialize) {
      if (Properties.getTriggers(data.getProperties())) {
        // First set up a match for what we want to have fire as a default in this delegate. List
        // out as a composite
        // match OR.
        // use 'null, null' because this is the Default firing location for any trigger that does
        // NOT have 'when' set.
        final Predicate<TriggerAttachment> purchaseDelegateTriggerMatch =
            AbstractTriggerAttachment.availableUses
                .and(AbstractTriggerAttachment.whenOrDefaultMatch(null, null))
                .and(
                    TriggerAttachment.prodMatch()
                        .or(TriggerAttachment.prodFrontierEditMatch())
                        .or(TriggerAttachment.purchaseMatch()));
        // get all possible triggers based on this match.
        final Set<TriggerAttachment> toFirePossible =
            TriggerAttachment.collectForAllTriggersMatching(
                Set.of(player), purchaseDelegateTriggerMatch);
        if (!toFirePossible.isEmpty()) {
          // get all conditions possibly needed by these triggers, and then test them.
          final Map<ICondition, Boolean> testedConditions =
              TriggerAttachment.collectTestsForAllTriggers(toFirePossible, bridge);
          // get all triggers that are satisfied based on the tested conditions.
          final Set<TriggerAttachment> toFireTestedAndSatisfied =
              new HashSet<>(
                  CollectionUtils.getMatches(
                      toFirePossible,
                      AbstractTriggerAttachment.isSatisfiedMatch(testedConditions)));
          // now list out individual types to fire, once for each of the matches above.
          final FireTriggerParams fireTriggerParams =
              new FireTriggerParams(null, null, true, true, true, true);
          TriggerAttachment.triggerProductionChange(
              toFireTestedAndSatisfied, bridge, fireTriggerParams);
          TriggerAttachment.triggerProductionFrontierEditChange(
              toFireTestedAndSatisfied, bridge, fireTriggerParams);
          TriggerAttachment.triggerPurchase(toFireTestedAndSatisfied, bridge, fireTriggerParams);
        }
      }
      clearProductionLimits();
      if (LendLease.inUse(data)) {
        repairLendLeased();
        advanceLendLeased();
      }
      // e.g. Global War 1936 rule 10.10.3: a moved Capital may move back
      Capitals.moveBack(bridge, player);
      // e.g. Global War 1936 rule 15.1: the Condor Legion is created in the Production Phase
      if (CivilWar.inUse(data)) {
        CivilWar.offerCondorLegion(bridge, player);
      }
      // e.g. Global War 1936 rule 15.1: the DAK is created, or replenished, in the Production
      // Phase
      if (Abilities.inUse(data)) {
        Dak.atPurchaseStart(bridge, player);
      }
      needToInitialize = false;
    }
  }

  /** Ships on the player's build queue whose stage for this turn was paid for by Lend-lease. */
  private void advanceLendLeased() {
    for (final Unit ship : LendLease.advancesDelivered(player)) {
      final CompositeChange change = new CompositeChange();
      final UnitType next = ship.getUnitAttachment().getNextBuildStage();
      final Unit advanced =
          BuildStages.replace(change, new BuildStages.Queued(ship, null), next, 0);
      bridge
          .getHistoryWriter()
          .startEvent(
              player.getName()
                  + " advances "
                  + MyFormatter.unitsToTextNoOwner(List.of(ship))
                  + " by Lend-lease to "
                  + MyFormatter.unitsToTextNoOwner(List.of(advanced)),
              advanced);
      bridge.addChange(change);
      stagePaidThisTurn.add(advanced);
    }
  }

  /**
   * Full repairs sent to the player by Lend-lease and delivered (e.g. Global War 1936 rule 8.7:
   * "performed in the receiving nation's Player Turn").
   */
  private void repairLendLeased() {
    final Collection<Unit> repaired = LendLease.delivered(getData(), player);
    if (repaired.isEmpty()) {
      return;
    }
    final CompositeChange change = new CompositeChange();
    final IntegerMap<Unit> damage = new IntegerMap<>();
    repaired.forEach(u -> damage.put(u, 0));
    if (Properties.getProductionFixedAtStartOfTurn(getData().getProperties())) {
      change.add(productionLimitsForRepairs(repaired));
    }
    change.add(
        ChangeFactory.bombingUnitDamage(
            damage,
            getData().getMap().getTerritories().stream()
                .filter(t -> !Collections.disjoint(t.getUnits(), repaired))
                .collect(Collectors.toList())));
    for (final Unit u : repaired) {
      change.add(ChangeFactory.unitPropertyChange(u, null, Unit.PropertyName.LEND_LEASE_REPAIR));
      change.add(
          ChangeFactory.unitPropertyChange(
              u, false, Unit.PropertyName.LEND_LEASE_REPAIR_DELIVERED));
    }
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " repairs "
                + MyFormatter.unitsToTextNoOwner(repaired)
                + " with Lend-lease",
            new HashSet<>(repaired));
    bridge.addChange(change);
  }

  @Override
  public @Nullable String declareLendLease(final List<LendLease.Order> orders) {
    return LendLease.declare(bridge, player, orders).orElse(null);
  }

  @Override
  public @Nullable String rollDiplomacy(final Diplomacy.Orders orders) {
    return Diplomacy.roll(bridge, player, orders).orElse(null);
  }

  /** Production limits set by last turn's repairs end when the player's next turn starts. */
  private void clearProductionLimits() {
    final CompositeChange change = new CompositeChange();
    for (final Territory t : getData().getMap().getTerritories()) {
      for (final Unit u : t.getMatches(Matches.unitIsOwnedBy(player))) {
        if (u.getProductionLimit() >= 0) {
          change.add(ChangeFactory.unitPropertyChange(u, -1, Unit.PropertyName.PRODUCTION_LIMIT));
        }
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  @Override
  public void end() {
    if (Diplomacy.inUse(getData())) {
      Diplomacy.enforce(bridge, player);
    }
    WarDiscount.purchaseEnd(bridge, player);
    super.end();
    pendingProductionRules = null;
    needToInitialize = true;
    boughtThisTurn = new IntegerMap<>();
    stagePaidThisTurn = new HashSet<>();
  }

  /** How many units of each type (by name) the player has bought this turn. */
  public IntegerMap<String> getBoughtThisTurn() {
    return new IntegerMap<>(boughtThisTurn);
  }

  @Override
  public Serializable saveState() {
    final PurchaseExtendedDelegateState state = new PurchaseExtendedDelegateState();
    state.superState = super.saveState();
    state.needToInitialize = needToInitialize;
    state.pendingProductionRules = pendingProductionRules;
    state.boughtThisTurn = boughtThisTurn;
    state.stagePaidThisTurn = stagePaidThisTurn;
    return state;
  }

  @Override
  public void loadState(final Serializable state) {
    final PurchaseExtendedDelegateState s = (PurchaseExtendedDelegateState) state;
    super.loadState(s.superState);
    needToInitialize = s.needToInitialize;
    pendingProductionRules = s.pendingProductionRules;
    boughtThisTurn = s.boughtThisTurn == null ? new IntegerMap<>() : s.boughtThisTurn;
    stagePaidThisTurn = s.stagePaidThisTurn == null ? new HashSet<>() : s.stagePaidThisTurn;
  }

  @Override
  public boolean delegateCurrentlyRequiresUserInput() {
    if (!canWePurchaseOrRepair()) {
      return false;
    }
    // if my capital is captured, I can't produce, but I may have PUs if I captured someone else's
    // capital
    return TerritoryAttachment.doWeHaveEnoughCapitalsToProduce(player, getData().getMap());
  }

  protected boolean canWePurchaseOrRepair() {
    if (player.getProductionFrontier() != null
        && player.getProductionFrontier().getRules() != null) {
      for (final ProductionRule rule : player.getProductionFrontier().getRules()) {
        if (player.getResources().has(rule.getCosts())) {
          return true;
        }
      }
    }
    if (player.getRepairFrontier() != null && player.getRepairFrontier().getRules() != null) {
      for (final RepairRule rule : player.getRepairFrontier().getRules()) {
        if (player.getResources().has(rule.getCosts())) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * subclasses can over ride this method to use different restrictions as to what a player can buy.
   */
  protected boolean canAfford(final IntegerMap<Resource> costs, final GamePlayer player) {
    return player.getResources().has(costs);
  }

  @Override
  public @Nullable String purchase(final IntegerMap<ProductionRule> productionRules) {
    final IntegerMap<Resource> costs = getCosts(productionRules);
    final IntegerMap<NamedAttachable> results = getResults(productionRules);
    if (!canAfford(costs, player)) {
      return NOT_ENOUGH_RESOURCES;
    }
    // payments for units under construction: no more than there are units to pay for
    final IntegerMap<UnitType> stagePayments = new IntegerMap<>();
    for (final NamedAttachable next : results.keySet()) {
      if (next instanceof UnitType type
          && type.getUnitAttachment().getBuildStageAdvance() != null) {
        stagePayments.add(type.getUnitAttachment().getBuildStageAdvance(), results.getInt(type));
      }
    }
    for (final UnitType stage : stagePayments.keySet()) {
      final int payable = BuildStages.payable(getData(), player, stage, stagePaidThisTurn).size();
      if (stagePayments.getInt(stage) > payable) {
        return String.format(
            "May only pay a stage for %d of %s (undamaged, not paid for this turn)",
            payable, stage.getName());
      }
    }
    // rules 1.12, 15.2: types bought only while there is a land zone to place them
    for (final NamedAttachable next : results.keySet()) {
      if (next instanceof UnitType type) {
        final Optional<String> error = SpecialProduction.purchaseError(player, type);
        if (error.isPresent()) {
          return error.get();
        }
      }
    }
    // check to see if player has too many of any building with a building limit
    for (final NamedAttachable next : results.keySet()) {
      if (!(next instanceof Resource)) {
        final UnitType type = (UnitType) next;
        final int quantity = results.getInt(type);
        final int maxPerTurn = type.getUnitAttachment().getMaxBuiltPerTurn();
        if (maxPerTurn >= 0 && boughtThisTurn.getInt(type.getName()) + quantity > maxPerTurn) {
          return String.format(
              "May only buy %d of %s per turn (%d bought already)",
              maxPerTurn, type.getName(), boughtThisTurn.getInt(type.getName()));
        }
        final int maxBuilt = type.getUnitAttachment().getMaxBuiltPerPlayer();
        if (maxBuilt == 0) {
          return "May not build any of this unit right now: " + type.getName();
        } else if (maxBuilt > 0) {
          // count how many units are yet to be placed or are in the field
          int currentlyBuilt = player.getUnitCollection().countMatches(Matches.unitIsOfType(type));

          final Predicate<Unit> unitTypeOwnedBy =
              Matches.unitIsOfType(type).and(Matches.unitIsOwnedBy(player));
          for (final Territory t : getData().getMap().getTerritories()) {
            currentlyBuilt += t.getUnitCollection().countMatches(unitTypeOwnedBy);
          }

          // Use Math.max(0, ...) to avoid negative if existing count exceeds limit.
          final int allowedBuild = Math.max(0, maxBuilt - currentlyBuilt);
          if (quantity > allowedBuild) {
            return String.format(
                "May only build %s of %s this turn, may only build %s total",
                allowedBuild, type.getName(), maxBuilt);
          }
        }
      }
    }
    // remove first, since add logs PUs remaining
    final Collection<Unit> totalUnits = new ArrayList<>();
    final Collection<UnitType> totalUnitTypes = new ArrayList<>();
    final Collection<Resource> totalResources = new ArrayList<>();
    final CompositeChange changes = new CompositeChange();
    // add changes for added resources
    // and find all added units
    for (final NamedAttachable next : results.keySet()) {
      if (next instanceof Resource) {
        final Resource resource = (Resource) next;
        final int quantity = results.getInt(resource);
        final Change change = ChangeFactory.changeResourcesChange(player, resource, quantity);
        changes.add(change);
        for (int i = 0; i < quantity; i++) {
          totalResources.add(resource);
        }
      } else {
        final UnitType type = (UnitType) next;
        final int quantity = results.getInt(type);
        if (type.getUnitAttachment().getBuildStageAdvance() != null) {
          // a payment for a unit under construction, applied below: nothing to place
          boughtThisTurn.add(type.getName(), quantity);
          for (int i = 0; i < quantity; i++) {
            totalUnitTypes.add(type);
          }
          continue;
        }
        final Collection<Unit> units = type.create(quantity, player);
        totalUnits.addAll(units);
        boughtThisTurn.add(type.getName(), quantity);
        for (int i = 0; i < quantity; i++) {
          totalUnitTypes.add(type);
        }
      }
    }
    final Collection<NamedAttachable> totalAll = new ArrayList<>();
    totalAll.addAll(totalUnitTypes);
    totalAll.addAll(totalResources);
    // add changes for added units
    if (!totalUnits.isEmpty()) {
      final Change change = ChangeFactory.addUnits(player, totalUnits);
      changes.add(change);
    }
    // pay the stages, those nearest completion first, so that each unit moves one stage
    final List<String> stageLines = new ArrayList<>();
    final List<UnitType> stages = new ArrayList<>(stagePayments.keySet());
    stages.sort(
        Comparator.comparingInt(BuildStages::paymentsLeft).thenComparing(UnitType::getName));
    for (final UnitType stage : stages) {
      final List<BuildStages.Queued> queued =
          BuildStages.payable(getData(), player, stage, stagePaidThisTurn);
      for (final BuildStages.Queued q : queued.subList(0, stagePayments.getInt(stage))) {
        final UnitType next = stage.getUnitAttachment().getNextBuildStage();
        stagePaidThisTurn.add(BuildStages.replace(changes, q, next, 0));
        stageLines.add(
            stage.getName()
                + (q.where() == null ? "" : " in " + q.where().getName())
                + " becomes "
                + next.getName());
      }
    }
    totalUnits.stream()
        .filter(BuildStages.unitIsUnderConstruction())
        .forEach(stagePaidThisTurn::add);
    // add changes for spent resources
    final String remaining = removeFromPlayer(costs, changes);
    // add history event
    final String transcriptText;
    if (!totalAll.isEmpty()) {
      transcriptText =
          player.getName()
              + " buy "
              + MyFormatter.defaultNamedToTextList(totalAll, ", ", true)
              + "; "
              + remaining;
    } else {
      transcriptText = player.getName() + " buy nothing; " + remaining;
    }
    bridge.getHistoryWriter().startEvent(transcriptText, totalUnits);
    stageLines.forEach(line -> bridge.getHistoryWriter().addChildToEvent(line));
    // commit changes
    bridge.addChange(changes);
    // Capital Ships started (e.g. Global War 1936: the USA's income for Japan's)
    CapitalShipIncome.apply(bridge, player, totalUnits, CapitalShipIncome.START);
    return null;
  }

  @Override
  public @Nullable String purchaseRepair(final Map<Unit, IntegerMap<RepairRule>> repairRules) {
    final IntegerMap<Resource> costs = getRepairCosts(repairRules, player);
    if (!canAfford(costs, player)) {
      return NOT_ENOUGH_RESOURCES;
    }
    if (!Properties.getDamageFromBombingDoneToUnitsInsteadOfTerritories(
        getData().getProperties())) {
      return null;
    }
    // Get the map of the factories that were repaired and how much for each
    final IntegerMap<Unit> repairMap = getUnitRepairs(repairRules);
    if (repairMap.isEmpty()) {
      return null;
    }
    // remove first, since add logs PUs remaining
    final CompositeChange changes = new CompositeChange();
    final Set<Unit> repairUnits = new HashSet<>(repairMap.keySet());
    final IntegerMap<Unit> damageMap = new IntegerMap<>();
    for (final Unit unit : repairUnits) {
      final int repairCount = repairMap.getInt(unit);
      // Display appropriate damaged/repaired factory and factory damage totals
      if (repairCount > 0) {
        final int newDamageTotal = Math.max(0, unit.getUnitDamage() - repairCount);
        if (newDamageTotal != unit.getUnitDamage()) {
          damageMap.put(unit, newDamageTotal);
        }
      }
    }
    if (!damageMap.isEmpty()
        && Properties.getProductionFixedAtStartOfTurn(getData().getProperties())) {
      changes.add(productionLimitsForRepairs(damageMap.keySet()));
    }
    if (!damageMap.isEmpty()) {
      changes.add(
          ChangeFactory.bombingUnitDamage(
              damageMap,
              bridge.getData().getMap().getTerritories().stream()
                  .filter(
                      territory -> !Collections.disjoint(territory.getUnits(), damageMap.keySet()))
                  .collect(Collectors.toList())));
    }
    // add changes for spent resources
    final String remaining = removeFromPlayer(costs, changes);
    // add history event
    final String transcriptText;
    if (!damageMap.isEmpty()) {
      transcriptText =
          player.getName()
              + " repair damage of "
              + MyFormatter.integerUnitMapToString(repairMap, ", ", "x ", true)
              + "; "
              + remaining;
    } else {
      transcriptText = player.getName() + " repair nothing; " + remaining;
    }
    bridge.getHistoryWriter().startEvent(transcriptText, new HashSet<>(damageMap.keySet()));
    // commit changes
    if (!changes.isEmpty()) {
      bridge.addChange(changes);
    }
    return null;
  }

  /**
   * A factory repaired this turn produces no more this turn than at the start of the turn (e.g.
   * Global War 1936 rule 13.2.1): the limit is what it produces now, before the repair.
   */
  private Change productionLimitsForRepairs(final Collection<Unit> repaired) {
    final CompositeChange change = new CompositeChange();
    for (final Territory t : getData().getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        if (repaired.contains(u)
            && u.getProductionLimit() < 0
            && ShipyardProduction.hasProductionLimit(u.getType())) {
          // a facility with slots (dockyard, shipyard) has none while damaged
          change.add(
              ChangeFactory.unitPropertyChange(
                  u,
                  Matches.unitCanProduceUnits().test(u)
                      ? UnitUtils.getHowMuchCanUnitProduce(u, t, true, true)
                      : ShipyardProduction.slotsNow(getData(), u),
                  Unit.PropertyName.PRODUCTION_LIMIT));
        }
      }
    }
    return change;
  }

  private static IntegerMap<Unit> getUnitRepairs(
      final Map<Unit, IntegerMap<RepairRule>> repairRules) {
    final IntegerMap<Unit> repairMap = new IntegerMap<>();
    for (final Unit u : repairRules.keySet()) {
      final IntegerMap<RepairRule> rules = repairRules.get(u);
      final TreeSet<RepairRule> repRules = new TreeSet<>(repairRuleComparator);
      repRules.addAll(rules.keySet());
      for (final RepairRule repairRule : repRules) {
        final int quantity = rules.getInt(repairRule) * repairRule.getResults().getInt(u.getType());
        repairMap.add(u, quantity);
      }
    }
    return repairMap;
  }

  private static IntegerMap<Resource> getCosts(final IntegerMap<ProductionRule> productionRules) {
    final IntegerMap<Resource> costs = new IntegerMap<>();
    for (final ProductionRule rule : productionRules.keySet()) {
      costs.addMultiple(rule.getCosts(), productionRules.getInt(rule));
    }
    return costs;
  }

  private IntegerMap<Resource> getRepairCosts(
      final Map<Unit, IntegerMap<RepairRule>> repairRules, final GamePlayer player) {
    final IntegerMap<Resource> costs = new IntegerMap<>();
    for (final IntegerMap<RepairRule> map : repairRules.values()) {
      for (final RepairRule rule : map.keySet()) {
        costs.addMultiple(rule.getCosts(), map.getInt(rule));
      }
    }

    final double discount =
        TechAbilityAttachment.getRepairDiscount(
            TechTracker.getCurrentTechAdvances(player, getData().getTechnologyFrontier()));
    if (discount != 1.0D) {
      costs.multiplyAllValuesBy(discount);
    }
    return costs;
  }

  private static IntegerMap<NamedAttachable> getResults(
      final IntegerMap<ProductionRule> productionRules) {
    final IntegerMap<NamedAttachable> costs = new IntegerMap<>();
    for (final ProductionRule rule : productionRules.keySet()) {
      costs.addMultiple(rule.getResults(), productionRules.getInt(rule));
    }
    return costs;
  }

  @Override
  public Class<IPurchaseDelegate> getRemoteType() {
    return IPurchaseDelegate.class;
  }

  protected String removeFromPlayer(
      final IntegerMap<Resource> costs, final CompositeChange changes) {
    final StringBuilder returnString = new StringBuilder("Remaining resources: ");
    final IntegerMap<Resource> left = player.getResources().getResourcesCopy();
    left.subtract(costs);
    for (final Entry<Resource, Integer> entry : left.entrySet()) {
      returnString
          .append(entry.getValue())
          .append(" ")
          .append(entry.getKey().getName())
          .append("; ");
    }
    for (final Resource resource : costs.keySet()) {
      final float quantity = costs.getInt(resource);
      final int cost = (int) quantity;
      final Change change = ChangeFactory.changeResourcesChange(player, resource, -cost);
      changes.add(change);
    }
    return returnString.toString();
  }

  public void setPendingProductionRules(
      @Nullable IntegerMap<ProductionRule> pendingProductionRules) {
    this.pendingProductionRules = pendingProductionRules;
  }

  @Override
  public void setHasPostedTurnSummary(final boolean hasPostedTurnSummary) {
    // nothing for now
  }

  @Override
  public boolean getHasPostedTurnSummary() {
    return false;
  }

  @Override
  public boolean postTurnSummary(final PbemMessagePoster poster, final String title) {
    return poster.post(bridge.getHistoryWriter(), title);
  }
}
