package games.strategy.triplea.delegate.battle.steps.fire;

import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ALIVE;

import com.google.common.annotations.VisibleForTesting;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.properties.GameProperties;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
    final int hits = step.getFireRoundState().getDice().getHits();
    final List<TargetSelection.Hit> targetSelectionHits =
        step.getFireRoundState().getTargetSelectionHits();
    final boolean editMode =
        EditDelegate.getEditMode(step.getBattleState().getGameData().getProperties());
    if (!targetSelectionHits.isEmpty() && !editMode) {
      // the firing player chooses the Target Selection casualties, then the opposing player the
      // rest
      final CasualtyDetails chosen =
          TargetSelection.selectCasualties(bridge, step, targetSelectionHits);
      if (chosen.size() > 0) {
        final List<Unit> targets = new ArrayList<>(step.getFiringGroup().getTargetUnits());
        return selectByTier(bridge, step, tiers(step, targets), chosen, hits - chosen.size());
      }
    }
    if (!editMode) {
      final TargetUnits targetUnits = getTargetUnits(step);
      final List<List<Unit>> tiers = tiers(step, targetUnits.combatUnits);
      if (tiers.size() > 1 && targetUnits.restrictedTransports.isEmpty()) {
        return selectByTier(
            bridge, step, tiers, new CasualtyDetails(List.of(), List.of(), true), hits);
      }
    }
    return select(bridge, step);
  }

  /**
   * The order in which {@code targets} are hit, each group used up before the next one: aircraft
   * before the rest when units with air superiority fire in the first round, units with the option
   * lastCasualty after the others, and other attacking land units after the amphibiously assaulting
   * ones ({@link #heldBackCasualties}).
   */
  private static List<List<Unit>> tiers(
      final SelectCasualties step, final Collection<Unit> targets) {
    List<List<Unit>> tiers = List.of(new ArrayList<>(targets));
    if (step.getBattleState().getStatus().getRound() == 1
        && !step.getFiringGroup().getFiringUnits().isEmpty()
        && step.getFiringGroup().getFiringUnits().stream()
            .allMatch(u -> u.getUnitAttachment().isAirSuperiority())) {
      tiers = split(tiers, tier -> CollectionUtils.getMatches(tier, Matches.unitIsNotAir()));
    }
    tiers =
        split(
            tiers,
            tier -> CollectionUtils.getMatches(tier, u -> u.getUnitAttachment().isLastCasualty()));
    return split(tiers, tier -> heldBackCasualties(step, tier));
  }

  /** Splits each tier in two, {@code later} giving the units of it that go second. */
  private static List<List<Unit>> split(
      final List<List<Unit>> tiers, final Function<List<Unit>, List<Unit>> later) {
    final List<List<Unit>> out = new ArrayList<>();
    for (final List<Unit> tier : tiers) {
      final List<Unit> second = later.apply(tier);
      final List<Unit> first = new ArrayList<>(tier);
      first.removeAll(second);
      Stream.of(first, second).filter(units -> !units.isEmpty()).forEach(out::add);
    }
    return out;
  }

  /**
   * Adds {@code hits} to the {@code chosen} casualties, taken by the {@code tiers} in order; the
   * owner chooses where a tier is not used up. Units already damaged come last in their tier.
   */
  private CasualtyDetails selectByTier(
      final IDelegateBridge bridge,
      final SelectCasualties step,
      final List<List<Unit>> tiers,
      final CasualtyDetails chosen,
      final int hits) {
    final List<Unit> killed = new ArrayList<>(chosen.getKilled());
    final List<Unit> damaged = new ArrayList<>(chosen.getDamaged());
    boolean autoCalculated = chosen.getAutoCalculated();
    int left = hits;
    for (final List<Unit> tier : tiers) {
      if (left <= 0) {
        break;
      }
      final List<Unit> unhurt = new ArrayList<>(tier);
      unhurt.removeAll(chosen.getKilled());
      unhurt.removeAll(chosen.getDamaged());
      final int hitPoints = getMaxHits(unhurt);
      if (hitPoints > left) {
        final CasualtyDetails details = selectFunction.apply(bridge, step, unhurt, left);
        killed.addAll(details.getKilled());
        damaged.addAll(details.getDamaged());
        autoCalculated &= details.getAutoCalculated();
        break;
      }
      killed.addAll(unhurt);
      left -= hitPoints;
      for (final Unit unit : new LinkedHashSet<>(chosen.getDamaged())) {
        if (left <= 0 || !tier.contains(unit)) {
          continue;
        }
        final int room =
            getMaxHits(List.of(unit)) - Collections.frequency(chosen.getDamaged(), unit);
        if (left >= room) {
          damaged.removeIf(unit::equals);
          killed.add(unit);
        } else {
          damaged.addAll(Collections.nCopies(left, unit));
        }
        left -= Math.min(left, room);
      }
    }
    return new CasualtyDetails(killed, damaged, autoCalculated);
  }

  /** Selects the casualties for the round's dice among all the targets. */
  private CasualtyDetails select(final IDelegateBridge bridge, final SelectCasualties step) {
    final TargetUnits targetUnits = getTargetUnits(step);
    final int hitCount = step.getFireRoundState().getDice().getHits();
    final int totalHitPointsAvailable = getMaxHits(targetUnits.combatUnits);
    final int hitsLeftForRestrictedTransports = hitCount - totalHitPointsAvailable;

    final CasualtyDetails casualtyDetails;
    if (EditDelegate.getEditMode(step.getBattleState().getGameData().getProperties())) {
      final CasualtyDetails message =
          selectFunction.apply(bridge, step, step.getFiringGroup().getTargetUnits(), 0);
      casualtyDetails = new CasualtyDetails(message, true);

    } else if (totalHitPointsAvailable > hitCount) {
      // not all units were hit so the player needs to pick which ones are killed
      casualtyDetails = selectFunction.apply(bridge, step, targetUnits.combatUnits, hitCount);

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
          selectFunction.apply(bridge, step, transports, hitsLeftForRestrictedTransports);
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
      final GameProperties properties = step.getBattleState().getGameData().getProperties();
      DiceRoll dice = step.getFireRoundState().getDice();
      if (dice.getHits() != diceHitOverride
          && !EditDelegate.getEditMode(properties)
          && !Properties.getTransportCasualtiesRestricted(properties)) {
        // CasualtySelector counts the hits of the dice
        dice =
            new DiceRoll(
                dice.getRolls(), diceHitOverride, dice.getExpectedHits(), dice.getPlayerName());
      }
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
