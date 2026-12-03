package games.strategy.triplea.delegate.battle.steps.fire;

import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ALIVE;

import com.google.common.annotations.VisibleForTesting;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Properties;
import games.strategy.triplea.delegate.DiceRoll;
import games.strategy.triplea.delegate.EditDelegate;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.casualty.CasualtySelector;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import games.strategy.triplea.delegate.power.calculator.CombatValueBuilder;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.NoArgsConstructor;
import lombok.Value;
import org.triplea.java.collections.CollectionUtils;

/** Selects casualties for normal (basically, anything that isn't AA) hits */
@NoArgsConstructor
public class SelectMainBattleCasualties
    implements BiFunction<IDelegateBridge, SelectCasualties, CasualtyDetails>, Serializable {
  private static final long serialVersionUID = -7908927357325784680L;

  private Select selectFunction = new Select();

  @VisibleForTesting
  SelectMainBattleCasualties(final Select selectFunction) {
    this.selectFunction = selectFunction;
  }

  @Override
  public CasualtyDetails apply(final IDelegateBridge bridge, final SelectCasualties step) {
    final CasualtyDetails casualties = applyOnce(bridge, step);
    return step.getSide() == BattleState.Side.DEFENSE
            && !EditDelegate.getEditMode(step.getBattleState().getGameData().getProperties())
        ? withDoubleCasualties(bridge, step, casualties, selectFunction)
        : casualties;
  }

  /** Adds the double casualties (see below) to casualties already chosen, e.g. by AA fire. */
  public static CasualtyDetails withDoubleCasualties(
      final IDelegateBridge bridge, final SelectCasualties step, final CasualtyDetails first) {
    return withDoubleCasualties(bridge, step, first, new Select());
  }

  /**
   * Double casualties (e.g. attacking across the Maginot Line): each hit taken by an attacking unit
   * that suffers double casualties removes a second such unit as well, chosen by its owner.
   */
  private static CasualtyDetails withDoubleCasualties(
      final IDelegateBridge bridge,
      final SelectCasualties step,
      final CasualtyDetails first,
      final Select selectFunction) {
    final Set<Unit> doubled = step.getBattleState().getDoubleCasualtyUnits();
    if (doubled.isEmpty()) {
      return first;
    }
    final int extra =
        (int)
            (first.getKilled().stream().filter(doubled::contains).count()
                + first.getDamaged().stream().filter(doubled::contains).count());
    final Set<Unit> alreadyHit = new HashSet<>(first.getKilled());
    alreadyHit.addAll(first.getDamaged());
    final List<Unit> candidates =
        step.getFiringGroup().getTargetUnits().stream()
            .filter(doubled::contains)
            .filter(u -> !alreadyHit.contains(u))
            .collect(Collectors.toList());
    if (extra == 0 || candidates.isEmpty()) {
      return first;
    }
    // amphibiously assaulting units go first, if there are enough of them
    final List<Unit> heldBack = heldBackCasualties(step, candidates);
    if (!heldBack.isEmpty()) {
      final List<Unit> amphibious = new ArrayList<>(candidates);
      amphibious.removeAll(heldBack);
      if (getMaxHits(amphibious) >= extra) {
        candidates.retainAll(amphibious);
      }
    }
    final CasualtyDetails second =
        getMaxHits(candidates) <= extra
            ? new CasualtyDetails(candidates, List.of(), true)
            : selectFunction.apply(bridge, step, candidates, extra);
    final List<Unit> killed = new ArrayList<>(first.getKilled());
    killed.addAll(second.getKilled());
    final List<Unit> damaged = new ArrayList<>(first.getDamaged());
    damaged.addAll(second.getDamaged());
    return new CasualtyDetails(
        killed, damaged, first.getAutoCalculated() && second.getAutoCalculated());
  }

  private CasualtyDetails applyOnce(final IDelegateBridge bridge, final SelectCasualties step) {
    final List<TargetSelection.Hit> targetSelectionHits =
        step.getFireRoundState().getTargetSelectionHits();
    if (!targetSelectionHits.isEmpty()
        && !EditDelegate.getEditMode(step.getBattleState().getGameData().getProperties())) {
      // the firing player chooses the Target Selection casualties, then the opposing player the
      // rest
      final CasualtyDetails chosen =
          TargetSelection.selectCasualties(bridge, step, targetSelectionHits);
      if (chosen.size() > 0) {
        final DiceRoll dice = step.getFireRoundState().getDice();
        final int otherHits = dice.getHits() - chosen.size();
        if (otherHits <= 0) {
          return chosen;
        }
        final Set<Unit> alreadyHit = new HashSet<>(chosen.getKilled());
        alreadyHit.addAll(chosen.getDamaged());
        final CasualtyDetails others =
            select(
                bridge,
                step,
                alreadyHit,
                new DiceRoll(
                    dice.getRolls(), otherHits, dice.getExpectedHits(), dice.getPlayerName()));
        final List<Unit> killed = new ArrayList<>(chosen.getKilled());
        killed.addAll(others.getKilled());
        final List<Unit> damaged = new ArrayList<>(chosen.getDamaged());
        damaged.addAll(others.getDamaged());
        return new CasualtyDetails(
            killed, damaged, chosen.getAutoCalculated() && others.getAutoCalculated());
      }
    }
    return select(bridge, step, Set.of(), null);
  }

  /**
   * Selects the casualties for the dice ({@code otherDice}, or the round's dice when null) among
   * the targets, leaving out {@code alreadyHit}.
   */
  private CasualtyDetails select(
      final IDelegateBridge bridge,
      final SelectCasualties step,
      final Set<Unit> alreadyHit,
      final @Nullable DiceRoll otherDice) {
    final TargetUnits targetUnits = getTargetUnits(step);
    if (!alreadyHit.isEmpty()) {
      targetUnits.combatUnits.removeAll(alreadyHit);
      targetUnits.restrictedTransports.removeAll(alreadyHit);
    }
    final int hitCount =
        (otherDice == null ? step.getFireRoundState().getDice() : otherDice).getHits();
    final List<Unit> heldBack =
        EditDelegate.getEditMode(step.getBattleState().getGameData().getProperties())
            ? List.of()
            : heldBackCasualties(step, targetUnits.combatUnits);
    if (!heldBack.isEmpty()) {
      targetUnits.combatUnits.removeAll(heldBack);
      final int firstHitPoints = getMaxHits(targetUnits.combatUnits);
      if (hitCount > firstHitPoints) {
        // all the units that go first are hit; the other land units take the rest
        final int rest = hitCount - firstHitPoints;
        final CasualtyDetails others;
        if (getMaxHits(heldBack) <= rest) {
          others = new CasualtyDetails(heldBack, List.of(), true);
        } else if (otherDice == null) {
          others = selectFunction.apply(bridge, step, heldBack, rest);
        } else {
          others = selectFunction.apply(bridge, step, heldBack, rest, otherDice);
        }
        final List<Unit> killed = new ArrayList<>(targetUnits.combatUnits);
        killed.addAll(others.getKilled());
        return new CasualtyDetails(killed, others.getDamaged(), others.getAutoCalculated());
      }
    }
    final int totalHitPointsAvailable = getMaxHits(targetUnits.combatUnits);
    final int hitsLeftForRestrictedTransports = hitCount - totalHitPointsAvailable;

    final CasualtyDetails casualtyDetails;
    if (EditDelegate.getEditMode(step.getBattleState().getGameData().getProperties())) {
      final CasualtyDetails message =
          selectFunction.apply(bridge, step, step.getFiringGroup().getTargetUnits(), 0);
      casualtyDetails = new CasualtyDetails(message, true);

    } else if (totalHitPointsAvailable > hitCount) {
      // not all units were hit so the player needs to pick which ones are killed
      casualtyDetails =
          otherDice == null
              ? selectFunction.apply(bridge, step, targetUnits.combatUnits, hitCount)
              : selectFunction.apply(bridge, step, targetUnits.combatUnits, hitCount, otherDice);

    } else if (totalHitPointsAvailable == hitCount || targetUnits.restrictedTransports.isEmpty()) {
      // all of the combat units were hit so kill them without asking the player
      casualtyDetails = new CasualtyDetails(targetUnits.combatUnits, List.of(), true);

    } else if (hitsLeftForRestrictedTransports >= targetUnits.restrictedTransports.size()) {
      // in addition to the combat units, all of the restricted transports were hit
      // so kill them all without asking the player
      targetUnits.combatUnits.addAll(targetUnits.restrictedTransports);
      casualtyDetails = new CasualtyDetails(targetUnits.combatUnits, List.of(), true);

    } else {
      // not all restricted transports were hit so the player needs to pick which ones are killed
      final Collection<Unit> transports =
          limitTransportsToSelect(
              targetUnits.restrictedTransports, hitsLeftForRestrictedTransports);
      final CasualtyDetails message =
          otherDice == null
              ? selectFunction.apply(bridge, step, transports, hitsLeftForRestrictedTransports)
              : selectFunction.apply(
                  bridge, step, transports, hitsLeftForRestrictedTransports, otherDice);
      targetUnits.combatUnits.addAll(message.getKilled());
      casualtyDetails = new CasualtyDetails(targetUnits.combatUnits, List.of(), true);
    }
    return casualtyDetails;
  }

  /**
   * With the property "Amphibious Assaulting Units Are Casualties First", the attacking land units
   * among {@code targets} that must wait until the amphibiously assaulting ones among them are all
   * hit. Empty unless the defender is firing and some of the targets are amphibiously assaulting.
   */
  private static List<Unit> heldBackCasualties(
      final SelectCasualties step, final Collection<Unit> targets) {
    if (step.getSide() != BattleState.Side.DEFENSE
        || !Properties.getAmphibiousUnitsAreCasualtiesFirst(
            step.getBattleState().getGameData().getProperties())) {
      return List.of();
    }
    final Set<Unit> amphibious = step.getBattleState().getAmphibiousAttackers();
    if (targets.stream().noneMatch(amphibious::contains)) {
      return List.of();
    }
    return targets.stream()
        .filter(Matches.unitIsLand())
        .filter(u -> !amphibious.contains(u))
        .collect(Collectors.toList());
  }

  @Value(staticConstructor = "of")
  private static class TargetUnits {
    List<Unit> combatUnits;
    List<Unit> restrictedTransports;
  }

  private TargetUnits getTargetUnits(final SelectCasualties step) {
    final TargetUnits targetUnits;
    if (Properties.getTransportCasualtiesRestricted(
        step.getBattleState().getGameData().getProperties())) {
      targetUnits =
          TargetUnits.of(
              CollectionUtils.getMatches(
                  step.getFiringGroup().getTargetUnits(),
                  Matches.unitIsNotSeaTransportButCouldBeCombatSeaTransport()
                      .or(Matches.unitIsNotSea())),
              CollectionUtils.getMatches(
                  step.getFiringGroup().getTargetUnits(),
                  Matches.unitIsSeaTransportButNotCombatSeaTransport().and(Matches.unitIsSea())));
    } else {
      targetUnits =
          TargetUnits.of(
              new ArrayList<>(step.getFiringGroup().getTargetUnits()), new ArrayList<>());
    }
    return targetUnits;
  }

  /**
   * The maximum number of hits that this collection of units can sustain, taking into account units
   * with two hits, and accounting for existing damage.
   */
  private static int getMaxHits(final Collection<Unit> units) {
    int count = 0;
    for (final Unit unit : units) {
      count += unit.getUnitAttachment().getHitPoints();
      count -= unit.getHits();
    }
    return count;
  }

  /**
   * Limit the number of transports to hitsLeftForTransports per ally
   *
   * @param restrictedTransports All the transports available to be selected
   * @param hitsLeftForTransports The number of transports per ally to return
   * @return List of transports that is equal to a maximum of hitsLeftForTransports * ally count
   */
  private List<Unit> limitTransportsToSelect(
      final Collection<Unit> restrictedTransports, final int hitsLeftForTransports) {
    final Map<GamePlayer, Collection<Unit>> alliedHitPlayer = new HashMap<>();
    for (final Unit unit : restrictedTransports) {
      alliedHitPlayer.computeIfAbsent(unit.getOwner(), (owner) -> new ArrayList<>()).add(unit);
    }
    final List<Unit> transportsToSelect = new ArrayList<>();
    for (final Map.Entry<GamePlayer, Collection<Unit>> playerTransports :
        alliedHitPlayer.entrySet()) {
      transportsToSelect.addAll(
          playerTransports.getValue().stream()
              .limit(hitsLeftForTransports)
              .collect(Collectors.toList()));
    }
    return transportsToSelect;
  }

  static class Select implements Serializable {
    private static final long serialVersionUID = 7023198402140098480L;

    public CasualtyDetails apply(
        final IDelegateBridge bridge,
        final SelectCasualties step,
        final Collection<Unit> targetsToPickFrom,
        final int diceHitOverride) {
      return apply(
          bridge, step, targetsToPickFrom, diceHitOverride, step.getFireRoundState().getDice());
    }

    /** As above, for the given dice instead of the round's (the hits left by Target Selection). */
    public CasualtyDetails apply(
        final IDelegateBridge bridge,
        final SelectCasualties step,
        final Collection<Unit> targetsToPickFrom,
        final int diceHitOverride,
        final DiceRoll dice) {

      return CasualtySelector.selectCasualties(
          step.getBattleState().getPlayer(step.getSide().getOpposite()),
          targetsToPickFrom,
          CombatValueBuilder.mainCombatValue()
              .enemyUnits(step.getBattleState().filterUnits(ALIVE, step.getSide()))
              .friendlyUnits(step.getBattleState().filterUnits(ALIVE, step.getSide().getOpposite()))
              .side(step.getSide().getOpposite())
              .gameSequence(step.getBattleState().getGameData().getSequence())
              .supportAttachments(
                  step.getBattleState().getGameData().getUnitTypeList().getSupportRules())
              .lhtrHeavyBombers(
                  Properties.getLhtrHeavyBombers(
                      step.getBattleState().getGameData().getProperties()))
              .gameDiceSides(step.getBattleState().getGameData().getDiceSides())
              .territoryEffects(step.getBattleState().getTerritoryEffects())
              .attackerBorderEffects(step.getBattleState().getRoundBorderEffects())
              .build(),
          step.getBattleState().getBattleSite(),
          bridge,
          "Hits from " + step.getFiringGroup().getDisplayName() + ", ",
          dice,
          step.getBattleState().getBattleId(),
          step.getBattleState().getStatus().isHeadless(),
          diceHitOverride,
          true);
    }
  }
}
