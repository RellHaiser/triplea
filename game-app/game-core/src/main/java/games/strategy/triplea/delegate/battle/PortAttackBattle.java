package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.history.change.HistoryChangeFactory;
import games.strategy.triplea.Properties;
import games.strategy.triplea.delegate.DiceRoll;
import games.strategy.triplea.delegate.ExecutionStack;
import games.strategy.triplea.delegate.IExecutable;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.PortAttacks;
import games.strategy.triplea.delegate.ShipCrews;
import games.strategy.triplea.delegate.SurpriseAttack;
import games.strategy.triplea.delegate.battle.BattleState.Side;
import games.strategy.triplea.delegate.battle.casualty.CasualtySelector;
import games.strategy.triplea.delegate.battle.casualty.CasualtySortingUtil;
import games.strategy.triplea.delegate.battle.steps.fire.TargetSelection;
import games.strategy.triplea.delegate.data.BattleRecord.BattleResultDescription;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import games.strategy.triplea.delegate.dice.RollDiceFactory;
import games.strategy.triplea.delegate.power.calculator.CombatValue;
import games.strategy.triplea.delegate.power.calculator.CombatValueBuilder;
import games.strategy.triplea.util.TuvUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import org.triplea.sound.SoundPath;

/**
 * A port attack ({@link PortAttacks}; Global War 1936 rule 10.6.4), sited in the sea zone the
 * aircraft attack from. One round, in which every unit hit still fires:
 *
 * <ol>
 *   <li>The defender may send fighters (canIntercept): those that bases scramble from territories
 *       beside the sea zone ({@link ScrambleLogic}), and those in the facility's land zone. They
 *       stay where they are based.
 *   <li>The fighters of both sides fire; their hits are taken by enemy aircraft first.
 *   <li>The other attackers fire; their owner chooses the casualties of Target Selection hits.
 *       Those that cannot hit every surface warship (seaplanes) fire last, and their hits count
 *       only if a submarine they can hit is there or they can hit all that is left.
 *   <li>The facility, unless it has its maximum damage, fires anti-aircraft fire, one die for each
 *       attacking aircraft. The ships do not fire.
 * </ol>
 */
public class PortAttackBattle extends AbstractBattle {
  private static final long serialVersionUID = 3187264909231475003L;

  private static final String FIGHTERS_LAUNCH = "Defender launches fighters";
  private static final String FIGHTERS_FIRE = "Attacking fighters fire";
  private static final String DEFENDERS_FIRE = "Defending fighters fire";
  private static final String BOMBERS_FIRE = "Attacking bombers fire";
  private static final String SEAPLANES_FIRE = "Attacking seaplanes fire";
  private static final String AA_FIRE = "Anti-aircraft fire";

  @Getter private final Unit facility;

  /** The facility's land zone. */
  @Getter private final Territory land;

  private final ExecutionStack stack = new ExecutionStack();
  // aircraft that moved on from the sea zone: they rejoin if that move is undone
  private final Set<Unit> movedOn = new HashSet<>();
  // the attackers that fire: casualties do too
  private List<Unit> attackersFiring = new ArrayList<>();
  // the defending fighters and where they are based
  private final Map<Unit, Territory> fighters = new LinkedHashMap<>();
  private final List<Unit> killedAttackers = new ArrayList<>();
  private final List<Unit> killedDefenders = new ArrayList<>();

  PortAttackBattle(
      final Territory sea,
      final Unit facility,
      final Territory land,
      final GameData data,
      final GamePlayer attacker,
      final BattleTracker battleTracker) {
    super(sea, attacker, battleTracker, BattleType.PORT_ATTACK, data);
    this.facility = facility;
    this.land = land;
    updateShips();
  }

  private void updateShips() {
    defendingUnits = new ArrayList<>(PortAttacks.ships(attacker, facility, land));
    if (PortAttacks.mayAttack(attacker, facility.getOwner()) || defendingUnits.isEmpty()) {
      defender = facility.getOwner();
    } else {
      defender = defendingUnits.get(0).getOwner();
    }
  }

  /** There may be one in a sea zone for each facility it faces. */
  @Override
  public boolean equals(final Object o) {
    return super.equals(o)
        && o instanceof PortAttackBattle other
        && other.facility.equals(facility);
  }

  @Override
  public int hashCode() {
    return super.hashCode();
  }

  @Override
  public boolean isEmpty() {
    return attackingUnits.isEmpty();
  }

