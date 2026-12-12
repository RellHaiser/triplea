package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Evolution;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * The AI's land zone choices in civil wars (e.g. Global War 1936 rules 4.10, 15.1): volunteers go
 * to its capital; it creates the Condor Legion from the land zone with the most of its units of
 * that kind, sends it where the side it joins is most threatened (the most enemy land units beside
 * it), and recalls it to its capital as soon as it may.
 */
@UtilityClass
public final class ProCivilWar {

  public static @Nullable Territory choose(
      final GameState data,
      final GamePlayer player,
      final CivilWarChoice choice,
      final List<Territory> options) {
    if (options.isEmpty()) {
      return null;
    }
    return switch (choice) {
      case VOLUNTEERS, CONDOR_LEGION_RECALL -> capitalOrFirst(data, player, options);
      case CONDOR_LEGION ->
          options.stream()
              .max(
                  Comparator.comparingInt(
                          (Territory t) ->
                              t.getUnitCollection()
                                  .countMatches(
                                      Matches.unitIsOwnedBy(player).and(Matches.unitIsAir())))
                      .thenComparing(Territory::getName, Comparator.reverseOrder()))
              .orElseThrow();
      case CONDOR_LEGION_TRANSFER ->
          options.stream()
              .min(
                  Comparator.comparingInt(
                          (Territory t) -> -ProRecruitment.threat(data, t.getOwner(), t))
                      .thenComparing(Territory::getName))
              .orElseThrow();
      // rule 14.3.1: the least threatened, a city (for the larger factory), the most valuable
      case CAPITAL ->
          options.stream()
              .min(
                  Comparator.comparingInt((Territory t) -> ProRecruitment.threat(data, player, t))
                      .thenComparing(t -> Evolution.factory(data, player, t).isEmpty())
                      .thenComparing(
                          t ->
                              Evolution.factory(data, player, t)
                                  .map(type -> -type.getUnitAttachment().getCanProduceXUnits())
                                  .orElse(0))
                      .thenComparingInt(t -> -TerritoryAttachment.getProduction(t))
                      .thenComparing(Territory::getName))
              .orElseThrow();
    };
  }

  private static Territory capitalOrFirst(
      final GameState data, final GamePlayer player, final List<Territory> options) {
    return TerritoryAttachment.getAllCurrentlyOwnedCapitals(player, data.getMap()).stream()
        .filter(options::contains)
        .findFirst()
        .orElse(options.get(0));
  }
}
