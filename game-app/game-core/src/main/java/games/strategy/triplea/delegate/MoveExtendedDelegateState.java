package games.strategy.triplea.delegate;

import games.strategy.engine.data.Territory;
import java.io.Serializable;
import java.util.Map;
import org.triplea.java.collections.IntegerMap;

class MoveExtendedDelegateState implements Serializable {
  private static final long serialVersionUID = 5352248885420819215L;

  Serializable superState;
  // add other variables here:
  boolean needToInitialize;
  boolean needToDoRockets;
  // the screening battles of a continuing move have been fought (Screening)
  boolean screened;
  IntegerMap<Territory> pusLost;
  // narrow crossings (NarrowCrossings): units across each this Player Turn in earlier phases, and
  // coastal artillery shots fired this Player Turn, by unit id (null in older saves)
  Map<String, Integer> narrowCrossingsUsed;
  Map<String, Integer> coastalShots;
}
