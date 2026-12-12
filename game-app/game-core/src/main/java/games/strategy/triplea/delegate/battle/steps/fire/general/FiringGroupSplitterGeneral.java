package games.strategy.triplea.delegate.battle.steps.fire.general;

import static games.strategy.triplea.delegate.battle.BattleState.Side.DEFENSE;
import static games.strategy.triplea.delegate.battle.BattleState.Side.OFFENSE;
import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ACTIVE;
import static games.strategy.triplea.delegate.battle.BattleState.UnitBattleFilter.ALIVE;
import static games.strategy.triplea.delegate.battle.BattleStepStrings.AIR_FIRE_NON_SUBS;

import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.delegate.AirPatrol;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.steps.fire.FiringGroup;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.Value;
import org.triplea.java.PredicateBuilder;
import org.triplea.java.collections.CollectionUtils;

/**
 * Create firing groups using units
 *
 * <p>The canNotTarget and canNotBeTargetedBy attributes will define what the firing groups are. If
 * there is a target unit that can be targeted by one unit but not by the other, then two firing
 * groups will be created. Both will have the same target unit but the firing unit will be
 * different.
 *
 * <p>If there are multiple isSuicideOnHit unit types in the same group, then there will be one
 * firing group for each of the isSuicideOnHit unit types and one firing group for all the other
 * unit types.
 *
 * <p>See {@link FiringGroup} for why isSuicideOnHit needs to be separated by unit type.
 */
