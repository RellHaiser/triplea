package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The Chinese warlords when a foreign nation attacks China (Global War 1936 rule 4.9): at the end
 * of the Combat Phase of a nation outside PlayerAttachment chinaNations and chinaExempt that
 * attacked a land zone Originally possessed by one of chinaNations, every warlord with
 * alignsWhenChinaAttacked Aligns. Each of its land zones goes, with the warlord's units in it, by
 * the possessors of the land zones it borders among those its entries name:
 *
 * <ul>
 *   <li>"none:Nation": bordering none of them, to Nation;
 *   <li>"A+B:high:Nation:high:Nation...": bordering land zones possessed by exactly A and B, a die
 *       roll goes to the first Nation whose highest roll it does not exceed.
 * </ul>
 *
 * <p>The warlord ceases to exist: it is Aligned with every nation that received a land zone.
 */
public final class ChineseWarlords {
  private ChineseWarlords() {}

  private record Entry(Set<String> borders, List<Integer> highs, List<String> nations) {}

  private static List<Entry> entries(final GamePlayer warlord) {
    final PlayerAttachment pa = PlayerAttachment.get(warlord);
    if (pa == null) {
      return List.of();
    }
    final List<Entry> out = new ArrayList<>();
    for (final String e : pa.getAlignsWhenChinaAttacked()) {
      final String[] parts = e.split(":");
      final Set<String> borders =
          "none".equals(parts[0]) ? Set.of() : new TreeSet<>(Arrays.asList(parts[0].split("\\+")));
      final List<Integer> highs = new ArrayList<>();
      final List<String> nations = new ArrayList<>();
      if (parts.length == 2) {
        highs.add(Integer.MAX_VALUE);
        nations.add(parts[1]);
      } else {
        for (int i = 1; i + 1 < parts.length; i += 2) {
          highs.add(Integer.parseInt(parts[i]));
          nations.add(parts[i + 1]);
        }
      }
      out.add(new Entry(borders, highs, nations));
    }
    return out;
  }

