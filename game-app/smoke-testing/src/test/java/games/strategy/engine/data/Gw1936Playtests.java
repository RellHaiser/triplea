package games.strategy.engine.data;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The milestone 8 playtests: all-AI games of GW1936 played to the end (the game end roll, or round
 * {@code GW1936_ROUNDS}, default 30), each writing its report ({@link Gw1936Playtest}) into the
 * folder {@code GW1936_PLAYTEST} as {@code game1.md}, {@code game2.md} and so on.
 *
 * <p>Each game is a test class of its own ({@link Gw1936PlaytestGame1} and the others), so Gradle
 * plays them at once in separate JVMs: the Pro AI keeps a static battle calculator, so two games
 * cannot share one. For example:
 *
 * <pre>
 * GW1936_XML=.../gw1936.xml GW1936_PLAYTEST=/some/folder \
 *   ./gradlew :smoke-testing:test --tests "*Gw1936PlaytestGame*"
 * </pre>
 */
final class Gw1936Playtests {
  private Gw1936Playtests() {}

  static void play(final int game) throws IOException {
    GameTestUtils.setUp();
    final String rounds = System.getenv("GW1936_ROUNDS");
    Gw1936SmokeTest.playAllAiGame(
        Path.of(System.getenv("GW1936_XML")),
        rounds == null || rounds.isBlank() ? 30 : Integer.parseInt(rounds),
        Path.of(System.getenv("GW1936_PLAYTEST"), "game" + game + ".md").toString());
  }
}
