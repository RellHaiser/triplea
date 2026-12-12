package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.data.RecruitmentOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * The AI's choice for a successful recruitment roll (e.g. Global War 1936 rule 12.7): units if it
 * may place any, all in the land zone most threatened (the most enemy land units beside it; then
 * the highest IPP value, then by name), the option with the most units when that zone is threatened
 * and otherwise the first; without units, the repair of its most damaged facility, or else the
 * advance of a ship.
 */
@UtilityClass
public final class ProRecruitment {

  public static @Nullable RecruitmentOption choose(
      final GameState data, final GamePlayer nation, final List<RecruitmentOption> options) {
    final List<RecruitmentOption> units =
        options.stream().filter(o -> o.getKind() == RecruitmentOption.Kind.UNITS).toList();
    if (!units.isEmpty()) {
      final Territory zone =
          units.get(0).getZones().stream()
              .min(
                  Comparator.comparingInt((Territory t) -> -threat(data, nation, t))
                      .thenComparingInt(t -> -TerritoryAttachment.getProduction(t))
                      .thenComparing(Territory::getName))
              .orElseThrow();
      final RecruitmentOption option =
          threat(data, nation, zone) > 0
              ? units.stream()
                  .max(Comparator.comparingInt(RecruitmentOption::getCount))
                  .orElseThrow()
              : units.get(0);
      final List<Territory> where = new ArrayList<>();
      for (int i = 0; i < option.getCount(); i++) {
        where.add(zone);
      }
      return option.placing(where);
    }
    final Optional<RecruitmentOption> repair =
        options.stream()
            .filter(o -> o.getKind() == RecruitmentOption.Kind.REPAIR)
            .max(Comparator.comparingInt(o -> Objects.requireNonNull(o.getUnit()).getUnitDamage()));
    if (repair.isPresent()) {
      return repair.get();
    }
    return options.isEmpty() ? null : options.get(0);
  }

  /** How many enemy land units are in the land zones beside {@code zone}. */
  static int threat(final GameState data, final GamePlayer nation, final Territory zone) {
    int count = 0;
    for (final Territory next : data.getMap().getNeighbors(zone, Matches.territoryIsLand())) {
      for (final Unit u : next.getUnits()) {
        if (Matches.unitIsLand().and(Matches.unitIsNotInfrastructure()).test(u)
            && nation.isAtWar(u.getOwner())) {
          count++;
        }
      }
    }
    return count;
  }
}
