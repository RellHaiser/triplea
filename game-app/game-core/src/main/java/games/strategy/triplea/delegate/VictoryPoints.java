package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * Victory points and the end of the game (e.g. Global War 1936 rules 3.1 to 3.4.1), on with the
 * property "Game End Rolls".
 *
 * <p>Each victory city is worth its victory points to the Alliance of the nation that possesses it,
 * while that nation is at war with a Major Power and has not surrendered. From the first round of
 * "Game End Rolls", at the end of each round the "Game End Roller" rolls a die, less 1 for each of
 * the "Game End Capitals" an Enemy of its original owner possesses; on the round's number or less
 * the Alliance with the most victory points wins. When two or more are tied for first, the game
 * goes into Sudden Death instead: the end of round rolls stop, and at the end of a Player Turn an
 * Alliance that leads alone rolls, once per round.
 *
 * <p>Strategic objectives ({@link Objectives}) add their points, whether or not the nation is at
 * war.
 */
public final class VictoryPoints {
  private static final String SUDDEN_DEATH = "sudden";

  private VictoryPoints() {}

  public static boolean inUse(final GameState data) {
    return !Properties.getGameEndRolls(data.getProperties()).isBlank();
  }

  /** The victory points {@code player} scores now: its victory cities and its objectives. */
  public static int of(final GameState data, final GamePlayer player) {
    if (!inUse(data) || player.isNull()) {
      return 0;
    }
    return Objectives.points(player) + (scores(data, player) ? cities(data, player) : 0);
  }

  private static int cities(final GameState data, final GamePlayer player) {
    return data.getMap().getTerritories().stream()
        .filter(t -> t.isOwnedBy(player))
        .map(TerritoryAttachment::get)
        .flatMap(Optional::stream)
        .mapToInt(TerritoryAttachment::getVictoryCity)
        .sum();
  }

  /** Rule 3.1: a nation scores while at war with a Major Power, and not once it has surrendered. */
  private static boolean scores(final GameState data, final GamePlayer player) {
    if (player.isNull() || Alignment.hasSurrendered(player)) {
      return false;
    }
    return data.getPlayerList().getPlayers().stream()
        .filter(p -> !p.equals(player))
        .anyMatch(p -> isMajorPower(p) && player.isAtWar(p));
  }

  private static boolean isMajorPower(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.isMajorPower();
  }

  /** Each Alliance (of two or more nations) and its victory points, by name. */
  public static Map<String, Integer> byAlliance(final GameState data) {
    final Map<String, Integer> points = new LinkedHashMap<>();
    data.getAllianceTracker().getAlliances().stream()
        .sorted()
        .forEach(
            alliance -> {
              final Set<GamePlayer> members =
                  data.getAllianceTracker().getPlayersInAlliance(alliance);
              if (members.size() > 1) {
                points.put(alliance, members.stream().mapToInt(p -> of(data, p)).sum());
              }
            });
    return points;
  }

  /** The Alliances with the most victory points. */
  static List<String> leaders(final Map<String, Integer> points) {
    final int most = points.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    return points.entrySet().stream()
        .filter(e -> e.getValue() == most)
        .map(Map.Entry::getKey)
        .toList();
  }

  /** The modified roll that ends the game in {@code round}, if game end rolls are made then. */
  public static OptionalInt target(final GameState data, final int round) {
    OptionalInt target = OptionalInt.empty();
    for (final String entry : Properties.getGameEndRolls(data.getProperties()).split(",")) {
      final String[] parts = entry.trim().split(":");
      if (parts.length == 2 && Integer.parseInt(parts[0].trim()) <= round) {
        target = OptionalInt.of(Integer.parseInt(parts[1].trim()));
      }
    }
    return target;
  }

