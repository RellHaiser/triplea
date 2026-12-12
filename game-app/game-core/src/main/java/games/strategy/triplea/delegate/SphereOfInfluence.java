package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RelationshipTypeAttachment;
import games.strategy.triplea.attachments.TriggerAttachment;
import java.util.ArrayList;
import java.util.List;

/**
 * A player's sphere of influence (e.g. Global War 1936 rule 4.8 and the USSR's income increases):
 * PlayerAttachment sphereOfInfluence lists its land zones, and sphereIncomeIncrease
 * "dice:Player:Player..." gives the player an income increase each time one of those players, not
 * at war with it, comes to possess one of them by capture or Alignment, except
 *
 * <ul>
 *   <li>when the nation Aligns because the player attacked it or declared war on it;
 *   <li>once a treaty with sphereExempt "Player:Original owner" has been signed, the player's
 *       captures of zones that the original owner Originally possessed.
 * </ul>
 *
 * The zones counted are recorded in sphereZonesTaken while they stay in such hands; checked at the
 * same times as other income increases caused by other nations (rule 5.2).
 */
public final class SphereOfInfluence {
  private SphereOfInfluence() {}

  /** Whether {@code t} is in {@code player}'s sphere of influence. */
  public static boolean contains(final GamePlayer player, final Territory t) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.getSphereOfInfluence().contains(t.getName());
  }

  private static List<GamePlayer> takers(final GameState data, final String increase) {
    final String[] parts = increase.split(":");
    final List<GamePlayer> out = new ArrayList<>();
    for (int i = 1; i < parts.length; i++) {
      final GamePlayer p = data.getPlayerList().getPlayerId(parts[i]);
      if (p != null) {
        out.add(p);
      }
    }
    return out;
  }

  /** The income increases for zones of a sphere of influence taken since the last check. */
  public static void update(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    for (final GamePlayer player : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = PlayerAttachment.get(player);
      if (pa == null
          || pa.getSphereOfInfluence().isEmpty()
          || pa.getSphereIncomeIncrease() == null) {
        continue;
      }
      final String increase = pa.getSphereIncomeIncrease();
      final List<GamePlayer> takers = takers(data, increase);
      final List<String> taken = new ArrayList<>(pa.getSphereZonesTaken());
      final List<Territory> gains = new ArrayList<>();
      for (final String name : pa.getSphereOfInfluence()) {
        final Territory t = data.getMap().getTerritoryOrNull(name);
        if (t == null) {
          continue;
        }
        final boolean held = takers.contains(t.getOwner());
        if (held && !taken.contains(name)) {
          taken.add(name);
          if (!t.getOwner().isAtWar(player) && !exempt(data, t.getOwner(), t)) {
            gains.add(t);
          }
        } else if (!held && taken.contains(name)) {
          taken.remove(name);
        }
      }
      if (!taken.equals(pa.getSphereZonesTaken())) {
        bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, taken, "sphereZonesTaken"));
      }
      for (final Territory t : gains) {
        TriggerAttachment.applyIncomeIncrease(
            increase.split(":")[0],
            t.getOwner().getName()
                + " took "
                + t.getName()
                + " in the sphere of influence of "
                + player.getName(),
            player,
            bridge);
      }
    }
  }

  private static boolean exempt(final GameState data, final GamePlayer taker, final Territory t) {
    final String original =
        OriginalOwnerTracker.getOriginalOwner(t).map(GamePlayer::getName).orElse("");
    for (final RelationshipType type : data.getRelationshipTypeList().getAllRelationshipTypes()) {
      if (!(type.getAttachment(Constants.RELATIONSHIPTYPE_ATTACHMENT_NAME)
              instanceof RelationshipTypeAttachment a)
          || a.getSphereExempt() == null) {
        continue;
      }
      final String[] parts = a.getSphereExempt().split(":");
      if (parts.length == 2
          && parts[0].equals(taker.getName())
          && parts[1].equals(original)
          && PlayerAttachment.getTreaties(taker).contains(type.getName())) {
        return true;
      }
    }
    return false;
  }

  /**
   * {@code nation} is about to Align because {@code attacker} attacked it or declared war on it:
   * its zones in {@code attacker}'s sphere of influence bring no income increase.
   */
  public static void exemptAlignment(
      final IDelegateBridge bridge, final GamePlayer attacker, final GamePlayer nation) {
    final PlayerAttachment pa = attacker == null ? null : PlayerAttachment.get(attacker);
    if (pa == null || pa.getSphereOfInfluence().isEmpty()) {
      return;
    }
    final List<String> taken = new ArrayList<>(pa.getSphereZonesTaken());
    for (final String name : pa.getSphereOfInfluence()) {
      final Territory t = bridge.getData().getMap().getTerritoryOrNull(name);
      if (t != null && t.isOwnedBy(nation) && !taken.contains(name)) {
        taken.add(name);
      }
    }
    if (!taken.equals(pa.getSphereZonesTaken())) {
      bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, taken, "sphereZonesTaken"));
    }
  }
}
