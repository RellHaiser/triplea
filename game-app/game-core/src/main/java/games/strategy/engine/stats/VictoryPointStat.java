package games.strategy.engine.stats;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.triplea.delegate.VictoryPoints;
import games.strategy.triplea.ui.mapdata.MapData;

/** The victory points a nation scores now (e.g. Global War 1936 rules 3.1, 3.2). */
public class VictoryPointStat implements IStat {
  @Override
  public String getName() {
    return "VP";
  }

  @Override
  public double getValue(final GamePlayer player, final GameData data, final MapData mapData) {
    return VictoryPoints.of(data, player);
  }
}