@Value(staticConstructor = "of")
public class FiringGroupSplitterGeneral
    implements Function<BattleState, Collection<FiringGroup>>, Serializable {
  private static final long serialVersionUID = -8563922735558824822L;

  private static final String AIR_SUPERIORITY = "air superiority";

  public enum Type {
    NORMAL,
    FIRST_STRIKE
  }

  BattleState.Side side;

  Type type;

  /** Name displayed in the Battle UI */
  String groupName;

  @Override
  public List<FiringGroup> apply(final BattleState battleState) {
    // units sitting out this round (an amphibious second wave) neither fire nor can be hit
    final Set<Unit> sittingOut = battleState.getUnitsSittingOutRound();
    final Collection<Unit> ourUnits =
        CollectionUtils.difference(battleState.filterUnits(ACTIVE, side), sittingOut);
    final Collection<Unit> enemyUnits =
        CollectionUtils.difference(battleState.filterUnits(ALIVE, side.getOpposite()), sittingOut);
    final Collection<Unit> enemyCombatants =
        CollectionUtils.getMatches(
            getCombatParticipants(battleState, side.getOpposite(), enemyUnits, ourUnits),
            PredicateBuilder.of(Matches.unitIsNotInfrastructure())
                .andIf(side == DEFENSE, Matches.unitIsSuicideOnAttack().negate())
                .andIf(side == OFFENSE, Matches.unitIsSuicideOnDefense().negate())
                .build());
    final Collection<Unit> canFire =
        CollectionUtils.getMatches(
            getCombatParticipants(battleState, side, ourUnits, enemyUnits),
            PredicateBuilder.of(getFiringUnitPredicate(battleState))
                // Remove offense allied units if allied air can not participate
                .andIf(
                    side == OFFENSE
                        && !Properties.getAlliedAirIndependent(
                            battleState.getGameData().getProperties()),
                    Matches.unitIsOwnedBy(battleState.getPlayer(side)))
                .build());

    final List<FiringGroup> out = new ArrayList<>();
    if (battleState.getBattleSite().isWater()) {
      out.addAll(transportsAgainstSubmarines(canFire, enemyCombatants, battleState.isReaction()));
      final List<FiringGroup> patrolGroups =
          groupsWithAirPatrols(canFire, enemyCombatants, battleState.isReaction());
      if (!patrolGroups.isEmpty()) {
        out.addAll(patrolGroups);
        return withAirSuperiority(battleState, out);
      }
      canFire.removeIf(u -> u.getUnitAttachment().isHitsOnlySubsAndTransports());
    }
    out.addAll(groups(groupName, canFire, enemyCombatants));
    return withAirSuperiority(battleState, out);
  }

  /**
   * In the first round, units with air superiority fire on their own where they can hit enemy
   * aircraft, as these are their first casualties. The name puts them before the other units.
   */
  private List<FiringGroup> withAirSuperiority(
      final BattleState battleState, final List<FiringGroup> groups) {
    if (type != Type.NORMAL || battleState.getStatus().getRound() != 1) {
      return groups;
    }
    final List<FiringGroup> first = new ArrayList<>();
    final List<FiringGroup> others = new ArrayList<>();
    for (final FiringGroup group : groups) {
      final List<Unit> fighters =
          CollectionUtils.getMatches(
              group.getFiringUnits(), u -> u.getUnitAttachment().isAirSuperiority());
      if (fighters.isEmpty() || group.getTargetUnits().stream().noneMatch(Matches.unitIsAir())) {
        others.add(group);
        continue;
      }
      final String name = group.getGroupName();
      first.addAll(
          FiringGroup.groupBySuicideOnHit(
              AIR_SUPERIORITY
                  + (name.startsWith(groupName) ? name.substring(groupName.length()) : " " + name),
              fighters,
              group.getTargetUnits()));
      final List<Unit> rest = new ArrayList<>(group.getFiringUnits());
      rest.removeAll(fighters);
      if (!rest.isEmpty()) {
        others.addAll(FiringGroup.groupBySuicideOnHit(name, rest, group.getTargetUnits()));
      }
    }
    first.addAll(others);
    return first;
  }

  /**
   * The defending naval transports that only defend against attacking submarines, thanks to a
   * technology (defenseAgainstSubmarines), taken out of {@code canFire}. They do not defend when
   * the submarines were engaged while moving.
   */
  private List<FiringGroup> transportsAgainstSubmarines(
      final Collection<Unit> canFire, final Collection<Unit> enemies, final boolean reaction) {
    final List<Unit> submarines = CollectionUtils.getMatches(enemies, AirPatrol::isSubmarine);
    if (side != DEFENSE || type != Type.NORMAL || submarines.isEmpty()) {
      return List.of();
    }
    final List<Unit> transports =
        CollectionUtils.getMatches(
            canFire,
            u ->
                u.getUnitAttachment().getDefense(u.getOwner()) == 0
                    && AirPatrol.defenseAgainstSubmarines(u) > 0
                    && Matches.unitIsSeaTransport().test(u));
    canFire.removeAll(transports);
    return reaction ? List.of() : groups(groupName + " transports", transports, submarines);
  }

  /**
   * The firing groups at sea when some units cannot hit every enemy, else none: with attacking
   * aircraft on Maritime Air Patrol ({@link AirPatrol}) only they, and as many destroyers paired
   * with them, hit defending submarines; seaplanes hit only submarines and naval transports. The
   * units that hit fewest enemies fire first.
   */
  private List<FiringGroup> groupsWithAirPatrols(
      final Collection<Unit> canFire, final Collection<Unit> enemies, final boolean reaction) {
    final List<Unit> submarines = CollectionUtils.getMatches(enemies, AirPatrol::isSubmarine);
    final List<Unit> seaplanes =
        CollectionUtils.getMatches(
            canFire, u -> u.getUnitAttachment().isHitsOnlySubsAndTransports());
    final List<Unit> patrols =
        // submarines that engage a move can be hit by all of it
        side == OFFENSE && !submarines.isEmpty() && !reaction
            ? CollectionUtils.getMatches(canFire, AirPatrol::isOnPatrol)
            : List.of();
    // destroyers paired with the aircraft that engage moving submarines
    final List<Unit> destroyers =
        side == DEFENSE
                && reaction
                && enemies.stream().anyMatch(u -> u.getUnitAttachment().isHuntedByAircraftOnly())
            ? CollectionUtils.getMatches(canFire, Matches.unitIsDestroyer())
            : List.of();
    if (seaplanes.isEmpty() && patrols.isEmpty() && destroyers.isEmpty()) {
      return List.of();
    }
    final List<Unit> transports =
        CollectionUtils.getMatches(
            enemies,
            Matches.unitIsSeaTransport().and(u -> !u.getUnitAttachment().isSurfaceWarship()));
    final List<Unit> seaplaneTargets = new ArrayList<>(submarines);
    // naval transports are the last casualties
    if (submarines.size() + transports.size() == enemies.size()) {
      seaplaneTargets.addAll(transports);
    }
    final List<FiringGroup> out = new ArrayList<>();
    final List<Unit> others = new ArrayList<>(canFire);
    others.removeAll(seaplanes);
    if (patrols.isEmpty()) {
      others.removeAll(destroyers);
      out.addAll(
          groups(
              groupName + " destroyers with patrols",
              destroyers,
              CollectionUtils.getMatches(
                  enemies, u -> !u.getUnitAttachment().isHuntedByAircraftOnly())));
      out.addAll(groups(groupName + " seaplanes", seaplanes, seaplaneTargets));
      out.addAll(groups(groupName, others, enemies));
      return out;
    }
    final List<Unit> paired =
        others.stream()
            .filter(Matches.unitIsDestroyer())
            .limit(patrols.size())
            .collect(Collectors.toList());
    others.removeAll(patrols);
    others.removeAll(paired);
    out.addAll(
        groups(groupName, others, CollectionUtils.getMatches(enemies, u -> !isSubmarine(u))));
    out.addAll(
        groups(
            groupName + " seaplanes",
            CollectionUtils.getMatches(seaplanes, u -> !AirPatrol.isOnPatrol(u)),
            CollectionUtils.getMatches(seaplaneTargets, u -> !isSubmarine(u))));
    out.addAll(
        groups(
            groupName + " destroyers with patrols",
            paired,
            CollectionUtils.getMatches(
                enemies, u -> !u.getUnitAttachment().isHuntedByAircraftOnly())));
    out.addAll(
        groups(
            groupName + " seaplanes on patrol",
            CollectionUtils.getMatches(seaplanes, AirPatrol::isOnPatrol),
            seaplaneTargets));
    out.addAll(
        groups(
            groupName + " on patrol",
            CollectionUtils.getMatches(patrols, u -> !seaplanes.contains(u)),
            enemies));
    return out;
  }

  private static boolean isSubmarine(final Unit unit) {
    return AirPatrol.isSubmarine(unit);
  }

  private List<FiringGroup> groups(
      final String groupName, final Collection<Unit> canFire, final Collection<Unit> enemyUnits) {
    final List<FiringGroup> firingGroups = new ArrayList<>();
    if (canFire.isEmpty() || enemyUnits.isEmpty()) {
      return firingGroups;
    }
    final List<TargetGroup> targetGroups = TargetGroup.newTargetGroups(canFire, enemyUnits);
    if (targetGroups.size() == 1) {
      firingGroups.addAll(buildFiringGroups(groupName, canFire, enemyUnits, targetGroups.get(0)));
    } else {
      // General firing groups don't have individual names so find commonly used groups and
      // give them unique names
      final List<TargetGroup> airVsSubGroups =
          CollectionUtils.getMatches(targetGroups, filterAirVsSubTargetGroups(enemyUnits));
      generateNamedGroups(AIR_FIRE_NON_SUBS, firingGroups, airVsSubGroups, canFire, enemyUnits);
      targetGroups.removeAll(airVsSubGroups);
      generateNamedGroups(groupName, firingGroups, targetGroups, canFire, enemyUnits);
    }
    return firingGroups;
  }

  private Collection<Unit> getCombatParticipants(
      BattleState battleState,
      BattleState.Side side,
      Collection<Unit> units,
      Collection<Unit> enemyUnits) {
    // Filter participants (same as is done in MustFightBattle.removeNonCombatants()), so that we
    // don't end up generating combat step names for units that will be excluded.
    return CollectionUtils.getMatches(
        units,
        Matches.unitCanParticipateInCombat(
            side == OFFENSE,
            battleState.getPlayer(side),
            battleState.getBattleSite(),
            1,
            enemyUnits));
  }

  private Predicate<Unit> getFiringUnitPredicate(final BattleState battleState) {
    final Predicate<Unit> predicate =
        (side == OFFENSE)
            ? Matches.unitIsFirstStrike(battleState.getStatus().getRound())
            : Matches.unitIsFirstStrikeOnDefense(
                battleState.getGameData().getProperties(), battleState.getStatus().getRound());
    return type == Type.NORMAL ? predicate.negate() : predicate;
  }

  private List<FiringGroup> buildFiringGroups(
      final String name,
      final Collection<Unit> canFire,
      final Collection<Unit> enemyUnits,
      final TargetGroup targetGroup) {
    final Collection<Unit> firingUnits = targetGroup.getFiringUnits(canFire);
    final Collection<Unit> targetUnits = targetGroup.getTargetUnits(enemyUnits);
    return FiringGroup.groupBySuicideOnHit(name, firingUnits, targetUnits);
  }

  private Predicate<TargetGroup> filterAirVsSubTargetGroups(final Collection<Unit> enemyUnits) {
    return (targetGroup) -> {
      final boolean allAir =
          targetGroup.getFiringUnitTypes().stream().allMatch(Matches.unitTypeIsAir());
      if (!allAir) {
        return false;
      }

      // check to see if any possible targeted sea unit type has "canNotBeTargetedByAll"
      // if that unit is not a target of this group, then this is most likely air vs subs
      final List<UnitType> canNotBeTargetedUnitTypes =
          enemyUnits.stream()
              .filter(Matches.unitCanNotBeTargetedByAll())
              .map(Unit::getType)
              .filter(Matches.unitTypeIsSea())
              .collect(Collectors.toList());
      final List<UnitType> targetTypes = new ArrayList<>(targetGroup.getTargetUnitTypes());
      targetTypes.retainAll(canNotBeTargetedUnitTypes);

      return targetTypes.isEmpty();
    };
  }

  private void generateNamedGroups(
      final String name,
      final Collection<FiringGroup> firingGroups,
      final Collection<TargetGroup> targetGroups,
      final Collection<Unit> canFire,
      final Collection<Unit> enemyUnits) {
    if (targetGroups.size() == 1) {
      firingGroups.addAll(
          buildFiringGroups(name, canFire, enemyUnits, CollectionUtils.getAny(targetGroups)));
    } else {
      // use the first unitType name of each TargetGroup as a suffix for the FiringGroup name
      for (final TargetGroup targetGroup : targetGroups) {
        // Sort units first, before getting the unit type to use for the name, so that we choose
        // the same name regardless of the order of units provided.
        List<Unit> firingUnits = targetGroup.getFiringUnits(canFire);
        firingUnits.sort(Comparator.comparing(u -> u.getType().getName()));
        UnitType type = CollectionUtils.getAny(firingUnits).getType();
        firingGroups.addAll(
            buildFiringGroups(name + " " + type.getName(), canFire, enemyUnits, targetGroup));
      }
    }
  }
}
