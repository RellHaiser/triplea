package games.strategy.triplea.delegate;

import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.triplea.attachments.PlayerAttachment;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.experimental.UtilityClass;

/**
 * Convoy lines (e.g. Global War 1936 rule 1.5): lines through sea zones, each owned by a player
 * (PlayerAttachment convoyLine), with the most PUs it can lose each Player Turn. A line starts and
 * ends in a land territory or at sea; it is closed, and cannot be raided, while a land end belongs
 * to a player at war with its owner.
 */
@UtilityClass
public final class ConvoyLines {

  /** A convoy line: its sea zones in order, and the land territories it starts or ends in. */
  public record Line(
      GamePlayer owner, String name, int value, List<Territory> seas, List<Territory> ends) {

    /** Whether no land end belongs to a player at war with the line's owner. */
    public boolean isOpen() {
      return ends.stream().noneMatch(t -> t.getOwner().isAtWar(owner));
    }
  }

  /** Every convoy line on the map, in player order. */
  public static List<Line> all(final GameState data) {
    final List<Line> lines = new ArrayList<>();
    for (final GamePlayer player : data.getPlayerList().getPlayers()) {
      lines.addAll(of(data, player));
    }
    return lines;
  }

  /** The player's convoy lines. */
  public static List<Line> of(final GameState data, final GamePlayer player) {
    final PlayerAttachment attachment = PlayerAttachment.get(player);
    if (attachment == null) {
      return List.of();
    }
    final List<Line> lines = new ArrayList<>();
    for (final String entry : attachment.getConvoyLines()) {
      final String[] s = entry.split(":");
      lines.add(
          new Line(
              player,
              s[0],
              Integer.parseInt(s[1]),
              territories(data, s[2]),
              s.length > 3 ? territories(data, s[3]) : List.of()));
    }
    return lines;
  }

  /** The convoy lines running through a sea zone, open or closed. */
  public static List<Line> in(final GameState data, final Territory sea) {
    return all(data).stream().filter(line -> line.seas().contains(sea)).toList();
  }

  private static List<Territory> territories(final GameState data, final String names) {
    return Arrays.stream(names.split("=")).map(data.getMap()::getTerritoryOrThrow).toList();
  }
}
