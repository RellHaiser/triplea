package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Evolution;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.SurpriseAttack;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * The AI's land zone choices in civil wars (e.g. Global War 1936 rules 4.10, 15.1): volunteers go
 * to its capital; it creates the Condor Legion from the land zone with the most of its units of
 * that kind, sends it where the side it joins is most threatened (the most enemy land units beside
 * it), and recalls it to its capital as soon as it may. When a nation surrenders, ships go in port
 * or where no enemy is beside them, and units leave for where they are the most use.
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
      // rule 10.10.3: back to the original location, unless it is more threatened
      case CAPITAL_BACK ->
          ProRecruitment.threat(data, player, options.get(0))
                  <= ProRecruitment.threat(data, player, options.get(1))
              ? options.get(0)
              : options.get(1);
      // rule 4.11.2: in port, safe from an attack by anyone but the successor
      case PUPPET_FLEET ->
          options.stream().filter(t -> !t.isWater()).findFirst().orElse(options.get(0));
      // in port at home, or else away from enemy ships, rather at home than far away
      case ACQUIRED_SHIP ->
          options.stream()
              .min(
                  Comparator.comparing(Territory::isWater)
                      .thenComparingInt(t -> enemyShipsNear(data, player, t))
                      .thenComparing(t -> t.equals(options.get(0)))
                      .thenComparing(Territory::getName))
              .orElseThrow();
      case SURPRISE_ATTACK -> SurpriseAttack.aiZone(data, player, options);
      // rule 15.1: see ProDak
      case DAK, DAK_RECALL -> ProDak.chooseZone(player, options);
      // the AI's combat moves are not planned around a landing with it
      case SURPRISE_LANDING -> null;
      // its own land zones, then its friends', then transports; the most threatened first
      case EVACUATION ->
          options.stream()
              .min(
                  Comparator.comparing(Territory::isWater)
                      .thenComparing(t -> !t.isOwnedBy(player))
                      .thenComparingInt(t -> -ProRecruitment.threat(data, player, t))
                      .thenComparing(Territory::getName))
              .orElseThrow();
    };
  }

  private static int enemyShipsNear(
      final GameState data, final GamePlayer player, final Territory sea) {
    return data.getMap().getNeighbors(sea, 2).stream()
            .filter(Territory::isWater)
            .mapToInt(t -> enemyShips(player, t))
            .sum()
        + enemyShips(player, sea);
  }

  private static int enemyShips(final GamePlayer player, final Territory t) {
    return t.getUnitCollection().countMatches(Matches.enemyUnit(player).and(Matches.unitIsSea()));
  }

  private static Territory capitalOrFirst(
      final GameState data, final GamePlayer player, final List<Territory> options) {
    return TerritoryAttachment.getAllCurrentlyOwnedCapitals(player, data.getMap()).stream()
        .filter(options::contains)
        .findFirst()
        .orElse(options.get(0));
  }
}
