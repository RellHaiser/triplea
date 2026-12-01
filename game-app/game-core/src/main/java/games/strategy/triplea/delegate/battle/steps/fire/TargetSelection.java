package games.strategy.triplea.delegate.battle.steps.fire;

import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ALIVE;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.TerritoryEffectAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.DiceRoll;
import games.strategy.triplea.delegate.Die;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import games.strategy.triplea.delegate.data.CasualtyList;
import games.strategy.triplea.delegate.power.calculator.CombatValue;
import games.strategy.triplea.delegate.power.calculator.PowerStrengthAndRolls;
import games.strategy.triplea.delegate.power.calculator.UnitPowerStrengthAndRolls;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Target Selection (Global War 1936 rule 10.2): a hit rolled within a unit's Target Selection range
 * lets the firing player choose the casualty, among the unit types the range is versus. The
 * opposing player chooses the casualties for the other hits. If no unit of those types is among the
 * targets, the hit is an ordinary one.
 *
 * <p>The range comes from the unit ({@code targetSelection}) or, for defenders, from the battle
 * site's terrain ({@code defenseTargetSelection}, e.g. infantry in a city).
 */
@UtilityClass
public class TargetSelection {

  /** A Target Selection hit by {@code firer}, choosing among {@code versus}. */
  public record Hit(Unit firer, Set<UnitType> versus) implements Serializable {}

  private record Rule(int max, Set<UnitType> versus) {}

  private static List<Rule> rules(
      final Unit unit, final BattleState.Side side, final Collection<TerritoryEffect> effects) {
    final List<Rule> rules = new ArrayList<>();
    final UnitAttachment ua = unit.getUnitAttachment();
    if (ua.getTargetSelection() > 0) {
      rules.add(new Rule(ua.getTargetSelection(), ua.getTargetSelectionVersus()));
    }
    if (side == BattleState.Side.DEFENSE) {
      for (final TerritoryEffect effect : effects) {
        final TerritoryEffectAttachment tea = TerritoryEffectAttachment.get(effect);
        final int max = tea.getDefenseTargetSelection(unit.getType());
        if (max > 0) {
          rules.add(new Rule(max, tea.getDefenseTargetSelectionVersus()));
        }
      }
    }
    rules.sort(Comparator.comparingInt(Rule::max).reversed());
    return rules;
  }

  /**
   * The Target Selection hits in a roll of the firing units. The dice follow the firing units in
   * the order {@link PowerStrengthAndRolls} gives them, as when they were rolled.
   */
  public static List<Hit> findHits(
      final BattleState battleState,
      final BattleState.Side side,
      final Collection<Unit> firingUnits,
      final DiceRoll dice,
      final CombatValue combatValue) {
    if (dice.getHits() == 0
        || Properties.getLowLuck(battleState.getGameData().getProperties())
        || Properties.getSameLuck(battleState.getGameData().getProperties())) {
      return List.of(); // low luck dice are not rolled per unit
    }
    final List<Hit> hits = new ArrayList<>();
    final Iterator<Die> rolls = dice.getRolls().iterator();
    for (final UnitPowerStrengthAndRolls unit :
        PowerStrengthAndRolls.build(firingUnits, combatValue).getActiveUnits()) {
      final List<Rule> rules = rules(unit.getUnit(), side, battleState.getTerritoryEffects());
      for (int i = 0; i < unit.getRolls() && rolls.hasNext(); i++) {
        final Die die = rolls.next();
        if (die.getType() != Die.DieType.HIT) {
          continue;
        }
        rules.stream()
            .filter(rule -> die.getValue() < rule.max()) // die values are 0-based
            .findFirst()
            .ifPresent(rule -> hits.add(new Hit(unit.getUnit(), rule.versus())));
      }
    }
    return hits;
  }

