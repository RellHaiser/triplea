package games.strategy.engine.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Milestone 8 playtest game 1 ({@link Gw1936Playtests}); a class of its own for its own JVM. */
@EnabledIfEnvironmentVariable(named = "GW1936_PLAYTEST", matches = ".+")
class Gw1936PlaytestGame1 {
  @Test
  void play() throws Exception {
    Gw1936Playtests.play(1);
  }
}
