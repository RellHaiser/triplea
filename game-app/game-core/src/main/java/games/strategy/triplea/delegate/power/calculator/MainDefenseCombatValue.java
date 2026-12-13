package games.strategy.triplea.delegate.power.calculator;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameSequence;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.RulesAttachment;
import games.strategy.triplea.attachments.TerritoryEffectAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.Barbarossa;
import games.strategy.triplea.delegate.SurpriseAttack;
import games.strategy.triplea.delegate.TerritoryEffectHelper;
import games.strategy.triplea.delegate.battle.BattleState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import org.triplea.java.collections.IntegerMap;

/**
 * Calculates defense strength and roll for non-AA dice
 *
 * <p>This takes into account territory effects, friendly support, and enemy support
 */
@Builder
@Value
@Getter(AccessLevel.NONE)
class MainDefenseCombatValue implements CombatValue {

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

  /** The battle's site and round (a Surprise Attack's first round penalty); none if null. */
  @Nullable @Builder.Default Territory battleSite = null;

  @Nonnull @Builder.Default Integer battleRound = 0;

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
    return new MainDefenseRoll(rollSupportFromFriends.copy(), rollSupportFromEnemies.copy());
  }

  @Override
  public StrengthCalculator getStrength() {
    return new MainDefenseStrength(
        gameSequence,
        gameDiceSides,
        TerritoryEffectHelper.withBorderEffects(territoryEffects, attackerBorderEffects.values()),
        strengthSupportFromFriends.copy(),
        strengthSupportFromEnemies.copy(),
        CombatModifiers.onlyHighest(gameSequence),
        enemyUnits,
        battleSite,
        battleRound);
  }

  @Override
  public int getDiceSides(final Unit unit) {
    return gameDiceSides;
  }

  @Override
  public BattleState.Side getBattleSide() {
    return BattleState.Side.DEFENSE;
  }

  @Override
  public boolean chooseBestRoll(final Unit unit) {
    return lhtrHeavyBombers || unit.getUnitAttachment().getChooseBestRoll();
  }

  @Override
  public CombatValue buildWithNoUnitSupports() {
    return MainDefenseCombatValue.builder()
        .gameSequence(gameSequence)
        .gameDiceSides(gameDiceSides)
        .lhtrHeavyBombers(lhtrHeavyBombers)
        .rollSupportFromFriends(AvailableSupports.EMPTY_RESULT)
        .rollSupportFromEnemies(AvailableSupports.EMPTY_RESULT)
        .strengthSupportFromFriends(AvailableSupports.EMPTY_RESULT)
        .strengthSupportFromEnemies(AvailableSupports.EMPTY_RESULT)
        .friendUnits(List.of())
        .enemyUnits(List.of())
        .territoryEffects(territoryEffects)
        .attackerBorderEffects(attackerBorderEffects)
        .battleSite(battleSite)
        .battleRound(battleRound)
        .build();
  }

  @Override
  public CombatValue buildOppositeCombatValue() {
    return MainOffenseCombatValue.builder()
        .gameSequence(gameSequence)
        .gameDiceSides(gameDiceSides)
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
  static class MainDefenseRoll implements RollCalculator {

    AvailableSupports supportFromFriends;
    AvailableSupports supportFromEnemies;

    @Override
    public RollValue getRoll(final Unit unit) {
      return RollValue.of(unit.getUnitAttachment().getDefenseRolls(unit.getOwner()))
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
  static class MainDefenseStrength implements StrengthCalculator {

    GameSequence gameSequence;
    int gameDiceSides;
    @Nonnull Collection<TerritoryEffect> territoryEffects;
    AvailableSupports supportFromFriends;
    AvailableSupports supportFromEnemies;
    boolean onlyHighestModifiers;
    Collection<Unit> enemyUnits;
    @Nullable Territory battleSite;
    int battleRound;

    MainDefenseStrength(
        final GameSequence gameSequence,
        final int gameDiceSides,
        final Collection<TerritoryEffect> territoryEffects,
        final AvailableSupports supportFromFriends,
        final AvailableSupports supportFromEnemies) {
      this(
          gameSequence,
          gameDiceSides,
          territoryEffects,
          supportFromFriends,
          supportFromEnemies,
          false,
          List.of(),
          null,
          0);
    }

    /** The unit's defense; naval transports may have more against submarines (technology). */
    private int getDefense(final Unit unit) {
      final UnitAttachment ua = unit.getUnitAttachment();
      final int defense = ua.getDefense(unit.getOwner());
      return ua.isSea()
              && ua.getTransportCapacity() > 0
              && enemyUnits.stream().anyMatch(AirPatrol::isSubmarine)
          ? Math.max(defense, AirPatrol.defenseAgainstSubmarines(unit))
          : defense;
    }

    @Override
    public StrengthValue getStrength(final Unit unit) {
      int strength = getDefense(unit);
      boolean allowFriendly = true;
      if (isFirstTurnLimitedRoll(unit.getOwner())) {
        // if first turn is limited, the strength is a max of 1 and no friendly support
        strength = Math.min(1, strength);
        allowFriendly = false;
      }
      if (onlyHighestModifiers) {
        final List<Integer> modifiers = new ArrayList<>();
        // terrain leaves aircraft that scrambled into the battle alone (e.g. Global War 1936 rule
        // 13.1.5, on surrounded cities)
        if (!unit.getWasScrambled() || !unit.getUnitAttachment().isAir()) {
          modifiers.addAll(
              TerritoryEffectHelper.getTerritoryCombatModifiers(
                  unit.getType(), territoryEffects, true));
        }
        if (allowFriendly) {
          modifiers.addAll(supportFromFriends.giveSupportModifiersToUnit(unit));
        }
        modifiers.addAll(supportFromEnemies.giveSupportModifiersToUnit(unit));
        return StrengthValue.of(
            gameDiceSides,
            CombatModifiers.outside(
                strength, CombatModifiers.apply(strength, modifiers), outsideModifier(unit)));
      }
      StrengthValue strengthValue =
          StrengthValue.of(
                  gameDiceSides, strength == 0 ? 0 : Math.max(1, strength + outsideModifier(unit)))
              .add(
                  TerritoryEffectHelper.getTerritoryCombatBonus(
                      unit.getType(), territoryEffects, true));

      if (allowFriendly) {
        strengthValue = strengthValue.add(supportFromFriends.giveSupportToUnit(unit));
      }
      strengthValue = strengthValue.add(supportFromEnemies.giveSupportToUnit(unit));
      return strengthValue;
    }

    /**
     * The modifiers outside rule 0.5's highest bonus and penalty (Global War 1936): Operation
     * Barbarossa's -1, a home defense bonus (Dug in Defense) of the zone's territory effects and a
     * Surprise Attack's -1 on the first round.
     */
    private int outsideModifier(final Unit unit) {
      return TerritoryEffectAttachment.homeDefense(unit, territoryEffects)
          - Barbarossa.defensePenalty(unit, enemyUnits)
          - SurpriseAttack.defensePenalty(unit, battleSite, battleRound);
    }

    private boolean isFirstTurnLimitedRoll(final GamePlayer player) {
      // If player is null, Round > 1, or player has negate rule set: return false
      return !player.isNull()
          && gameSequence.getRound() == 1
          && !isNegateDominatingFirstRoundAttack(player)
          && isDominatingFirstRoundAttack(gameSequence.getStep().getPlayerId());
    }

    private boolean isNegateDominatingFirstRoundAttack(final GamePlayer player) {
      final RulesAttachment ra = player.getRulesAttachment();
      return ra != null && ra.getNegateDominatingFirstRoundAttack();
    }

    private boolean isDominatingFirstRoundAttack(final GamePlayer player) {
      if (player == null) {
        return false;
      }
      final RulesAttachment ra = player.getRulesAttachment();
      return ra != null && ra.getDominatingFirstRoundAttack();
    }

    @Override
    public Map<Unit, IntegerMap<Unit>> getSupportGiven() {
      return SupportCalculator.getCombinedSupportGiven(supportFromFriends, supportFromEnemies);
    }
  }
}