  /** Adds {@code units}; without {@code targets}, only those that had moved on from here. */
  @Override
  public Change addAttackChange(
      final Route route, final Collection<Unit> units, final Map<Unit, Set<Unit>> targets) {
    for (final Unit u : units) {
      final boolean returns = movedOn.remove(u);
      if ((targets != null || returns) && !attackingUnits.contains(u)) {
        attackingUnits.add(u);
      }
    }
    return ChangeFactory.EMPTY_CHANGE;
  }

  /** Whether {@code unit} rejoins this attack when its last move is undone. */
  public boolean hadMovedOn(final Unit unit) {
    return movedOn.contains(unit);
  }

  @Override
  public Change removeAttack(final Route route, final Collection<Unit> units) {
    for (final Unit u : units) {
      if (attackingUnits.remove(u)) {
        movedOn.add(u);
      }
    }
    return ChangeFactory.EMPTY_CHANGE;
  }

  /** The move that brought {@code units} here is undone. */
  void undoAttack(final Collection<Unit> units) {
    attackingUnits.removeAll(units);
    movedOn.removeAll(units);
  }

  @Override
  public void unitsLostInPrecedingBattle(
      final Collection<Unit> units, final IDelegateBridge bridge, final boolean withdrawn) {
    attackingUnits.removeAll(units);
  }

  @Override
  public void fight(final IDelegateBridge bridge) {
    if (stack.isExecuting()) {
      showBattle(bridge);
      stack.execute(bridge);
      return;
    }
    attackingUnits.retainAll(battleSite.getUnits());
    updateShips();
    if (attackingUnits.isEmpty() || defendingUnits.isEmpty()) {
      end(bridge, BattleResultDescription.NO_BATTLE);
      return;
    }
    bridge
        .getHistoryWriter()
        .startEvent(
            attacker.getName()
                + " attacks the ships in port in "
                + land.getName()
                + " with "
                + attackingUnits.size()
                + " aircraft",
            new ArrayList<>(attackingUnits));
    CasualtySortingUtil.sortPreBattle(attackingUnits);
    attackersFiring = new ArrayList<>(attackingUnits);
    showBattle(bridge);
    bridge.getSoundChannelBroadcaster().playSoundForAll(SoundPath.CLIP_BATTLE_AIR, attacker);
    // in reverse order of execution
    stack.push(new End());
    stack.push(new AaFire());
    stack.push(new AttackersFire(SEAPLANES_FIRE));
    stack.push(new AttackersFire(BOMBERS_FIRE));
    stack.push(new DefendersFire());
    stack.push(new AttackersFire(FIGHTERS_FIRE));
    stack.push(new FightersLaunch());
    stack.execute(bridge);
  }

  private void showBattle(final IDelegateBridge bridge) {
    final var display = bridge.getDisplayChannelBroadcaster();
    display.showBattle(
        battleId,
        battleSite,
        "Port attack in " + land.getName(),
        new ArrayList<>(attackingUnits),
        new ArrayList<>(defendingUnits),
        List.of(),
        List.of(),
        List.of(),
        Map.of(),
        attacker,
        defender,
        false,
        getBattleType(),
        Set.of());
    display.listBattleSteps(
        battleId,
        List.of(
            FIGHTERS_LAUNCH, FIGHTERS_FIRE, DEFENDERS_FIRE, BOMBERS_FIRE, SEAPLANES_FIRE, AA_FIRE));
  }

  private static boolean isFighter(final Unit unit) {
    return Matches.unitCanIntercept().test(unit);
  }

  /** Whether {@code aircraft} cannot hit every surface warship. */
  private boolean isLimited(final Unit aircraft) {
    return gameData.getUnitTypeList().stream()
        .anyMatch(
            t ->
                t.getUnitAttachment().isSurfaceWarship()
                    && !aircraft.getUnitAttachment().getAttacksPorts().contains(t));
  }

  private List<Unit> firing(final String step) {
    return attackersFiring.stream()
        .filter(
            u ->
                step.equals(
                    isFighter(u) ? FIGHTERS_FIRE : isLimited(u) ? SEAPLANES_FIRE : BOMBERS_FIRE))
        .toList();
  }

