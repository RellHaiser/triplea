package games.strategy.triplea.delegate.battle.steps.fire;

import static games.strategy.triplea.delegate.battle.BattleState.Side.DEFENSE;
import static games.strategy.triplea.delegate.battle.BattleState.Side.OFFENSE;
import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ALIVE;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.history.change.HistoryChangeFactory;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.delegate.BorderDefenses;
import games.strategy.triplea.delegate.DiceRoll;
import games.strategy.triplea.delegate.Die;
import games.strategy.triplea.delegate.ExecutionStack;
import games.strategy.triplea.delegate.battle.BattleActions;
import games.strategy.triplea.delegate.battle.BattleDelegate;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.casualty.CasualtySelector;
import games.strategy.triplea.delegate.battle.steps.BattleStep;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import games.strategy.triplea.delegate.power.calculator.CombatValueBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AllArgsConstructor;

/**
 * Coastal artillery (Global War 1936 rule 13.2.7): in the first round of a land battle, each
 * defending unit with {@code coastalDefense} fires once per attacking ship that bombards, or
 * unloads units into the battle, from a sea zone whose border it guards, up to its maximum number
 * of shots. The attacker chooses the ships lost; a transport sunk takes its cargo with it.
 */
@AllArgsConstructor
public class CoastalArtilleryFire implements BattleStep {
  private static final long serialVersionUID = -4515207431906353211L;

  public static final String NAME = "Coastal artillery fire";

  protected final BattleState battleState;

  protected final BattleActions battleActions;

  @Override
  public List<StepDetails> getAllStepDetails() {
    return firingUnits().isEmpty() ? List.of() : List.of(new StepDetails(NAME, this));
  }

  @Override
  public Order getOrder() {
    return Order.COASTAL_ARTILLERY;
  }