  /** The Game End Capitals that an Enemy of their original owner possesses (rule 3.4). */
  public static List<Territory> capitalsLost(final GameState data) {
    final Set<String> names =
        Arrays.stream(Properties.getGameEndCapitals(data.getProperties()).split(":"))
            .map(String::trim)
            .collect(Collectors.toSet());
    final List<Territory> lost = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (!names.contains(t.getName())) {
        continue;
      }
      final Optional<GamePlayer> original =
          TerritoryAttachment.get(t).flatMap(TerritoryAttachment::getOriginalOwner);
      final GamePlayer owner = t.getOwner();
      if (original.isPresent()
          && !owner.isNull()
          && !owner.equals(original.get())
          && owner.isAtWar(original.get())) {
        lost.add(t);
      }
    }
    return lost;
  }

  public static boolean inSuddenDeath(final GameState data) {
    final PlayerAttachment pa = rollerAttachment(data);
    return pa != null && pa.getGameEndRolls().contains(SUDDEN_DEATH);
  }

  private static @Nullable GamePlayer roller(final GameState data) {
    return data.getPlayerList().getPlayerId(Properties.getGameEndRoller(data.getProperties()));
  }

  private static @Nullable PlayerAttachment rollerAttachment(final GameState data) {
    final GamePlayer roller = roller(data);
    return roller == null ? null : PlayerAttachment.get(roller);
  }

  private static Change record(final GameState data, final String entry) {
    final PlayerAttachment pa = rollerAttachment(data);
    final List<String> now = new ArrayList<>(pa.getGameEndRolls());
    now.add(entry);
    return ChangeFactory.attachmentPropertyChange(pa, now, "gameEndRolls");
  }

  /**
   * Rule 3.4, at the end of the round (after the roller's Player Turn): counts victory points and,
   * from the first round of "Game End Rolls", makes the game end die roll.
   */
  public static void endOfRound(final IDelegateBridge bridge) {
    final GameState data = bridge.getData();
    final GamePlayer roller = roller(data);
    if (!inUse(data) || roller == null || inSuddenDeath(data)) {
      return;
    }
    final Map<String, Integer> points = byAlliance(data);
    final OptionalInt target = target(data, data.getSequence().getRound());
    bridge.getHistoryWriter().startEvent("Victory points: " + describe(points));
    if (target.isEmpty()) {
      return;
    }
    if (!roll(bridge, roller, target.getAsInt(), "Game end die roll")) {
      return;
    }
    final List<String> leaders = leaders(points);
    if (leaders.size() == 1) {
      win(bridge, leaders.get(0), points);
    } else {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              String.join(" and ", leaders)
                  + " are tied for first: the game goes into Sudden Death");
      bridge.addChange(record(data, SUDDEN_DEATH));
    }
  }

  /**
   * Rule 3.4.1, at the end of {@code player}'s Player Turn in Sudden Death: an Alliance that leads
   * alone makes its game end die roll, once per round.
   */
  public static void endOfPlayerTurn(final IDelegateBridge bridge, final GamePlayer player) {
    final GameState data = bridge.getData();
    if (!inUse(data) || player == null || !inSuddenDeath(data)) {
      return;
    }
    final int round = data.getSequence().getRound();
    final OptionalInt target = target(data, round);
    final Map<String, Integer> points = byAlliance(data);
    final List<String> leaders = leaders(points);
    if (target.isEmpty() || leaders.size() != 1) {
      return;
    }
    final String leader = leaders.get(0);
    final String entry = round + ":" + leader;
    if (rollerAttachment(data).getGameEndRolls().contains(entry)) {
      return;
    }
    bridge
        .getHistoryWriter()
        .startEvent("Sudden Death: " + leader + " lead with " + describe(points));
    bridge.addChange(record(data, entry));
    if (roll(bridge, player, target.getAsInt(), leader + "'s game end die roll")) {
      win(bridge, leader, points);
    }
  }

  /** Rolls the game end die; whether the modified roll ends the game. */
  private static boolean roll(
      final IDelegateBridge bridge, final GamePlayer who, final int target, final String what) {
    final GameData data = bridge.getData();
    final int sides = data.getDiceSides();
    final int roll = bridge.getRandom(sides, who, DiceType.NONCOMBAT, what) + 1;
    final Collection<Territory> lost = capitalsLost(data);
    final int modified = roll - lost.size();
    final StringBuilder text = new StringBuilder(what + ": " + roll);
    if (!lost.isEmpty()) {
      text.append(", less ")
          .append(lost.size())
          .append(" for ")
          .append(lost.stream().map(Territory::getName).collect(Collectors.joining(", ")))
          .append(": ")
          .append(modified);
    }
    final boolean ends = modified <= target;
    text.append("; the game ends on ")
        .append(target)
        .append(" or less")
        .append(ends ? "" : ": the game goes on");
    bridge.getHistoryWriter().addChildToEvent(text.toString());
    return ends;
  }

  private static void win(
      final IDelegateBridge bridge, final String alliance, final Map<String, Integer> points) {
    final GameData data = bridge.getData();
    final String message =
        alliance
            + " win the game with "
            + points.get(alliance)
            + " victory points ("
            + describe(points)
            + ")";
    bridge.getHistoryWriter().startEvent(message);
    data.getEndRoundDelegate()
        .signalGameOver(message, data.getAllianceTracker().getPlayersInAlliance(alliance), bridge);
  }

  private static String describe(final Map<String, Integer> points) {
    return points.entrySet().stream()
        .map(e -> e.getKey() + " " + e.getValue())
        .collect(Collectors.joining(", "));
  }
}
