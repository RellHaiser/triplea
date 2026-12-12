package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.data.InfluenceOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Influence rolls (e.g. Global War 1936 rules 15.2 Spreading Influence, 15.4 Dadao Government), in
 * use when a player has PlayerAttachment influenceTargets:
 *
 * <ul>
 *   <li>At the start of its Place Units step the player may make one roll on one of
 *       influenceTargets that still exists, is not at war with it, and has a land zone adjacent to
 *       an Influencing Zone (glossary 0.2): a land zone the player possesses that has held one of
 *       its units since the beginning of its Player Turn. With influenceCountsControlled, the land
 *       zones and units of the Minor Powers it Controls count as its own ("Japan
 *       Controls/Possesses").
 *   <li>The roll, a die, succeeds at or under the number of land zones the player possesses that
 *       are adjacent to the target's. Before rolling it may spend IPP, up to that number (the
 *       user's reading, 2026-12-10), each lowering the roll by 1.
 *   <li>On success the target Aligns with influenceAlignsWith: its land zones and units become that
 *       nation's. On the die's highest result, whatever was spent, it Aligns with
 *       influenceBackfiresTo instead, unless that nation has surrendered.
 *   <li>A nation that evolves to a Major Power ({@link Evolution}) makes no more rolls (rule
 *       14.3.1: "As a Major Power, CCP neither gets recruitments nor influence rolls").
 * </ul>
 *
 * <p>APPROX: an Influencing Zone is a land zone that held the player's units at the beginning of
 * its Player Turn and holds them again now, possessed all along; one emptied and entered again
 * during the turn counts.
 */
@UtilityClass
public final class Influence {

  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream().anyMatch(p -> !targets(p).isEmpty());
  }

  private static List<String> targets(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa == null ? List.of() : pa.getInfluenceTargets();
  }

  /** The players whose land zones and units count as {@code roller}'s. */
  public static Set<GamePlayer> counted(final GameState data, final GamePlayer roller) {
    final Set<GamePlayer> out = new LinkedHashSet<>();
    out.add(roller);
    final PlayerAttachment pa = PlayerAttachment.get(roller);
    if (pa != null && pa.isInfluenceCountsControlled()) {
      data.getPlayerList().getPlayers().stream()
          .filter(
              p ->
                  Control.controls(data, roller, p)
                      || (pa.getInfluenceControlled().contains(p.getName())
                          && !MinorAlignments.incorporated(data, p)))
          .forEach(out::add);
    }
    return out;
  }

  private static List<Territory> zonesWithUnits(final GameState data, final GamePlayer roller) {
    final Set<GamePlayer> counted = counted(data, roller);
    return data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater() && counted.contains(t.getOwner()))
        .filter(t -> t.anyUnitsMatch(u -> counted.contains(u.getOwner())))
        .toList();
  }

  /**
   * At the start of every step: the first step of a roller's Player Turn records the land zones
   * that hold its units.
   */
  public static void atStepStart(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GameStep step = data.getSequence().getStep();
    final GamePlayer player = step == null ? null : step.getPlayerId();
    if (player == null || player.isNull() || targets(player).isEmpty()) {
      return;
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final int round = data.getSequence().getRound();
    if (pa.getInfluenceRound() == round) {
      return;
    }
    bridge.addChange(
        ChangeFactory.attachmentPropertyChange(
            pa,
            new ArrayList<>(zonesWithUnits(data, player).stream().map(Territory::getName).toList()),
            "influenceZones"));
    bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, round, "influenceRound"));
  }

  /** {@code roller}'s Influencing Zones now (glossary 0.2). */
  public static List<Territory> influencingZones(final GameState data, final GamePlayer roller) {
    final PlayerAttachment pa = PlayerAttachment.get(roller);
    if (pa == null || pa.getInfluenceRound() != data.getSequence().getRound()) {
      return List.of();
    }
    final Set<String> atStart = new LinkedHashSet<>(pa.getInfluenceZones());
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker((GameData) data);
    return zonesWithUnits(data, roller).stream()
        .filter(t -> atStart.contains(t.getName()) && !tracker.wasConquered(t))
        .toList();
  }

  private static List<Territory> landNeighbors(final GameState data, final Territory t) {
    return data
        .getMap()
        .getNeighbors(t, Matches.territoryIsLand().and(Matches.territoryIsNotImpassable()))
        .stream()
        .toList();
  }

  /** The nations {@code roller} may make an influence roll on now, with its chances. */
  public static List<InfluenceOption> options(final GameState data, final GamePlayer roller) {
    final List<InfluenceOption> out = new ArrayList<>();
    // rule 14.3.1: "As a Major Power, CCP neither gets recruitments nor influence rolls"
    if (Evolution.hasEvolved(roller)) {
      return out;
    }
    final List<Territory> influencing = influencingZones(data, roller);
    if (influencing.isEmpty()) {
      return out;
    }
    final Set<GamePlayer> counted = counted(data, roller);
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    final int money = roller.getResources().getQuantity(pus);
    for (final String name : targets(roller)) {
      final GamePlayer target = data.getPlayerList().getPlayerId(name);
      if (target == null
          || Eliminations.isEliminated(data, target)
          || MinorAlignments.incorporated(data, target)
          || target.isAtWar(roller)) {
        continue;
      }
      final List<Territory> zones =
          data.getMap().getTerritories().stream()
              .filter(t -> !t.isWater() && t.isOwnedBy(target))
              .sorted(Comparator.comparing(Territory::getName))
              .toList();
      final Set<Territory> adjacent = new LinkedHashSet<>();
      zones.forEach(z -> adjacent.addAll(landNeighbors(data, z)));
      if (adjacent.stream().noneMatch(influencing::contains)) {
        continue;
      }
      final int success =
          (int) adjacent.stream().filter(t -> counted.contains(t.getOwner())).count();
      out.add(new InfluenceOption(target, zones, success, Math.min(success, money), 0));
    }
    return out;
  }

  /** {@code roller}'s influence roll, if it makes one, at the start of its Place Units step. */
  public static void roll(final IDelegateBridge bridge, final GamePlayer roller) {
    final GameData data = bridge.getData();
    if (roller == null || roller.isNull() || targets(roller).isEmpty()) {
      return;
    }
    final PlayerAttachment pa = PlayerAttachment.get(roller);
    final int round = data.getSequence().getRound();
    if (pa.getInfluenceRolledRound() == round) {
      return;
    }
    final List<InfluenceOption> options = options(data, roller);
    if (options.isEmpty()) {
      return;
    }
    bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, round, "influenceRolledRound"));
    final String name = roller.getName().replace('_', ' ');
    final Player remote = bridge.getRemotePlayer(roller);
    final InfluenceOption answer =
        remote == null
            ? null
            : remote.chooseInfluence(
                roller,
                name + " may make an influence roll. On which nation, and spending how many IPP?",
                List.copyOf(options));
    final InfluenceOption chosen = valid(options, answer);
    if (chosen == null) {
      return;
    }
    final GamePlayer target = chosen.getTarget();
    final int spend = chosen.getSpend();
    if (spend > 0) {
      bridge.addChange(
          ChangeFactory.changeResourcesChange(
              roller, data.getResourceList().getResourceOrThrow(Constants.PUS), -spend));
    }
    final String targetName = target.getName().replace('_', ' ');
    final int sides = data.getDiceSides();
    final int die =
        bridge.getRandom(
                sides, roller, DiceType.NONCOMBAT, name + " influence roll on " + targetName)
            + 1;
    final int result = die - spend;
    final boolean backfires = die == sides;
    final boolean succeeds = !backfires && result <= chosen.getSuccess();
    bridge
        .getHistoryWriter()
        .startEvent(
            String.format(
                "%s influence roll on %s: %d%s; it succeeds on %d or less (the adjacent land zones"
                    + " it possesses)%s: %s",
                name,
                targetName,
                die,
                spend > 0 ? ", less " + spend + " IPP spent, " + result : "",
                chosen.getSuccess(),
                ", and backfires on " + sides,
                backfires ? "it backfires" : succeeds ? "it succeeds" : "nothing"));
    final String to =
        backfires ? pa.getInfluenceBackfiresTo() : succeeds ? pa.getInfluenceAlignsWith() : null;
    final GamePlayer nation = to == null ? null : data.getPlayerList().getPlayerId(to);
    if (nation == null || Alignment.hasSurrendered(nation)) {
      return;
    }
    MinorAlignments.align(
        bridge,
        target,
        nation,
        (backfires ? "a backfired influence roll by " : "an influence roll by ") + name);
  }

  /** {@code answer} if it is one of {@code options}, its spending within bounds; else null. */
  public static @Nullable InfluenceOption valid(
      final List<InfluenceOption> options, final @Nullable InfluenceOption answer) {
    if (answer == null) {
      return null;
    }
    return options.stream()
        .filter(o -> o.getTarget().equals(answer.getTarget()))
        .findFirst()
        .map(o -> o.withSpend(Math.max(0, Math.min(o.getMaxSpend(), answer.getSpend()))))
        .orElse(null);
  }
}