  @Override
  public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
    for (final Unit artillery : firingUnits()) {
      fire(artillery, bridge);
    }
  }

  private List<Unit> firingUnits() {
    if (!battleState.getStatus().isFirstRound() || battleState.getBattleSite().isWater()) {
      return List.of();
    }
    return battleState.filterUnits(ALIVE, DEFENSE).stream()
        .filter(u -> u.getUnitAttachment().getCoastalDefenseShots() > 0)
        .filter(u -> !targets(u).isEmpty())
        .toList();
  }

  /** The ships, by sea zone, that {@code artillery} may fire at. */
  private Map<Unit, Territory> targets(final Unit artillery) {
    final Territory site = battleState.getBattleSite();
    final Collection<Unit> bombarding = battleState.getBombardingUnits();
    final Collection<Unit> landed = battleState.filterUnits(ALIVE, OFFENSE);
    final Map<Unit, Territory> targets = new LinkedHashMap<>();
    for (final Territory sea : battleState.getGameData().getMap().getNeighbors(site)) {
      if (!sea.isWater() || !BorderDefenses.guards(artillery, site, sea)) {
        continue;
      }
      for (final Unit ship : sea.getUnitCollection()) {
        if (bombarding.contains(ship) || !cargoLanded(ship, landed).isEmpty()) {
          targets.put(ship, sea);
        }
      }
    }
    return targets;
  }

  /** The units {@code transport} unloaded into this battle that still fight in it. */
  private List<Unit> cargoLanded(final Unit transport, final Collection<Unit> landed) {
    final Territory site = battleState.getBattleSite();
    return transport.getUnloaded().stream()
        .filter(u -> site.equals(u.getUnloadedTo()) && landed.contains(u))
        .toList();
  }

  private void fire(final Unit artillery, final IDelegateBridge bridge) {
    final Map<Unit, Territory> targets = targets(artillery);
    if (targets.isEmpty()) {
      return;
    }
    final GamePlayer defender = battleState.getPlayer(DEFENSE);
    final GamePlayer attacker = battleState.getPlayer(OFFENSE);
    final int strength = artillery.getUnitAttachment().getCoastalDefenseStrength();
    final int shots =
        Math.min(artillery.getUnitAttachment().getCoastalDefenseShots(), targets.size());
    final String annotation =
        defender.getName() + " coastal artillery fires in " + battleState.getBattleSite().getName();
    final int[] rolls =
        bridge.getRandom(
            battleState.getGameData().getDiceSides(), shots, defender, DiceType.COMBAT, annotation);
    final List<Die> dice = new ArrayList<>();
    int hits = 0;
    for (final int roll : rolls) {
      final boolean hit = roll < strength;
      hits += hit ? 1 : 0;
      dice.add(new Die(roll, strength, hit ? Die.DieType.HIT : Die.DieType.MISS));
    }
    final DiceRoll diceRoll =
        new DiceRoll(
            dice,
            hits,
            shots * strength / (double) battleState.getGameData().getDiceSides(),
            defender.getName());
    bridge.getHistoryWriter().addChildToEvent(annotation + ": " + hits + " hits", diceRoll);
    if (hits == 0) {
      return;
    }
    final CasualtyDetails casualties =
        CasualtySelector.selectCasualties(
            attacker,
            new ArrayList<>(targets.keySet()),
            CombatValueBuilder.navalBombardmentCombatValue()
                // copies: the AI is called through a remote interface (arguments must serialize)
                .enemyUnits(new ArrayList<>(battleState.filterUnits(ALIVE, DEFENSE)))
                .friendlyUnits(new ArrayList<>(targets.keySet()))
                .supportAttachments(battleState.getGameData().getUnitTypeList().getSupportRules())
                .lhtrHeavyBombers(
                    Properties.getLhtrHeavyBombers(battleState.getGameData().getProperties()))
                .gameDiceSides(battleState.getGameData().getDiceSides())
                .territoryEffects(battleState.getTerritoryEffects())
                .build(),
            battleState.getBattleSite(),
            bridge,
            "Hits from coastal artillery, ",
            diceRoll,
            battleState.getBattleId(),
            battleState.getStatus().isHeadless(),
            hits,
            true);
    if (!battleState.getStatus().isHeadless()) {
      bridge
          .getDisplayChannelBroadcaster()
          .casualtyNotification(
              battleState.getBattleId(),
              NAME,
              diceRoll,
              attacker,
              new ArrayList<>(casualties.getKilled()),
              new ArrayList<>(casualties.getDamaged()),
              Map.of());
    }
    applyCasualties(casualties, targets, bridge);
  }

  private void applyCasualties(
      final CasualtyDetails casualties,
      final Map<Unit, Territory> targets,
      final IDelegateBridge bridge) {
    final Collection<Unit> landed = battleState.filterUnits(ALIVE, OFFENSE);
    final Map<Territory, Set<Unit>> sunk = new LinkedHashMap<>();
    final Set<Unit> lostCargo = new LinkedHashSet<>();
    for (final Unit ship : casualties.getKilled()) {
      final Set<Unit> lost = sunk.computeIfAbsent(targets.get(ship), k -> new LinkedHashSet<>());
      lost.add(ship);
      lost.addAll(ship.getTransporting());
      lostCargo.addAll(cargoLanded(ship, landed));
    }
    sunk.forEach(
        (sea, lost) -> HistoryChangeFactory.removeUnitsFromTerritory(sea, lost).perform(bridge));
    battleActions.removeBombardingUnits(casualties.getKilled());
    if (!lostCargo.isEmpty()) {
      battleActions.removeUnits(lostCargo, bridge, battleState.getBattleSite(), OFFENSE);
    }
    final Map<Territory, List<Unit>> damaged = new LinkedHashMap<>();
    for (final Unit ship : casualties.getDamaged()) {
      if (!casualties.getKilled().contains(ship)) {
        damaged.computeIfAbsent(targets.get(ship), k -> new ArrayList<>()).add(ship);
      }
    }
    damaged.forEach((sea, ships) -> BattleDelegate.markDamaged(ships, bridge, sea));
  }
}