  /**
   * The firing player chooses the casualties of the Target Selection hits. AI players, and
   * simulations, take the most valuable targets; a human player is asked, with those preselected.
   */
  static CasualtyDetails selectCasualties(
      final IDelegateBridge bridge, final SelectCasualties step, final List<Hit> hits) {
    final BattleState battleState = step.getBattleState();
    final GamePlayer chooser = battleState.getPlayer(step.getSide());
    final GamePlayer hitPlayer = battleState.getPlayer(step.getSide().getOpposite());
    final Collection<Unit> targets =
        step.getFiringGroup().getTargetUnits().stream()
            .filter(battleState.filterUnits(ALIVE, step.getSide().getOpposite())::contains)
            .toList();
    final IntegerMap<UnitType> costs = bridge.getCostsForTuv(hitPlayer);

    final Map<Set<UnitType>, Integer> hitsByVersus = new LinkedHashMap<>();
    hits.forEach(hit -> hitsByVersus.merge(hit.versus(), 1, Integer::sum));

    final CasualtyList result = new CasualtyList();
    boolean autoCalculated = true;
    final IntegerMap<Unit> taken = new IntegerMap<>();
    for (final Map.Entry<Set<UnitType>, Integer> entry : hitsByVersus.entrySet()) {
      final List<Unit> eligible =
          targets.stream()
              .filter(unit -> entry.getKey().contains(unit.getType()))
              .filter(unit -> hitPointsLeft(unit, taken) > 0)
              .toList();
      final CasualtyList best = mostValuable(eligible, entry.getValue(), costs, taken);
      if (best.size() == 0) {
        continue; // nothing of those types: ordinary hits
      }
      CasualtyList chosen = best;
      final int hitPoints = eligible.stream().mapToInt(unit -> hitPointsLeft(unit, taken)).sum();
      if (!chooser.isAi()
          && !chooser.isNull()
          && !battleState.getStatus().isHeadless()
          && hitPoints > best.size()) {
        final Player player = bridge.getRemotePlayer(chooser);
        final CasualtyDetails answer =
            player.selectCasualties(
                eligible,
                Map.of(),
                best.size(),
                "Target Selection: choose " + hitPlayer.getName() + " casualties, ",
                step.getFireRoundState().getDice(),
                hitPlayer,
                battleState.filterUnits(ALIVE, step.getSide().getOpposite()),
                battleState.filterUnits(ALIVE, step.getSide()),
                false,
                List.of(),
                best,
                battleState.getBattleId(),
                battleState.getBattleSite(),
                true);
        if (answer != null
            && answer.size() == best.size()
            && eligible.containsAll(answer.getKilled())
            && eligible.containsAll(answer.getDamaged())) {
          chosen = answer;
          autoCalculated = false;
        }
      }
      chosen.getKilled().forEach(unit -> take(unit, taken, result));
      chosen.getDamaged().forEach(unit -> take(unit, taken, result));
    }
    return new CasualtyDetails(result, autoCalculated);
  }

  private static int hitPointsLeft(final Unit unit, final IntegerMap<Unit> taken) {
    return unit.getUnitAttachment().getHitPoints() - unit.getHits() - taken.getInt(unit);
  }

  /** One hit on the unit: it is killed if that was its last hit point, damaged otherwise. */
  private static void take(
      final Unit unit, final IntegerMap<Unit> taken, final CasualtyList result) {
    if (result.getKilled().contains(unit)) {
      return;
    }
    if (hitPointsLeft(unit, taken) <= 1) {
      result.getDamaged().removeIf(unit::equals);
      result.addToKilled(unit);
    } else {
      result.addToDamaged(unit);
    }
    taken.add(unit, 1);
  }

  /** The best picks for the firing player: kill the most valuable units it can, then damage. */
  private static CasualtyList mostValuable(
      final List<Unit> eligible,
      final int hits,
      final IntegerMap<UnitType> costs,
      final IntegerMap<Unit> alreadyTaken) {
    final IntegerMap<Unit> taken = new IntegerMap<>(alreadyTaken);
    final CasualtyList picks = new CasualtyList();
    for (int i = 0; i < hits; i++) {
      final Unit best =
          eligible.stream()
              .filter(unit -> hitPointsLeft(unit, taken) > 0)
              .min(
                  Comparator.<Unit>comparingInt(unit -> hitPointsLeft(unit, taken) == 1 ? 0 : 1)
                      .thenComparing(
                          Comparator.<Unit>comparingInt(unit -> costs.getInt(unit.getType()))
                              .reversed()))
              .orElse(null);
      if (best == null) {
        break;
      }
      if (hitPointsLeft(best, taken) == 1) {
        picks.addToKilled(best);
      } else {
        picks.addToDamaged(best);
      }
      taken.add(best, 1);
    }
    return picks;
  }
}
