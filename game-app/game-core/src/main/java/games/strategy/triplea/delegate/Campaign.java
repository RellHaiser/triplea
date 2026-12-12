package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * A Minor Power's campaign against a Major Power (e.g. Global War 1936 rule 14.2, the Italian
 * Campaign in Abyssinia), on with the property "Campaigns". The nation is a player with
 * PlayerAttachment campaignAgainst.
 *
 * <ul>
 *   <li>The two begin at war. The nation attacks only where its RulesAttachment
 *       movementRestrictionTerritories allow (property "Movement By Territory Restricted"):
 *       "Abyssinia may only attack Italy in Eritrea".
 *   <li>The victory ({@link #afterCombat}): at the end of any Combat Phase, the nation wins when it
 *       possesses all its campaignWinZones, campaignAgainst when it possesses all the
 *       campaignLossZones; the first victory is recorded in campaignWinner. The nation's Alignment
 *       after a victory is data/rules/war.toml's (alignsWith "atWar:wonCampaign").
 *   <li>After the victory, campaignAgainst and the campaignPeaceAttacksBy players "may continue to
 *       attack each other in Abyssinia and Eritrea without a declaration of war for the rest of the
 *       game" ({@link #peaceTargets}): as the Monroe Doctrine's attacks, at the end of combat
 *       movement (the user's reading; {@link games.strategy.triplea.delegate.battle.PeaceAttacks}).
 * </ul>
 */
@UtilityClass
public final class Campaign {

  /** Whose units a player may attack at peace, and where. */
  public record Targets(GamePlayer nation, List<GamePlayer> players, List<Territory> zones) {}

  public static boolean inUse(final GameState data) {
    return Properties.getCampaigns(data.getProperties());
  }

  private static @Nullable PlayerAttachment attachment(final @Nullable GamePlayer player) {
    return player == null || player.isNull() ? null : PlayerAttachment.get(player);
  }

  /** Whether {@code nation} is in a campaign. */
  public static boolean isCampaigner(final @Nullable GamePlayer nation) {
    final PlayerAttachment pa = attachment(nation);
    return pa != null && pa.getCampaignAgainst() != null;
  }

  /** The Major Power {@code nation} fights its campaign against. */
  public static Optional<GamePlayer> against(final GameState data, final GamePlayer nation) {
    final PlayerAttachment pa = attachment(nation);
    return pa == null || pa.getCampaignAgainst() == null
        ? Optional.empty()
        : Optional.ofNullable(data.getPlayerList().getPlayerId(pa.getCampaignAgainst()));
  }

  /** Who won {@code nation}'s campaign, if anybody has. */
  public static Optional<GamePlayer> winner(final GameState data, final GamePlayer nation) {
    final PlayerAttachment pa = attachment(nation);
    return pa == null || pa.getCampaignWinner() == null
        ? Optional.empty()
        : Optional.ofNullable(data.getPlayerList().getPlayerId(pa.getCampaignWinner()));
  }

  /** Whether {@code nation} has won its campaign. */
  public static boolean won(final GameState data, final GamePlayer nation) {
    return winner(data, nation).filter(nation::equals).isPresent();
  }

  private static List<Territory> territories(final GameState data, final List<String> names) {
    return names.stream()
        .map(n -> data.getMap().getTerritoryOrNull(n))
        .filter(Objects::nonNull)
        .toList();
  }

  private static boolean possessesAll(final List<Territory> zones, final GamePlayer player) {
    return !zones.isEmpty() && zones.stream().allMatch(t -> t.isOwnedBy(player));
  }

  /** At the end of a Combat Phase: the first side to possess its zones wins the campaign. */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    if (!inUse(data)) {
      return;
    }
    for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = attachment(nation);
      if (pa == null
          || pa.getCampaignWinner() != null
          || MinorAlignments.incorporated(data, nation)) {
        continue;
      }
      final GamePlayer enemy = against(data, nation).orElse(null);
      if (enemy == null) {
        continue;
      }
      final GamePlayer winner;
      final List<String> zones;
      if (possessesAll(territories(data, pa.getCampaignWinZones()), nation)) {
        winner = nation;
        zones = pa.getCampaignWinZones();
      } else if (possessesAll(territories(data, pa.getCampaignLossZones()), enemy)) {
        winner = enemy;
        zones = pa.getCampaignLossZones();
      } else {
        continue;
      }
      bridge
          .getHistoryWriter()
          .startEvent(
              String.format(
                  "%s possesses %s: it wins the campaign of %s against %s",
                  winner.getName(), String.join(", ", zones), nation.getName(), enemy.getName()));
      bridge.addChange(
          ChangeFactory.attachmentPropertyChange(pa, winner.getName(), "campaignWinner"));
    }
  }

  /**
   * Whose units {@code player} may attack at peace after a campaign has been won, and where:
   * campaignAgainst those of the campaignPeaceAttacksBy players, and they those of campaignAgainst,
   * in the campaignPeaceAttacksIn land zones.
   */
  public static List<Targets> peaceTargets(final GameState data, final GamePlayer player) {
    if (!inUse(data)) {
      return List.of();
    }
    final List<Targets> out = new ArrayList<>();
    for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = attachment(nation);
      if (pa == null || pa.getCampaignWinner() == null) {
        continue;
      }
      final GamePlayer enemy = against(data, nation).orElse(null);
      if (enemy == null) {
        continue;
      }
      final List<Territory> zones = territories(data, pa.getCampaignPeaceAttacksIn());
      final List<GamePlayer> by =
          pa.getCampaignPeaceAttacksBy().stream()
              .map(n -> data.getPlayerList().getPlayerId(n))
              .filter(Objects::nonNull)
              .toList();
      if (zones.isEmpty() || by.isEmpty()) {
        continue;
      }
      if (player.equals(enemy)) {
        out.add(new Targets(nation, by, zones));
      } else if (by.contains(player)) {
        out.add(new Targets(nation, List.of(enemy), zones));
      }
    }
    return out;
  }
}
