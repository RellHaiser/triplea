package games.strategy.triplea.delegate.power.calculator;

import games.strategy.engine.data.GameSequence;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.Barbarossa;
import games.strategy.triplea.delegate.Blitzkrieg;
import games.strategy.triplea.delegate.TerritoryEffectHelper;
import games.strategy.triplea.delegate.TransportTracker;
import games.strategy.triplea.delegate.battle.BattleState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import javax.annotation.Nonnull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import org.triplea.java.collections.IntegerMap;

/**
 * Calculates offense strength and roll for non-AA dice
 *
 * <p>This takes into account marine, bombarding, territory effects, friendly support, and enemy
 * support
 */
@Builder
@Value
@Getter(AccessLevel.NONE)
class MainOffenseCombatValue implements CombatValue {

  @Nonnull GameSequence gameSequence;

  @Nonnull Integer gameDiceSides;

  @Nonnull Boolean lhtrHeavyBombers;

  @Nonnull AvailableSupports strengthSupportFromFriends;
  @Nonnull AvailableSupports strengthSupportFromEnemies;
  @Nonnull AvailableSupports rollSupportFromFriends;
  @Nonnull AvailableSupports rollSupportFromEnemies;

  @Nonnull Collection<TerritoryEffect> territoryEffects;

  /**
   * The border territory effects (border terrain) each attacking unit crossed into the battle site.
   * Only given for the first battle round: attackers get their own border's modifiers, defenders
   * those of every border the attackers crossed.
   */
  @Nonnull @Builder.Default Map<Unit, List<TerritoryEffect>> attackerBorderEffects = Map.of();

  @Getter(onMethod_ = @Override)
  @Nonnull
  @Builder.Default
  Collection<Unit> friendUnits = List.of();

  @Getter(onMethod_ = @Override)
  @Nonnull
  @Builder.Default
  Collection<Unit> enemyUnits = List.of();

  @Override
  public RollCalculator getRoll() {
    return new MainOffenseRoll(rollSupportFromFriends.copy(), rollSupportFromEnemies.copy());
  }

  @Override
  public StrengthCalculator getStrength() {
    return new MainOffenseStrength(
        gameDiceSides,
        territoryEffects,
        strengthSupportFromFriends.copy(),
        strengthSupportFromEnemies.copy(),
        CombatModifiers.onlyHighest(gameSequence),
        attackerBorderEffects,
        enemyUnits);
  }

  @Override
  public int getDiceSides(final Unit unit) {
    return gameDiceSides;
  }

  @Override
  public BattleState.Side getBattleSide() {
    return BattleState.Side.OFFENSE;
  }

  @Override
  public boolean chooseBestRoll(final Unit unit) {
    return lhtrHeavyBombers || unit.getUnitAttachment().getChooseBestRoll();
  }

  @Override
  public Collection<TerritoryEffect> getBorderEffects(final Unit unit) {
    return attackerBorderEffects.getOrDefault(unit, List.of());
  }

  @Override
  public CombatValue buildWithNoUnitSupports() {
    return MainOffenseCombatValue.builder()
        .gameDiceSides(gameDiceSides)
        .gameSequence(gameSequence)
        .lhtrHeavyBombers(lhtrHeavyBombers)
        .rollSupportFromFriends(AvailableSupports.EMPTY_RESULT)
        .rollSupportFromEnemies(AvailableSupports.EMPTY_RESULT)
        .strengthSupportFromFriends(AvailableSupports.EMPTY_RESULT)
        .strengthSupportFromEnemies(AvailableSupports.EMPTY_RESULT)
        .friendUnits(List.of())
        .enemyUnits(List.of())
        .territoryEffects(territoryEffects)
        .attackerBorderEffects(attackerBorderEffects)
        .build();
  }

  @Override
  public CombatValue buildOppositeCombatValue() {
    return MainDefenseCombatValue.builder()
        .gameDiceSides(gameDiceSides)
        .gameSequence(gameSequence)
        .lhtrHeavyBombers(lhtrHeavyBombers)
        .rollSupportFromFriends(rollSupportFromEnemies)
        .rollSupportFromEnemies(rollSupportFromFriends)
        .strengthSupportFromFriends(strengthSupportFromEnemies)
        .strengthSupportFromEnemies(strengthSupportFromFriends)
        .friendUnits(enemyUnits)
        .enemyUnits(friendUnits)
        .territoryEffects(territoryEffects)
        .attackerBorderEffects(attackerBorderEffects)
        .build();
  }

  @Value
  static class MainOffenseRoll implements RollCalculator {

    AvailableSupports supportFromFriends;
    AvailableSupports supportFromEnemies;

    @Override
    public RollValue getRoll(final Unit unit) {
      return RollValue.of(unit.getUnitAttachment().getAttackRolls(unit.getOwner()))
          .add(supportFromFriends.giveSupportToUnit(unit))
          .add(supportFromEnemies.giveSupportToUnit(unit));
    }

