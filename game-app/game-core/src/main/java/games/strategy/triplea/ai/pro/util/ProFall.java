package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.Constants;
import games.strategy.triplea.ai.pro.logging.ProLogger;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Blitzkrieg;
import games.strategy.triplea.delegate.BuildStages;
import games.strategy.triplea.delegate.LendLease;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.NationFall;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;

/**
 * A nation that falls ({@link NationFall}, e.g. Global War 1936's France, rule 4.11) for the AI.
 *
 * <ul>
 *   <li>It surrenders at the end of the Combat Phase in which its enemies take its capital, and its
 *       units on the board are removed: a capital taken so is not counter-attacked by that nation
 *       ({@link #fallsWith}), a Blitzkrieg ({@link Blitzkrieg}) whose second sequence can take it
 *       is worth keeping for it ({@link #reachable}), and while it is out of reach the way in to it
 *       is worth as much ({@link #waysIn}).
 *   <li>The surrounded capital of a nation that surrendered this turn: at the start of non-combat
 *       movement, its land units beside it that have no movement left but into it go there, all but
 *       one from each land zone.
 * </ul>
 */
@UtilityClass
public final class ProFall {

  /**
   * Whether {@code taker} taking {@code t} makes its owner fall at the end of this Combat Phase:
   * the owner has fall rules, has not fallen yet and is at war with {@code taker}, and {@code t} is
   * the last of its surrendersWithout land zones its enemies do not possess.
   */
  public static boolean fallsWith(final GamePlayer taker, final Territory t) {
    final GamePlayer owner = t.getOwner();
    if (t.isWater()
        || owner.isNull()
        || !NationFall.hasFallRules(owner)
        || NationFall.hasFallen(owner)
        || !taker.isAtWar(owner)) {
      return false;
    }
    final Set<Territory> capitals = PlayerAttachment.get(owner).getSurrendersWithout();
    return capitals.contains(t)
        && capitals.stream()
            .allMatch(c -> c.equals(t) || (!c.getOwner().isNull() && owner.isAtWar(c.getOwner())));
  }

  /** The targets of {@code player}'s war plans whose taking makes their owner fall. */
  public static Set<Territory> targets(final GameData data, final GamePlayer player) {
    return ProWarPlans.targets(data, player).stream()
        .filter(t -> fallsWith(player, t))
        .collect(Collectors.toSet());
  }

  /**
   * The nations {@code player} expects to fall this turn, whose units are then no threat after its
   * combat: in a Player Turn it uses Blitzkrieg, the owners of {@link #targets} it can reach in the
   * rest of the turn ({@link #reachable}; in the second sequence, from its land units next to the
   * target).
   */
  public static Set<GamePlayer> fallingThisTurn(final GameData data, final GamePlayer player) {
    if (!Blitzkrieg.usedThisTurn(data, player)) {
      return Set.of();
    }
    final boolean second = Blitzkrieg.isSecondSequence(data);
    final Set<GamePlayer> out = new HashSet<>();
    for (final Territory t : targets(data, player)) {
      if (second
          ? strength(data, player, t) >= ProAbilities.BLITZKRIEG_STRENGTH
          : reachable(data, player, t)) {
        out.add(t.getOwner());
      }
    }
    return out;
  }

