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
import games.strategy.triplea.delegate.BuildStages;
import games.strategy.triplea.delegate.LendLease;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.NationFall;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The surrounded capital of a nation that surrendered this turn ({@link NationFall}) for the AI: at
 * the start of non-combat movement, its land units beside it that have no movement left but into it
 * go there, all but one from each land zone.
 */
@UtilityClass
public final class ProFall {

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