    @Override
    public Map<Unit, IntegerMap<Unit>> getSupportGiven() {
      return SupportCalculator.getCombinedSupportGiven(supportFromFriends, supportFromEnemies);
    }
  }

  @Value
  @AllArgsConstructor
  static class MainOffenseStrength implements StrengthCalculator {

    int gameDiceSides;
    @Nonnull Collection<TerritoryEffect> territoryEffects;
    AvailableSupports supportFromFriends;
    AvailableSupports supportFromEnemies;
    boolean onlyHighestModifiers;
    @Nonnull Map<Unit, List<TerritoryEffect>> borderEffects;
    // for the bonus of aircraft on Maritime Air Patrol against submarines
    @Nonnull Collection<Unit> enemyUnits;

    MainOffenseStrength(
        final int gameDiceSides,
        final Collection<TerritoryEffect> territoryEffects,
        final AvailableSupports supportFromFriends,
        final AvailableSupports supportFromEnemies) {
      this(gameDiceSides, territoryEffects, supportFromFriends, supportFromEnemies, false);
    }

    MainOffenseStrength(
        final int gameDiceSides,
        final Collection<TerritoryEffect> territoryEffects,
        final AvailableSupports supportFromFriends,
        final AvailableSupports supportFromEnemies,
        final boolean onlyHighestModifiers) {
      this(
          gameDiceSides,
          territoryEffects,
          supportFromFriends,
          supportFromEnemies,
          onlyHighestModifiers,
          Map.of());
    }

    MainOffenseStrength(
        final int gameDiceSides,
        final Collection<TerritoryEffect> territoryEffects,
        final AvailableSupports supportFromFriends,
        final AvailableSupports supportFromEnemies,
        final boolean onlyHighestModifiers,
        final Map<Unit, List<TerritoryEffect>> borderEffects) {
      this(
          gameDiceSides,
          territoryEffects,
          supportFromFriends,
          supportFromEnemies,
          onlyHighestModifiers,
          borderEffects,
          List.of());
    }

    @Override
    public StrengthValue getStrength(final Unit unit) {
      final UnitAttachment ua = unit.getUnitAttachment();
      // Blitzkrieg (Global War 1936 rule 15.1): no city penalty for the attackers that turn
      final Collection<TerritoryEffect> territoryEffects =
          TerritoryEffectHelper.withBorderEffects(
              Blitzkrieg.attackEffects(unit, this.territoryEffects),
              List.of(borderEffects.getOrDefault(unit, List.of())));
      final int patrolBonus = AirPatrol.attackBonus(unit, enemyUnits);
      final int firstWaveBonus =
          ua.getFirstWaveAttackBonus() != 0
                  && unit.getWasAmphibious()
                  && TransportTracker.landedFromFirstWaveTransport(unit)
              ? ua.getFirstWaveAttackBonus()
              : 0;
      if (onlyHighestModifiers) {
        final List<Integer> modifiers = new ArrayList<>();
        if (ua.getIsMarine() != 0 && unit.getWasAmphibious()) {
          modifiers.add(ua.getIsMarine());
        }
        if (patrolBonus != 0) {
          modifiers.add(patrolBonus);
        }
        if (firstWaveBonus != 0) {
          modifiers.add(firstWaveBonus);
        }
        modifiers.addAll(
            TerritoryEffectHelper.getTerritoryCombatModifiers(
                unit.getType(), territoryEffects, false));
        modifiers.addAll(supportFromFriends.giveSupportModifiersToUnit(unit));
        modifiers.addAll(supportFromEnemies.giveSupportModifiersToUnit(unit));
        final int base = ua.getAttack(unit.getOwner());
        return StrengthValue.of(
            gameDiceSides,
            CombatModifiers.outside(
                base,
                CombatModifiers.apply(base, modifiers),
                Barbarossa.attackBonus(unit, enemyUnits)));
      }
      int strength = ua.getAttack(unit.getOwner()) + patrolBonus + firstWaveBonus;
      if (ua.getIsMarine() != 0 && unit.getWasAmphibious()) {
        strength += ua.getIsMarine();
      }

      return StrengthValue.of(gameDiceSides, strength + Barbarossa.attackBonus(unit, enemyUnits))
          .add(
              TerritoryEffectHelper.getTerritoryCombatBonus(
                  unit.getType(), territoryEffects, false))
          .add(supportFromFriends.giveSupportToUnit(unit))
          .add(supportFromEnemies.giveSupportToUnit(unit));
    }

    @Override
    public Map<Unit, IntegerMap<Unit>> getSupportGiven() {
      return SupportCalculator.getCombinedSupportGiven(supportFromFriends, supportFromEnemies);
    }
  }
}