  private CombatValue combatValue(
      final Side side, final Collection<Unit> friendly, final Collection<Unit> enemy) {
    return CombatValueBuilder.mainCombatValue()
        .enemyUnits(new ArrayList<>(enemy))
        .friendlyUnits(new ArrayList<>(friendly))
        .side(side)
        .gameSequence(gameData.getSequence())
        .supportAttachments(gameData.getUnitTypeList().getSupportRules())
        .lhtrHeavyBombers(Properties.getLhtrHeavyBombers(gameData.getProperties()))
        .gameDiceSides(gameData.getDiceSides())
        .territoryEffects(List.of())
        .build();
  }

  /** {@code player} takes {@code hits} of the dice among {@code targets}. */
  private void takeHits(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Collection<Unit> targets,
      final int hits,
      final DiceRoll dice,
      final String step,
      final CasualtyDetails total) {
    if (hits <= 0 || targets.isEmpty()) {
      return;
    }
    apply(
        bridge,
        CasualtySelector.selectCasualties(
            player,
            new ArrayList<>(targets),
            combatValue(player.equals(attacker) ? Side.OFFENSE : Side.DEFENSE, targets, List.of()),
            battleSite,
            bridge,
            step,
            new DiceRoll(dice.getRolls(), hits, dice.getExpectedHits(), dice.getPlayerName()),
            battleId,
            false,
            hits,
            true),
        total);
  }

  /** The killed leave the map at the end of the battle; damage is marked at once. */
  private void apply(
      final IDelegateBridge bridge, final CasualtyDetails details, final CasualtyDetails total) {
    for (final Unit u : details.getKilled()) {
      if (attackingUnits.remove(u)) {
        killedAttackers.add(u);
      } else if (defendingUnits.remove(u)) {
        killedDefenders.add(u);
      }
      total.addToKilled(u);
    }
    final List<Unit> damaged =
        details.getDamaged().stream().filter(defendingUnits::contains).toList();
    if (!damaged.isEmpty()) {
      BattleDelegate.markDamaged(damaged, bridge, land);
      total.addToDamaged(damaged);
    }
  }

  private static int hitPoints(final Collection<Unit> units) {
    return units.stream().mapToInt(u -> u.getUnitAttachment().getHitPoints() - u.getHits()).sum();
  }

  /** The defender chooses the fighters that take part. */
  class FightersLaunch implements IExecutable {
    private static final long serialVersionUID = -1905327643187706531L;

    @Override
    public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
      if (ScrambleLogic.isByBase(gameData)) {
        scramble(bridge);
      }
      final List<Unit> possible =
          land.getMatches(
              u ->
                  isFighter(u)
                      && PortAttacks.mayAttack(attacker, u.getOwner())
                      && !u.getWasScrambled()
                      && !u.getWasInAirBattle());
      if (!possible.isEmpty() && !defender.isNull()) {
        final Collection<Unit> chosen;
        if (defender.isAi()) {
          chosen = isUnderAttack(land) ? List.of() : possible;
        } else {
          chosen =
              getRemote(defender, bridge)
                  .selectUnitsQuery(
                      land,
                      new ArrayList<>(possible),
                      "Port attack: select fighters to defend the ships in port");
        }
        launch(bridge, land, chosen, possible);
      }
      if (!fighters.isEmpty()) {
        bridge
            .getHistoryWriter()
            .addChildToEvent(
                defender.getName() + " defends with " + fighters.size() + " fighters",
                new ArrayList<>(fighters.keySet()));
        showBattle(bridge);
      }
    }

    /** Fighters from bases beside the sea zone, except those in the facility's land zone. */
    private void scramble(final IDelegateBridge bridge) {
      if (SurpriseAttack.inPortAttack(gameData, battleSite, land)) {
        return;
      }
      final ScrambleLogic logic =
          new ScrambleLogic(gameData, attacker, Set.of(battleSite), battleTracker)
              .against(owner -> PortAttacks.mayAttack(attacker, owner));
      for (final ScrambleLogic.BaseKind kind : logic.baseKinds(battleSite)) {
        final GamePlayer owner = kind.owner();
        if (owner.isNull() || !(owner.equals(defender) || owner.isAllied(defender))) {
          continue;
        }
        final var possible = logic.scramblers(battleSite, kind);
        possible.remove(land);
        possible.values().forEach(tuple -> tuple.getSecond().removeIf(u -> !isFighter(u)));
        possible.values().removeIf(tuple -> tuple.getSecond().isEmpty());
        if (possible.isEmpty()) {
          continue;
        }
        final Map<Territory, Collection<Unit>> chosen;
        if (owner.isAi()) {
          chosen = new LinkedHashMap<>();
          possible.forEach(
              (from, tuple) -> {
                if (!isUnderAttack(from)) {
                  chosen.put(
                      from,
                      tuple.getSecond().stream()
                          .limit(ScrambleLogic.getMaxScrambleCount(tuple.getFirst()))
                          .toList());
                }
              });
        } else {
          chosen = getRemote(owner, bridge).scrambleUnitsQuery(battleSite, possible);
        }
        if (chosen == null) {
          continue;
        }
        possible.forEach(
            (from, tuple) -> {
              final Collection<Unit> units = chosen.get(from);
              if (units != null
                  && units.size() <= ScrambleLogic.getMaxScrambleCount(tuple.getFirst())
                  && launch(bridge, from, units, tuple.getSecond())) {
                bridge.addChange(ScrambleLogic.use(tuple.getFirst(), units.size()));
              }
            });
      }
    }

