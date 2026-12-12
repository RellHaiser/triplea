package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.data.RecruitmentOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * The AI's choice of what a strategic objective places (e.g. Global War 1936 rule 3.3), and where.
 * A border defense that may face land goes to the land zone most threatened by enemy land units
 * beside it, if any is; otherwise a sea-only one (Coastal Artillery) goes to the land zone with the
 * most enemy ships beside it. Other facilities (factories, airbases) go to the land zone least
 * threatened, then with the highest IPP value; land units to the most threatened, then the highest
 * IPP value. Units that need land zones of their own take them in that order.
 */
@UtilityClass
public final class ProObjectivePlacement {

  public static @Nullable RecruitmentOption choose(
      final GameState data, final GamePlayer nation, final List<RecruitmentOption> options) {
    final List<RecruitmentOption> units =
        options.stream()
            .filter(o -> o.getKind() == RecruitmentOption.Kind.UNITS && o.getUnitType() != null)
            .filter(o -> !o.getZones().isEmpty())
            .toList();
    if (units.isEmpty()) {
      return null;
    }
    RecruitmentOption option = units.get(0);
    if (units.size() > 1) {
      final RecruitmentOption landFacing =
          units.stream()
              .filter(o -> isBorderDefense(o) && !seaOnly(o))
              .filter(
                  o ->
                      o.getZones().stream()
                          .anyMatch(t -> ProRecruitment.threat(data, nation, t) > 0))
              .findFirst()
              .orElse(null);
      final RecruitmentOption seaFacing =
          units.stream().filter(o -> isBorderDefense(o) && seaOnly(o)).findFirst().orElse(null);
      // otherwise the strongest unit (e.g. rule 3.3's Triumph of Capitalism)
      final RecruitmentOption strongest =
          units.stream()
              .filter(o -> !isBorderDefense(o))
              .max(
                  java.util.Comparator.comparingInt(
                      (RecruitmentOption o) ->
                          attachment(o).getAttack(nation) + attachment(o).getDefense(nation)))
              .orElse(units.get(0));
      option = landFacing != null ? landFacing : seaFacing != null ? seaFacing : strongest;
    }
    final List<Territory> ranked = rank(data, nation, option);
    final List<Territory> where = new ArrayList<>();
    for (int i = 0; i < option.getCount(); i++) {
      // each unit in a land zone of its own where there are enough; otherwise together
      where.add(option.getCount() <= ranked.size() ? ranked.get(i) : ranked.get(0));
    }
    return option.placing(where);
  }

  private static UnitAttachment attachment(final RecruitmentOption o) {
    return Objects.requireNonNull(o.getUnitType()).getUnitAttachment();
  }

  private static boolean isBorderDefense(final RecruitmentOption o) {
    return attachment(o).isBorderDefense();
  }

  private static boolean seaOnly(final RecruitmentOption o) {
    return attachment(o).isBorderDefenseSeaOnly();
  }

  /** The option's land zones, best first. */
  private static List<Territory> rank(
      final GameState data, final GamePlayer nation, final RecruitmentOption o) {
    final UnitType type = Objects.requireNonNull(o.getUnitType());
    final Comparator<Territory> byIpp =
        Comparator.comparingInt((Territory t) -> -TerritoryAttachment.getProduction(t))
            .thenComparing(Territory::getName);
    final Comparator<Territory> order;
    if (isBorderDefense(o) && seaOnly(o)) {
      order =
          Comparator.comparingInt((Territory t) -> -ships(data, nation, t)).thenComparing(byIpp);
    } else if (isBorderDefense(o) || !type.getUnitAttachment().isInfrastructure()) {
      order =
          Comparator.comparingInt((Territory t) -> -ProRecruitment.threat(data, nation, t))
              .thenComparing(byIpp);
    } else {
      order =
          Comparator.comparingInt((Territory t) -> ProRecruitment.threat(data, nation, t))
              .thenComparing(byIpp);
    }
    return o.getZones().stream().sorted(order).toList();
  }

  /** How many enemy ships are in the sea zones beside {@code zone}. */
  private static int ships(final GameState data, final GamePlayer nation, final Territory zone) {
    int count = 0;
    for (final Territory sea : data.getMap().getNeighbors(zone, Matches.territoryIsWater())) {
      for (final Unit u : sea.getUnits()) {
        if (Matches.unitIsSea().test(u) && nation.isAtWar(u.getOwner())) {
          count++;
        }
      }
    }
    return count;
  }
}
