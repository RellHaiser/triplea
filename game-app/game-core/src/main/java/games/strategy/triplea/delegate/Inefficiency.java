package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import java.util.List;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * A nation whose gains wait for Full Production (e.g. Global War 1936 rule 15.3, the USSR's
 * Inefficiency): "Aligned/captured land zones do not increase Soviet income until USSR reaches its
 * Full Production income via income increase rolls or from an Enemy declaring war on USSR. Note
 * that income from Annexed land zones can be collected immediately."
 *
 * <p>An ability of kind "gainsAfterFullProduction" ({@link Abilities}). While the nation has an
 * income shortfall (it is below Full Production) and has never reached Full Production, the land
 * zones it possesses that it did not Originally possess and has not Annexed (PlayerAttachment
 * annexed) add nothing to its income. Once it is at Full Production at the end of a Player Turn of
 * its, that is recorded and its gains count for the rest of the game.
 */
@UtilityClass
public final class Inefficiency {
  static final String KIND = "gainsAfterFullProduction";

  private static Optional<Ability> ability(final GamePlayer nation) {
    return Abilities.of(nation, KIND).stream().findFirst();
  }

  /** Whether {@code nation}'s gains still wait. */
  public static boolean applies(final GamePlayer nation) {
    return ability(nation)
        .filter(a -> Abilities.recorded(nation, a.name()).isEmpty())
        .filter(a -> PlayerAttachment.getIncomeShortfall(nation) > 0)
        .isPresent();
  }

  /** The land zones {@code nation} possesses that its income does not count yet. */
  public static List<Territory> uncountedZones(final GameState data, final GamePlayer nation) {
    if (!applies(nation)) {
      return List.of();
    }
    final List<String> annexed = PlayerAttachment.get(nation).getAnnexed();
    return data.getMap().getTerritoriesOwnedBy(nation).stream()
        .filter(t -> !t.isWater())
        .filter(t -> OriginalOwnerTracker.getOriginalOwner(t).filter(nation::equals).isEmpty())
        .filter(t -> !annexed.contains(t.getName()))
        .toList();
  }

  /** What the land zones of {@link #uncountedZones} produce. */
  public static int uncounted(final GameState data, final GamePlayer nation) {
    final List<Territory> zones = uncountedZones(data, nation);
    return zones.isEmpty() ? 0 : AbstractEndTurnDelegate.getProduction(zones, data);
  }

  /**
   * {@code production}, what all of {@code nation}'s land zones produce, less {@link #uncounted}.
   */
  public static int counted(final GameState data, final GamePlayer nation, final int production) {
    return Math.max(0, production - uncounted(data, nation));
  }

  /** {@code nation} collects income: once it is at Full Production, its gains count for good. */
  public static void atIncome(final IDelegateBridge bridge, final GamePlayer nation) {
    ability(nation)
        .filter(a -> Abilities.recorded(nation, a.name()).isEmpty())
        .filter(a -> PlayerAttachment.getIncomeShortfall(nation) == 0)
        .ifPresent(
            a -> {
              Abilities.record(bridge, nation, a.name(), "over");
              bridge
                  .getHistoryWriter()
                  .startEvent(
                      nation.getName()
                          + " is at Full Production: from now on all the land zones it possesses"
                          + " count toward its income ("
                          + a.name()
                          + ")");
            });
  }
}