  /** Whether the game has warlords that Align when China is attacked. */
  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream().anyMatch(p -> !entries(p).isEmpty());
  }

  /** The nations an attack on whose Originally possessed land zones counts (rule 4.9). */
  public static Set<String> china(final GamePlayer warlord) {
    final PlayerAttachment pa = PlayerAttachment.get(warlord);
    return pa == null ? Set.of() : new LinkedHashSet<>(pa.getChinaNations());
  }

  private static Set<String> exempt(final GamePlayer warlord) {
    final PlayerAttachment pa = PlayerAttachment.get(warlord);
    return pa == null ? Set.of() : new LinkedHashSet<>(pa.getChinaExempt());
  }

  /** Whether {@code warlord} still exists: it has land zones or units and has not Aligned. */
  private static boolean remains(final GameState data, final GamePlayer warlord) {
    return !Eliminations.isEliminated(data, warlord)
        && !MinorAlignments.incorporated(data, warlord);
  }

  /**
   * Whether {@code attacker} attacked China this turn: a battle fought in, or a capture of, a land
   * zone Originally possessed by one of {@code china}, unless one of {@code exempt} possessed it at
   * the start of the Combat Move (rule 4.9: "excluding the Dadao Government").
   */
  private static boolean attackedChina(
      final GameState data,
      final GamePlayer attacker,
      final Set<String> china,
      final Set<String> exempt) {
    final BattleTracker tracker = AbstractMoveDelegate.getBattleTracker((GameData) data);
    final Set<String> exemptZones = new java.util.HashSet<>();
    for (final String name : exempt) {
      final GamePlayer p = data.getPlayerList().getPlayerId(name);
      final PlayerAttachment pa = p == null ? null : PlayerAttachment.get(p);
      if (pa != null) {
        exemptZones.addAll(pa.getZonesAtCombatStart());
      }
    }
    return data.getMap().getTerritories().stream()
        .filter(t -> !t.isWater())
        .filter(t -> tracker.wasConquered(t) || tracker.wasBattleFought(t))
        .filter(t -> !exemptZones.contains(t.getName()))
        .anyMatch(
            t ->
                OriginalOwnerTracker.getOriginalOwner(t)
                    .filter(o -> china.contains(o.getName()))
                    .isPresent());
  }

  /**
   * At the start of a Combat Move step: records the land zones each exempt nation (the Dadao
   * Government) possesses, so attacks on them do not count as attacks on China.
   */
  public static void atStepStart(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final games.strategy.engine.data.GameStep step = data.getSequence().getStep();
    if (step == null
        || !games.strategy.engine.data.GameStep.isCombatMoveStepName(step.getName())
        || !inUse(data)) {
      return;
    }
    final Set<String> names = new TreeSet<>();
    data.getPlayerList().getPlayers().forEach(p -> names.addAll(exempt(p)));
    for (final String name : names) {
      final GamePlayer p = data.getPlayerList().getPlayerId(name);
      final PlayerAttachment pa = p == null ? null : PlayerAttachment.get(p);
      if (pa == null) {
        continue;
      }
      final List<String> zones =
          new ArrayList<>(
              data.getMap().getTerritories().stream()
                  .filter(t -> !t.isWater() && t.isOwnedBy(p))
                  .map(Territory::getName)
                  .toList());
      if (!zones.equals(pa.getZonesAtCombatStart())) {
        bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, zones, "zonesAtCombatStart"));
      }
    }
  }

  /** At the end of the step player's Combat Phase: the warlords Align if it attacked China. */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer attacker = bridge.getGamePlayer();
    if (attacker == null || attacker.isNull()) {
      return;
    }
    final List<GamePlayer> warlords =
        data.getPlayerList().getPlayers().stream()
            .filter(w -> !entries(w).isEmpty() && remains(data, w))
            .filter(w -> !china(w).contains(attacker.getName()))
            .filter(w -> !exempt(w).contains(attacker.getName()))
            .filter(w -> attackedChina(data, attacker, china(w), exempt(w)))
            .toList();
    // every land zone by who possessed its neighbours before any of them Aligned
    final Map<Territory, GamePlayer> before = new LinkedHashMap<>();
    data.getMap().getTerritories().forEach(t -> before.put(t, t.getOwner()));
    for (final GamePlayer warlord : warlords) {
      align(bridge, warlord, attacker, before);
    }
  }

  /** Each land zone of {@code warlord} goes to a nation by the table (rule 4.9). */
  static void align(
      final IDelegateBridge bridge,
      final GamePlayer warlord,
      final GamePlayer attacker,
      final Map<Territory, GamePlayer> before) {
    final GameData data = bridge.getData();
    final List<Entry> entries = entries(warlord);
    final Set<String> named = new TreeSet<>();
    entries.forEach(e -> named.addAll(e.borders()));
    final Entry otherwise =
        entries.stream().filter(e -> e.borders().isEmpty()).findFirst().orElse(null);
    final List<Territory> zones =
        data.getMap().getTerritories().stream()
            .filter(t -> !t.isWater() && t.isOwnedBy(warlord))
            .sorted(Comparator.comparing(Territory::getName))
            .toList();
    final CompositeChange change = new CompositeChange();
    final Map<GamePlayer, List<String>> received = new LinkedHashMap<>();
    final List<String> lines = new ArrayList<>();
    final List<Unit> moved = new ArrayList<>();
    for (final Territory t : zones) {
      final Set<String> borders = new TreeSet<>();
      for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
        final GamePlayer owner = before.getOrDefault(n, n.getOwner());
        if (named.contains(owner.getName())) {
          borders.add(owner.getName());
        }
      }
      final Entry entry =
          entries.stream().filter(e -> e.borders().equals(borders)).findFirst().orElse(otherwise);
      if (entry == null) {
        continue;
      }
      String to = entry.nations().get(0);
      String how = "";
      if (entry.highs().size() > 1) {
        final int roll =
            bridge.getRandom(
                    12,
                    warlord,
                    DiceType.NONCOMBAT,
                    warlord.getName() + " Aligns: " + t.getName() + " borders " + borders)
                + 1;
        for (int i = 0; i < entry.highs().size(); i++) {
          if (roll <= entry.highs().get(i)) {
            to = entry.nations().get(i);
            break;
          }
        }
        how = " (rolled " + roll + ")";
      }
      GamePlayer nation = data.getPlayerList().getPlayerId(to);
      if (nation == null && otherwise != null) {
        nation = data.getPlayerList().getPlayerId(otherwise.nations().get(0));
      }
      if (nation == null) {
        continue;
      }
      change.add(ChangeFactory.changeOwner(t, nation));
      final List<Unit> units = t.getMatches(Matches.unitIsOwnedBy(warlord));
      if (!units.isEmpty()) {
        change.add(ChangeFactory.changeOwner(units, nation, t));
        moved.addAll(units);
      }
      received.computeIfAbsent(nation, k -> new ArrayList<>()).add(t.getName());
      lines.add(t.getName() + " to " + nation.getName() + how);
    }
    // its units elsewhere go to the first nation that received a land zone
    final GamePlayer first =
        received.keySet().stream()
            .findFirst()
            .orElseGet(
                () ->
                    otherwise == null
                        ? null
                        : data.getPlayerList().getPlayerId(otherwise.nations().get(0)));
    if (first != null) {
      for (final Territory t : data.getMap().getTerritories()) {
        if (zones.contains(t)) {
          continue;
        }
        final List<Unit> units = t.getMatches(Matches.unitIsOwnedBy(warlord));
        if (!units.isEmpty()) {
          change.add(ChangeFactory.changeOwner(units, first, t));
          moved.addAll(units);
        }
      }
      received.putIfAbsent(first, new ArrayList<>());
    }
    final RelationshipType allied = Alignment.alliedType(data);
    received.keySet().stream()
        .filter(Objects::nonNull)
        .forEach(
            n ->
                change.add(
                    ChangeFactory.relationshipChange(
                        warlord,
                        n,
                        data.getRelationshipTracker().getRelationshipType(warlord, n),
                        allied)));
    if (change.isEmpty()) {
      return;
    }
    bridge
        .getHistoryWriter()
        .startEvent(
            warlord.getName()
                + " Aligns after "
                + attacker.getName()
                + " attacked China: "
                + String.join(", ", lines),
            moved);
    bridge.addChange(change);
  }
}
