package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.TerritoryEffectAttachment;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.Value;
import org.triplea.java.ChangeOnNextMajorRelease;
import org.triplea.java.RemoveOnNextMajorRelease;

/** Exposes the battle state and allows updates to it */
public interface BattleState {

  @Getter
  enum Side {
    OFFENSE(IBattle.WhoWon.ATTACKER),
    DEFENSE(IBattle.WhoWon.DEFENDER);

    private final IBattle.WhoWon whoWon;

    Side(final IBattle.WhoWon whoWon) {
      this.whoWon = whoWon;
    }

    public Side getOpposite() {
      return this == OFFENSE ? DEFENSE : OFFENSE;
    }
  }

  enum UnitBattleStatus {
    // units that are either undamaged or damaged
    ALIVE,
    // units that are dead but can still act
    // (such as defending units that haven't had their turn to return fire)
    CASUALTY,
    // units that are no longer in the game
    REMOVED_CASUALTY,
  }

  @Getter
  class UnitBattleFilter {
    public static final UnitBattleFilter ACTIVE =
        new UnitBattleFilter(UnitBattleStatus.ALIVE, UnitBattleStatus.CASUALTY);
    public static final UnitBattleFilter ALIVE = new UnitBattleFilter(UnitBattleStatus.ALIVE);
    public static final UnitBattleFilter CASUALTY = new UnitBattleFilter(UnitBattleStatus.CASUALTY);
    public static final UnitBattleFilter REMOVED_CASUALTY =
        new UnitBattleFilter(UnitBattleStatus.REMOVED_CASUALTY);

    private final EnumSet<UnitBattleStatus> filter;

    UnitBattleFilter(final UnitBattleStatus... status) {
      this.filter = EnumSet.noneOf(UnitBattleStatus.class);
      Collections.addAll(this.filter, status);
    }
  }

  @Value(staticConstructor = "of")
  class BattleStatus {
    int round;
    int maxRounds;
    boolean isOver;
    boolean isAmphibious;
    boolean isHeadless;

    public boolean isLastRound() {
      return maxRounds > 0 && maxRounds <= round;
    }

    public boolean isFirstRound() {
      return round == 1;
    }
  }

  BattleStatus getStatus();

  /**
   * Whether the battle's round limit comes from its site's terrain, so that at the last round the
   * attacker must retreat (units that cannot are eliminated) instead of the battle ending in a
   * stalemate.
   */
  default boolean isRoundLimitRetreat() {
    return false;
  }

  /** Whether it is a single round of combat during movement ({@link ReactionCombat}). */
  default boolean isReaction() {
    return false;
  }

  /**
   * The round-scoped die shared by Same Luck low-luck rolls. The default returns a throwaway pool
   * (no sharing); only the real battle keeps one that persists across a round's fire steps.
   */
  default SameLuckDiePool getSameLuckDiePool() {
    return new SameLuckDiePool();
  }

  Territory getBattleSite();

  Collection<TerritoryEffect> getTerritoryEffects();

  /**
   * The border territory effects (border terrain) each attacking unit crossed to enter the battle
   * site; units that crossed none are left out. Their combat modifiers count in the first round
   * only.
   */
  default Map<Unit, List<TerritoryEffect>> getAttackerBorderEffects() {
    return Map.of();
  }

  /** The territory each attacking unit attacked from, where known. */
  default Map<Unit, Territory> getAttackerOrigins() {
    return Map.of();
  }

  /** The border defense effects met by each bombarding unit (see getAttackerBorderEffects). */
  default Map<Unit, List<TerritoryEffect>> getBombardingBorderEffects() {
    return Map.of();
  }

  /**
   * The attacking land units that are amphibiously assaulting: unloaded from the sea into the
   * battle site (in the battle calculator: standing in a neighbouring sea zone).
   */
  default Set<Unit> getAmphibiousAttackers() {
    return Set.of();
  }

  /**
   * The attacking units that are not in the battle this round: in the first round, the amphibiously
   * assaulting units of a second wave (unit option amphibiousSecondWave) while defending units are
   * present. They neither fire nor can be hit.
   */
  default Set<Unit> getUnitsSittingOutRound() {
    return Set.of();
  }

  /** The units sitting out the first round join the battle (at the end of that round). */
  default void endSittingOut() {}

  /**
   * The attacking units that take double casualties: those whose border effects give their type
   * double casualties (in every round), and in the first round amphibiously assaulting units with
   * the unit option amphibiousDoubleCasualties, unless a technology of their owner spares them.
   */
  default Set<Unit> getDoubleCasualtyUnits() {
    final Set<Unit> units = new HashSet<>();
    if (getStatus().getRound() == 1) {
      getAmphibiousAttackers().stream()
          .filter(u -> u.getUnitAttachment().isAmphibiousDoubleCasualties())
          .filter(
              u ->
                  !getGameData()
                      .getTechTracker()
                      .hasNoAmphibiousDoubleCasualties(u.getOwner(), u.getType()))
          .forEach(units::add);
    }
    getAttackerBorderEffects()
        .forEach(
            (unit, effects) -> {
              if (effects.stream()
                  .anyMatch(
                      e ->
                          TerritoryEffectAttachment.get(e)
                              .getDoubleCasualties()
                              .contains(unit.getType()))) {
                units.add(unit);
              }
            });
    return units;
  }

  /** {@link #getAttackerBorderEffects()} in the first battle round, none in later rounds. */
  default Map<Unit, List<TerritoryEffect>> getRoundBorderEffects() {
    return getStatus().getRound() == 1 ? getAttackerBorderEffects() : Map.of();
  }

  @ChangeOnNextMajorRelease("Use a BattleId class instead of UUID")
  UUID getBattleId();

  Collection<Unit> filterUnits(UnitBattleFilter status, Side... sides);

  void retreatUnits(Side side, Collection<Unit> units);

  Collection<Unit> removeNonCombatants(Side side);

  /**
   * Mark the units that will be dying
   *
   * <p>Units that are only damaged should not be passed into this method.
   *
   * @param casualties units that are dying
   * @param side the side the unit are on
   */
  void markCasualties(Collection<Unit> casualties, Side side);

  Collection<Unit> getBombardingUnits();

  GamePlayer getPlayer(Side side);

  GameData getGameData();

  Collection<Territory> getAttackerRetreatTerritories();

  Collection<Unit> getDependentUnits(Collection<Unit> units);

  Collection<Unit> getTransportDependents(Collection<Unit> units);

  Collection<IBattle> getDependentBattles();

  @RemoveOnNextMajorRelease
  @Deprecated
  List<String> getStepStrings();

  Optional<String> findStepNameForFiringUnits(Collection<Unit> firingUnits);

  /**
   * Recompute the step strings from the current battle state and rebroadcast them to the display.
   * Call this when firing groups have changed (e.g. due to casualties taken in an earlier step) so
   * the UI's step list stays in sync with the steps the engine will actually execute.
   */
  void refreshStepStringsAndNotifyDisplay(IDelegateBridge bridge);
}
