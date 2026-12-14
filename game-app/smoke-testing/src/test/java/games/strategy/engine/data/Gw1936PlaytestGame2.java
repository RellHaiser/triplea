package games.strategy.engine.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Milestone 8 playtest game 2 ({@link Gw1936Playtests}); a class of its own for its own JVM. */
@EnabledIfEnvironmentVariable(named = "GW1936_PLAYTEST", matches = ".+")
class Gw1936PlaytestGame2 {
  @Test
  void play() throws Exception {
    Gw1936Playtests.play(2);
  }
}