    private boolean launch(
        final IDelegateBridge bridge,
        final Territory from,
        final Collection<Unit> units,
        final Collection<Unit> possible) {
      if (units == null || units.isEmpty() || !possible.containsAll(units)) {
        return false;
      }
      final CompositeChange change = new CompositeChange();
      for (final Unit u : units) {
        fighters.put(u, from);
        defendingUnits.add(u);
        change.add(ChangeFactory.unitPropertyChange(u, true, Unit.PropertyName.WAS_IN_AIR_BATTLE));
      }
      bridge.addChange(change);
      return true;
    }

    private boolean isUnderAttack(final Territory t) {
      return battleTracker.getPendingBattle(t, BattleType.NORMAL) != null;
    }
  }

  /** The attacking fighters, bombers or seaplanes fire. */
  class AttackersFire implements IExecutable {
    private static final long serialVersionUID = 5210347761954370286L;

    private final String step;
    private DiceRoll dice;

    AttackersFire(final String step) {
      this.step = step;
    }

    @Override
    public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
      final List<Unit> firing = firing(step);
      if (firing.isEmpty() || targets(firing).isEmpty()) {
        return;
      }
      final CombatValue combatValue = combatValue(Side.OFFENSE, attackersFiring, defendingUnits);
      if (dice == null) {
        dice =
            RollDiceFactory.rollBattleDice(
                new ArrayList<>(firing), attacker, bridge, step + ", ", combatValue);
      }
      final CasualtyDetails total = new CasualtyDetails();
      int hits = dice.getHits();
      if (step.equals(FIGHTERS_FIRE)) {
        final List<Unit> aircraft = defendingUnits.stream().filter(fighters::containsKey).toList();
        final int onAircraft = Math.min(hits, hitPoints(aircraft));
        takeHits(bridge, defender, aircraft, onAircraft, dice, step, total);
        hits -= onAircraft;
      } else if (hits > 0) {
        final List<TargetSelection.Hit> selecting =
            TargetSelection.findHits(gameData, List.of(), Side.OFFENSE, firing, dice, combatValue);
        if (!selecting.isEmpty()) {
          final CasualtyDetails chosen =
              TargetSelection.selectCasualties(
                  bridge,
                  new TargetSelection.Choice(
                      attacker,
                      defender,
                      targets(firing),
                      defendingUnits,
                      attackersFiring,
                      dice,
                      false,
                      battleId,
                      battleSite),
                  selecting);
          hits -= chosen.size();
          apply(bridge, chosen, total);
        }
      }
      final List<Unit> targets = targets(firing);
      takeHits(bridge, defender, targets, Math.min(hits, hitPoints(targets)), dice, step, total);
      AirBattle.notifyCasualties(battleId, bridge, step, dice, defender, attacker, total);
    }

    private List<Unit> targets(final List<Unit> firing) {
      final boolean limited = step.equals(SEAPLANES_FIRE);
      final List<Unit> targets =
          defendingUnits.stream()
              .filter(
                  u ->
                      fighters.containsKey(u)
                          ? !limited
                          : firing.stream().anyMatch(a -> PortAttacks.canHit(a, u)))
              .toList();
      return limited
              && targets.size() < defendingUnits.size()
              && targets.stream().noneMatch(Matches.unitCanEvade())
          ? List.of()
          : targets;
    }
  }

  /** The defending fighters fire, those just hit too. */
  class DefendersFire implements IExecutable {
    private static final long serialVersionUID = -6520417739826153047L;

    private DiceRoll dice;

    @Override
    public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
      if (fighters.isEmpty()) {
        return;
      }
      if (dice == null) {
        final List<Unit> firing = new ArrayList<>(fighters.keySet());
        dice =
            RollDiceFactory.rollBattleDice(
                firing,
                defender,
                bridge,
                DEFENDERS_FIRE + ", ",
                combatValue(Side.DEFENSE, firing, attackersFiring));
      }
      hitAttackers(bridge, dice, DEFENDERS_FIRE);
    }
  }

  private void hitAttackers(final IDelegateBridge bridge, final DiceRoll dice, final String step) {
    final CasualtyDetails total = new CasualtyDetails();
    takeHits(
        bridge,
        attacker,
        attackingUnits,
        Math.min(dice.getHits(), hitPoints(attackingUnits)),
        dice,
        step,
        total);
    AirBattle.notifyCasualties(battleId, bridge, step, dice, attacker, defender, total);
  }

  /** The facility's anti-aircraft fire. */
  class AaFire implements IExecutable {
    private static final long serialVersionUID = 2249857110638520914L;

    private DiceRoll dice;

    @Override
    public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
      if (!Matches.unitIsAaForAnything().test(facility)
          || Matches.unitIsAtMaxDamageOrNotCanBeDamaged(land).test(facility)
          || SurpriseAttack.inPortAttack(gameData, battleSite, land)) {
        return;
      }
      if (dice == null) {
        dice =
            RollDiceFactory.rollAaDice(
                attackersFiring,
                List.of(facility),
                bridge,
                land,
                CombatValueBuilder.aaCombatValue()
                    .enemyUnits(List.of())
                    .friendlyUnits(List.of())
                    .side(Side.DEFENSE)
                    .supportAttachments(gameData.getUnitTypeList().getSupportAaRules())
                    .build());
      }
      hitAttackers(bridge, dice, AA_FIRE);
    }
  }

  class End implements IExecutable {
    private static final long serialVersionUID = 7403916285570142369L;

    @Override
    public void execute(final ExecutionStack stack, final IDelegateBridge bridge) {
      attackerLostTuv +=
          TuvUtils.getTuv(killedAttackers, attacker, bridge.getCostsForTuv(attacker), gameData);
      defenderLostTuv +=
          TuvUtils.getTuv(killedDefenders, defender, bridge.getCostsForTuv(defender), gameData);
      remove(bridge, battleSite, killedAttackers);
      final List<Unit> sunk = new ArrayList<>(killedDefenders);
      sunk.removeAll(fighters.keySet());
      for (final Unit u : killedDefenders) {
        if (fighters.containsKey(u)) {
          remove(bridge, fighters.get(u), List.of(u));
        }
      }
      bridge.addChange(ShipCrews.goWith(sunk, land));
      remove(bridge, land, InPort.withCargo(sunk, land));
      HistoryChangeFactory.transformDamagedUnits(
              land,
              defendingUnits.stream()
                  .filter(
                      Matches.unitWhenHitPointsDamagedChangesInto()
                          .and(Matches.unitHasTakenSomeDamage()))
                  .toList(),
              false)
          .perform(bridge);
      PortAttackBattle.this.end(
          bridge,
          sunk.isEmpty()
              ? BattleResultDescription.LOST
              : BattleResultDescription.WON_WITHOUT_CONQUERING);
      bridge
          .getDisplayChannelBroadcaster()
          .battleEnd(battleId, "Port attack over: " + sunk.size() + " ships sunk");
    }

    private void remove(
        final IDelegateBridge bridge, final Territory from, final Collection<Unit> units) {
      if (!units.isEmpty()) {
        HistoryChangeFactory.removeUnitsFromTerritory(from, units).perform(bridge);
      }
    }
  }

  private void end(final IDelegateBridge bridge, final BattleResultDescription result) {
    whoWon =
        switch (result) {
          case NO_BATTLE -> WhoWon.DRAW;
          case LOST -> WhoWon.DEFENDER;
          default -> WhoWon.ATTACKER;
        };
    battleResultDescription = result;
    battleTracker
        .getBattleRecords()
        .addResultToBattle(
            attacker,
            battleId,
            defender,
            attackerLostTuv,
            defenderLostTuv,
            battleResultDescription,
            new BattleResults(this, gameData));
    isOver = true;
    battleTracker.removeBattle(this, gameData);
  }
}