  /**
   * Whether {@code player}'s land units can take {@code t} in the two sequences of a Blitzkrieg:
   * those next to it are clearly stronger than its defenders ({@link
   * ProAbilities#BLITZKRIEG_STRENGTH}), or those next to an enemy land zone beside it are clearly
   * stronger than the defenders of both.
   */
  public static boolean reachable(final GameData data, final GamePlayer player, final Territory t) {
    if (strength(data, player, t) >= ProAbilities.BLITZKRIEG_STRENGTH) {
      return true;
    }
    for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
      if (n.getOwner().isNull() || !player.isAtWar(n.getOwner())) {
        continue;
      }
      final List<Unit> attackers = attackersOf(data, player, n);
      if (!attackers.isEmpty()
          && ProBattleUtils.estimateStrengthDifference(n, attackers, defenders(player, n))
              >= ProAbilities.BLITZKRIEG_STRENGTH
          && ProBattleUtils.estimateStrengthDifference(t, attackers, defenders(player, t))
              >= ProAbilities.BLITZKRIEG_STRENGTH) {
        return true;
      }
    }
    return false;
  }

  /**
   * The way in to each of {@code player}'s {@link #targets} that none of its land zones borders,
   * mapped to the target: of the enemy land zones beside the target that border one of the
   * player's, the one its land units next to it can best attack ({@link #strength}; then the one
   * with the fewest defenders). Valued as the target, so that the player's army masses beside it
   * and takes it once it can hold it (milestone 8 step 6, tuning round 5: Picardy for Paris, when
   * France's army holds Alsace-Lorraine).
   */
  public static Map<Territory, Territory> waysIn(final GameData data, final GamePlayer player) {
    final Map<Territory, Territory> out = new HashMap<>();
    for (final Territory t : targets(data, player)) {
      final Set<Territory> beside = data.getMap().getNeighbors(t, Matches.territoryIsLand());
      if (beside.stream().anyMatch(n -> n.isOwnedBy(player))) {
        continue;
      }
      beside.stream()
          .filter(n -> !n.getOwner().isNull() && player.isAtWar(n.getOwner()))
          .filter(
              n ->
                  data.getMap().getNeighbors(n, Matches.territoryIsLand()).stream()
                      .anyMatch(m -> m.isOwnedBy(player)))
          .max(
              Comparator.<Territory>comparingDouble(n -> strength(data, player, n))
                  .thenComparing(n -> -defenders(player, n).size())
                  .thenComparing(Territory::getName, Comparator.reverseOrder()))
          .ifPresent(n -> out.put(n, t));
    }
    return out;
  }

  /** The estimate for {@code player}'s land units next to {@code t} attacking it (0: none). */
  static double strength(final GameData data, final GamePlayer player, final Territory t) {
    final List<Unit> attackers = attackersOf(data, player, t);
    return attackers.isEmpty()
        ? 0
        : ProBattleUtils.estimateStrengthDifference(t, attackers, defenders(player, t));
  }

  private static List<Unit> attackersOf(
      final GameData data, final GamePlayer player, final Territory t) {
    final Predicate<Unit> attacker =
        Matches.unitIsOwnedBy(player)
            .and(Matches.unitIsLand())
            .and(Matches.unitIsNotInfrastructure())
            .and(Matches.unitHasMovementLeft());
    final List<Unit> out = new ArrayList<>();
    for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
      out.addAll(n.getMatches(attacker));
    }
    return out;
  }

  private static List<Unit> defenders(final GamePlayer player, final Territory t) {
    return t.getMatches(Matches.enemyUnit(player).and(Matches.unitIsNotInfrastructure()));
  }

  /** Makes the moves; returns the units that may not move any further. */
  public static Set<Unit> enter(
      final GameData data, final GamePlayer player, final IMoveDelegate moveDel) {
    final Map<Territory, List<Unit>> entrants = new HashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      final List<Unit> units =
          t.getMatches(
              Matches.unitIsOwnedBy(player).and(u -> NationFall.onlyInto(data, u).isPresent()));
      if (!units.isEmpty()) {
        entrants.put(t, units);
      }
    }
    final Set<Unit> out = new HashSet<>();
    entrants.forEach(
        (from, units) -> {
          out.addAll(units);
          final Territory to = NationFall.onlyInto(data, units.get(0)).orElseThrow();
          final boolean others =
              from.anyUnitsMatch(
                  Matches.unitIsOwnedBy(player)
                      .and(Matches.unitIsLand())
                      .and(Matches.unitIsNotInfrastructure())
                      .and(u -> !units.contains(u)));
          final List<Unit> go = others ? units : units.subList(1, units.size());
          if (from.equals(to) || go.isEmpty()) {
            return;
          }
          final Optional<String> error =
              moveDel.performMove(new MoveDescription(List.copyOf(go), new Route(from, to)));
          error.ifPresentOrElse(
              e -> ProLogger.warn("Could not move " + go + " into " + to + ": " + e),
              () -> ProLogger.info("Moved " + go + " into " + to + ", which surrendered"));
        });
    return out;
  }

  /**
   * Whether the controller of {@code nation} takes its income: unless the nation can pay for the
   * next stage of a ship on its build queue with what it has now.
   */
  public static boolean takesIncome(final GameState data, final GamePlayer nation) {
    final int pus = nation.getResources().getQuantity(Constants.PUS);
    return nation.getUnitCollection().stream()
        .filter(BuildStages.unitIsUnderConstruction())
        .mapToInt(u -> LendLease.stageCost(data, u.getType()))
        .noneMatch(cost -> cost > 0 && cost <= pus);
  }
}
