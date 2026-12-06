package games.strategy.triplea.ai.pro.data;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.triplea.Properties;
import games.strategy.triplea.ai.pro.util.ProMatches;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.ShipyardProduction;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.triplea.java.collections.CollectionUtils;

/** The result of an AI purchase analysis for a single territory. */
@Getter
@ToString
public class ProPurchaseTerritory {

  private final Territory territory;
  @Setter private int unitProduction;
  private final List<ProPlaceTerritory> canPlaceTerritories;

  /**
   * When naval units are placed at shipyards ({@link ShipyardProduction}): the naval units this
   * territory's shipyards may place, apart from {@link #unitProduction}, which is then for land
   * units and aircraft only. Otherwise -1: one count for all.
   */
  private int seaProduction = -1;

  /** The slots of the shipyards facing each sea zone (a shipyard facing several counts in each). */
  private Map<Territory, Integer> seaSlots = Map.of();

  public ProPurchaseTerritory(
      final Territory territory,
      final GameData data,
      final GamePlayer player,
      final int unitProduction) {
    this(territory, data, player, unitProduction, false);
  }

  /**
   * Create data structure for tracking unit purchase and list of place territories.
   *
   * @param territory - production territory
   * @param data - current game data
   * @param player - AI player who is purchasing
   * @param unitProduction - max unit production for territory
   * @param isBid - true when bid phase, false when normal purchase phase
   */
  public ProPurchaseTerritory(
      final Territory territory,
      final GameData data,
      final GamePlayer player,
      final int unitProduction,
      final boolean isBid) {
    this.territory = territory;
    this.unitProduction = unitProduction;
    canPlaceTerritories = new ArrayList<>();
    canPlaceTerritories.add(new ProPlaceTerritory(territory));
    if (!isBid
        && !ShipyardProduction.inUse(data)
        && ProMatches.territoryHasFactoryAndIsOwnedLand(player)
            .and(ProMatches.territoryIsNotConqueredUnlessPlacementCapturedAllowed(player))
            .test(territory)) {
      addAdjacentSeaZones(data, player);
    }
  }

  /** Adds the adjacent sea zones that enemy ships don't block {@code player} from placing in. */
  public final void addAdjacentSeaZones(final GameState data, final GamePlayer player) {
    for (final Territory t : data.getMap().getNeighbors(territory, Matches.territoryIsWater())) {
      final ProPlaceTerritory seaZone = new ProPlaceTerritory(t);
      if (!canPlaceTerritories.contains(seaZone)
          && (Properties.getWW2V2(data.getProperties())
              || Properties.getUnitPlacementInEnemySeas(data.getProperties())
              || !t.anyUnitsMatch(Matches.enemyUnit(player)))) {
        canPlaceTerritories.add(seaZone);
      }
    }
  }

  /**
   * Naval units are placed in the sea zones this territory's shipyards face, up to their slots. Not
   * for bids.
   */
  public void setShipyards(
      final GameState data, final GamePlayer player, final ShipyardProduction.Slots slots) {
    seaProduction = slots.total();
    seaSlots = slots.bySea();
    for (final Territory t : slots.bySea().keySet()) {
      final ProPlaceTerritory seaZone = new ProPlaceTerritory(t);
      if (!canPlaceTerritories.contains(seaZone)
          && (Properties.getUnitPlacementInEnemySeas(data.getProperties())
              || !t.anyUnitsMatch(Matches.enemyUnit(player)))) {
        canPlaceTerritories.add(seaZone);
      }
    }
  }

  /** Whether naval units have their own count here ({@link #setShipyards}). */
  public boolean hasSeparateSeaProduction() {
    return seaProduction >= 0;
  }

  /**
   * The units still to be placed here: all, or, when naval units have their own count, land units
   * and aircraft.
   */
  public int getRemainingUnitProduction() {
    int remainingUnitProduction = unitProduction;
    for (final ProPlaceTerritory ppt : canPlaceTerritories) {
      if (hasSeparateSeaProduction() && ppt.getTerritory().isWater()) {
        continue;
      }
      remainingUnitProduction -=
          CollectionUtils.countMatches(ppt.getPlaceUnits(), Matches.unitIsNotConstruction());
    }
    return remainingUnitProduction;
  }

  /** The units still to be placed from here in {@code placeTerritory}. */
  public int getRemainingUnitProduction(final Territory placeTerritory) {
    if (!hasSeparateSeaProduction() || !placeTerritory.isWater()) {
      return getRemainingUnitProduction();
    }
    int remaining = seaProduction;
    int here = seaSlots.getOrDefault(placeTerritory, 0);
    for (final ProPlaceTerritory ppt : canPlaceTerritories) {
      if (ppt.getTerritory().isWater()) {
        final int placed =
            CollectionUtils.countMatches(ppt.getPlaceUnits(), Matches.unitIsNotConstruction());
        remaining -= placed;
        if (ppt.getTerritory().equals(placeTerritory)) {
          here -= placed;
        }
      }
    }
    return Math.min(remaining, here);
  }
}
