package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Slow Mobilization (rule 15.6), a special ability of kind "slowMobilization" ({@link Abilities}):
 * "French land units cannot attack into German or Italian Home Country until it has been at war for
 * one Player Turn (i.e. it has started and ended the Player Turn at war). Exception: Border clashes
 * (refer to 10.5.2)."
 *
 * <p>Field "homeCountries": the nations whose Home Country is meant. At war means at war with any
 * nation (the user's reading, 2026-12-12). At the start of the nation's politics step it records
 * the round if it is at war ("name#atWarFrom=round"); at the start of its end-turn step, if it
 * still is, the limit ends for good ("name=mobilized"). A border clash is an attack on a nation it
 * is not at war with, so only attacks on nations it is at war with are limited.
 */
@UtilityClass
public final class SlowMobilization {

  public static final String KIND = "slowMobilization";

  private static final String MOBILIZED = "mobilized";

  private static boolean atWar(final GameState data, final GamePlayer p) {
    return data.getPlayerList().getPlayers().stream()
        .anyMatch(q -> !q.equals(p) && data.getRelationshipTracker().isAtWar(p, q));
  }

  /** The start of every step. */
  static void atStepStart(final IDelegateBridge bridge) {
    final GameState data = bridge.getData();
    final GameStep step = data.getSequence().getStep();
    if (step == null || step.getPlayerId() == null) {
      return;
    }
    final GamePlayer player = step.getPlayerId();
    final int round = data.getSequence().getRound();
    for (final Ability a : Abilities.of(player, KIND)) {
      if (mobilized(a)) {
        continue;
      }
      final String from = a.name() + "#atWarFrom";
      if (GameStep.isPoliticsStepName(step.getName())) {
        Abilities.record(bridge, player, from, atWar(data, player) ? String.valueOf(round) : null);
      } else if (GameStep.isEndTurnStepName(step.getName())
          && atWar(data, player)
          && Abilities.recorded(player, from).map(String.valueOf(round)::equals).orElse(false)) {
        Abilities.record(bridge, player, from, null);
        Abilities.record(bridge, player, a.name(), MOBILIZED);
        bridge
            .getHistoryWriter()
            .startEvent(
                player.getName()
                    + " has been at war for one Player Turn: its land units may now attack into "
                    + String.join(" or ", a.list("homeCountries"))
                    + " Home Country ("
                    + a.name()
                    + ")");
      }
    }
  }

  private static boolean mobilized(final Ability a) {
    return Abilities.recorded(a.nation(), a.name()).map(MOBILIZED::equals).orElse(false);
  }

  private static Optional<Ability> limiting(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || pa.getAbility().stream().noneMatch(e -> e.contains("kind=" + KIND))) {
      return Optional.empty();
    }
    return Abilities.of(player, KIND).stream().filter(a -> !mobilized(a)).findFirst();
  }

  /** Whether {@code unit} of {@code player} may not attack into {@code t} now. */
  public static boolean mayNotAttack(final GamePlayer player, final Unit unit, final Territory t) {
    return unit.isOwnedBy(player) && Matches.unitIsLand().test(unit) && closed(player, t);
  }

  /** Whether {@code player}'s land units may not attack into {@code t} now. */
  public static boolean closed(final GamePlayer player, final Territory t) {
    if (t.isWater()) {
      return false;
    }
    final Optional<Ability> limiting = limiting(player);
    if (limiting.isEmpty()) {
      return false;
    }
    final GameState data = player.getData();
    if (!data.getRelationshipTracker().isAtWar(player, t.getOwner())) {
      return false;
    }
    for (final String name : limiting.get().list("homeCountries")) {
      final GamePlayer nation = data.getPlayerList().getPlayerId(name);
      if (nation != null && PlayerAttachment.isHomeCountry(nation, t)) {
        return true;
      }
    }
    return false;
  }

  /** Why {@code player} may not make this combat move, or null. */
  public static @Nullable String moveError(
      final GamePlayer player, final Collection<Unit> units, final Route route) {
    final Optional<Ability> limiting = limiting(player);
    if (limiting.isEmpty() || route.numberOfSteps() == 0) {
      return null;
    }
    final List<Unit> land = units.stream().filter(Matches.unitIsLand()).toList();
    for (final Territory t : route.getSteps()) {
      if (land.stream().anyMatch(u -> mayNotAttack(player, u, t))) {
        return player.getName()
            + "'s land units may not attack into "
            + String.join(" or ", limiting.get().list("homeCountries"))
            + " Home Country until it has been at war for one Player Turn ("
            + limiting.get().name()
            + ")";
      }
    }
    return null;
  }
}
