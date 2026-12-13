package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.history.change.HistoryChangeFactory;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import games.strategy.triplea.delegate.battle.BattleState;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.battle.IBattle;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import games.strategy.triplea.delegate.battle.MustFightBattle;
import games.strategy.triplea.delegate.battle.casualty.CasualtySelector;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import games.strategy.triplea.delegate.power.calculator.CombatValueBuilder;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Kamikaze (Global War 1936 rule 15.4), a special ability of kind "kamikaze" ({@link Abilities}):
 * "When USA reaches Wartime Income, Japan may make up to 2 kamikaze attacks per Calendar Turn to a
 * game total of 6. These are made at an attack of 7 vs. Surface Ships with first strike and Target
 * Selection of "1-3". No aircraft is required or expended for these attacks. Kamikaze attacks may
 * be made from Japanese Home Country and have a range of 4 sea zones. [...] Kamikazes may not be
 * used in port attacks. Kamikazes may also be used when Japan is the Defender in a sea zone
 * adjacent to Japanese Home Country or during the shore bombardment phase of an amphibious assault
 * on Japanese Home Country."
 *
 * <p>Fields: "zones" (the Kamikaze zones, the sea zones within range of the Home Country), "defend"
 * (the sea zones next to it), "targets" (the unit types hit: Surface Ships), "attack" (7), "select"
 * (Target Selection, 3), "perRound" (2), "total" (6), "after" (the nation whose Wartime Income
 * starts it: USA) and "resource" (the token, Kamikaze).
 *
 * <ul>
 *   <li>The nation holds "resource" tokens: as many attacks as it may still make in this Calendar
 *       Turn (set at the start of every step). Used attacks are recorded (abilitiesUsed
 *       "name=used", "name#round=round:used").
 *   <li>At the start of the nation's Combat Phase (its battle step, before any battle; first
 *       strike), it may attack Enemy Surface Ships in any of "zones" (the user's reading,
 *       2026-12-12: no battle of its own is needed there). At the start of an Enemy's Combat Phase,
 *       it may attack the Enemy's Surface Ships in a sea zone of "defend" where the Enemy attacks
 *       its units, and those in the sea zones of an amphibious assault on its Home Country (the
 *       bombarding ships).
 *   <li>The nation chooses the ships and how many tokens each (the kamikaze prompt). Each token is
 *       one die at "attack": on "select" or less the chosen ship takes the hit; on a higher hit its
 *       owner chooses which of the Enemy Surface Ships there takes it; a hit sinks a ship or
 *       damages one that takes two hits.
 * </ul>
 */
@UtilityClass
public final class Kamikaze {

  public static final String KIND = "kamikaze";

  private static List<Ability> abilities(final @Nullable GamePlayer player) {
    final PlayerAttachment pa = player == null ? null : PlayerAttachment.get(player);
    if (pa == null || pa.getAbility().stream().noneMatch(e -> e.contains("kind=" + KIND))) {
      return List.of();
    }
    return Abilities.of(player, KIND);
  }

  private static List<Ability> all(final GameState data) {
    final List<Ability> out = new ArrayList<>();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      out.addAll(abilities(p));
    }
    return out;
  }

  private static @Nullable Resource resource(final GameState data, final Ability a) {
    final String name = a.get("resource");
    return name == null ? null : data.getResourceList().getResourceOptional(name).orElse(null);
  }

  private static int used(final Ability a) {
    return Abilities.recorded(a.nation(), a.name()).map(Integer::parseInt).orElse(0);
  }

  private static int usedThisRound(final GameState data, final Ability a) {
    final int round = data.getSequence().getRound();
    return Abilities.recorded(a.nation(), a.name() + "#round")
        .map(v -> v.split(":"))
        .filter(v -> Integer.parseInt(v[0]) == round)
        .map(v -> Integer.parseInt(v[1]))
        .orElse(0);
  }

  /** Whether the ability may be used: the nation named "after" is at Wartime Income. */
  private static boolean started(final GameState data, final Ability a) {
    final String after = a.get("after");
    if (after == null) {
      return true;
    }
    final GamePlayer p = data.getPlayerList().getPlayerId(after);
    return p != null && PlayerAttachment.hasReachedWartimeIncome(p);
  }

  /** The attacks the nation may still make in this Calendar Turn. */
  static int available(final GameState data, final Ability a) {
    if (!started(data, a)) {
      return 0;
    }
    return Math.max(
        0, Math.min(a.integer("perRound") - usedThisRound(data, a), a.integer("total") - used(a)));
  }

  /** The start of every step: the nation's tokens are the attacks it may still make. */
  static void atStepStart(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    for (final Ability a : all(data)) {
      final Resource r = resource(data, a);
      if (r == null) {
        continue;
      }
      final int held = a.nation().getResources().getQuantity(r);
      final int want = available(data, a);
      if (held != want) {
        bridge.addChange(ChangeFactory.changeResourcesChange(a.nation(), r, want - held));
      }
    }
  }

  private static boolean isBattleStep(final GameState data) {
    final GameStep step = data.getSequence().getStep();
    return step != null && step.getName().endsWith("Battle");
  }

  private static boolean isTarget(final GameState data, final Ability a, final Unit u) {
    return a.list("targets").contains(u.getType().getName())
        && data.getRelationshipTracker().isAtWar(a.nation(), u.getOwner());
  }

  private static List<Unit> targets(final GameState data, final Ability a, final Territory t) {
    return t.getUnitCollection().getMatches(u -> isTarget(data, a, u));
  }

  /**
   * The Enemy Surface Ships the nation may attack now, by sea zone: in its own Combat Phase those
   * in its Kamikaze zones; in an Enemy's, those of {@code player} (the attacker) in a "defend" zone
   * where it attacks the nation's units, or in the sea zones of an amphibious assault on its Home
   * Country.
   */
  static Map<Territory, Collection<Unit>> possibleTargets(
      final GameData data, final Ability a, final GamePlayer player, final BattleTracker tracker) {
    final Map<Territory, Collection<Unit>> out = new LinkedHashMap<>();
    final GamePlayer nation = a.nation();
    if (player.equals(nation)) {
      for (final String name : a.list("zones")) {
        final Territory t = data.getMap().getTerritoryOrNull(name);
        if (t != null && !targets(data, a, t).isEmpty()) {
          out.put(t, targets(data, a, t));
        }
      }
      return out;
    }
    if (!data.getRelationshipTracker().isAtWar(nation, player)) {
      return out;
    }
    for (final String name : a.list("defend")) {
      final Territory t = data.getMap().getTerritoryOrNull(name);
      if (t == null
          || tracker.getPendingBattle(t, BattleType.NORMAL) == null
          || !t.anyUnitsMatch(Matches.unitIsOwnedBy(nation))) {
        continue;
      }
      final List<Unit> ships =
          targets(data, a, t).stream().filter(Matches.unitIsOwnedBy(player)).toList();
      if (!ships.isEmpty()) {
        out.put(t, ships);
      }
    }
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    for (final Territory home : pa == null ? Set.<Territory>of() : pa.getHomeCountry()) {
      final IBattle battle = tracker.getPendingBattle(home, BattleType.NORMAL);
      if (!(battle instanceof MustFightBattle fight) || !battle.isAmphibious()) {
        continue;
      }
      for (final Territory sea : fight.getAmphibiousAttackTerritories()) {
        final List<Unit> ships =
            targets(data, a, sea).stream().filter(Matches.unitIsOwnedBy(player)).toList();
        if (!ships.isEmpty()) {
          out.computeIfAbsent(sea, k -> new ArrayList<>()).addAll(ships);
        }
      }
    }
    out.replaceAll((t, ships) -> new ArrayList<>(new LinkedHashSet<>(ships)));
    return out;
  }

  /**
   * The start of a battle step (before any battle): the nations with kamikazes may attack. Run by
   * the battle delegate after scrambling.
   */
  public static void atBattleStart(final IDelegateBridge bridge, final BattleTracker tracker) {
    final GameData data = bridge.getData();
    final GamePlayer player = data.getSequence().getStep().getPlayerId();
    if (player == null || !isBattleStep(data)) {
      return;
    }
    for (final Ability a : all(data)) {
      final int available = available(data, a);
      final Resource r = resource(data, a);
      if (available <= 0 || r == null) {
        continue;
      }
      final Map<Territory, Collection<Unit>> possible = possibleTargets(data, a, player, tracker);
      if (possible.isEmpty()) {
        continue;
      }
      final Map<Territory, Map<Unit, IntegerMap<Resource>>> chosen =
          bridge.getRemotePlayer(a.nation()).selectKamikazeSuicideAttacks(possible);
      if (chosen == null || chosen.isEmpty()) {
        continue;
      }
      int left = available;
      for (final Map.Entry<Territory, Map<Unit, IntegerMap<Resource>>> e : chosen.entrySet()) {
        final Collection<Unit> allowed = possible.getOrDefault(e.getKey(), List.of());
        for (final Map.Entry<Unit, IntegerMap<Resource>> u : e.getValue().entrySet()) {
          if (!allowed.contains(u.getKey())) {
            continue;
          }
          final int tokens = Math.min(left, u.getValue().getInt(r));
          for (int i = 0; i < tokens; i++) {
            attack(bridge, a, e.getKey(), u.getKey());
          }
          left -= tokens;
        }
      }
      final int spent = available - left;
      if (spent > 0) {
        final int round = data.getSequence().getRound();
        Abilities.record(bridge, a.nation(), a.name(), String.valueOf(used(a) + spent));
        Abilities.record(
            bridge,
            a.nation(),
            a.name() + "#round",
            round + ":" + (usedThisRound(data, a) + spent));
        bridge.addChange(ChangeFactory.changeResourcesChange(a.nation(), r, -spent));
      }
    }
  }

  /** One kamikaze: a die at "attack"; on "select" or less the chosen ship takes the hit. */
  private static void attack(
      final IDelegateBridge bridge, final Ability a, final Territory t, final Unit chosen) {
    final GameData data = bridge.getData();
    final GamePlayer nation = a.nation();
    final List<Unit> ships = targets(data, a, t);
    if (ships.isEmpty()) {
      return;
    }
    final int roll =
        bridge
                .getRandom(
                    data.getDiceSides(),
                    1,
                    nation,
                    DiceType.COMBAT,
                    nation.getName() + " " + a.name() + " attack in " + t.getName())[0]
            + 1;
    final String rolled =
        nation.getName() + " " + a.name() + " attack in " + t.getName() + ": rolls " + roll;
    if (roll > a.integer("attack")) {
      bridge.getHistoryWriter().startEvent(rolled + ", a miss");
      report(bridge, nation, chosen.getOwner(), rolled + ", a miss");
      return;
    }
    final Unit hit;
    final String how;
    if (roll <= a.integer("select") && ships.contains(chosen)) {
      hit = chosen;
      how = nation.getName() + "'s choice";
    } else {
      final GamePlayer owner = ships.contains(chosen) ? chosen.getOwner() : ships.get(0).getOwner();
      hit =
          ownerChooses(
              bridge,
              owner,
              t,
              ships,
              rolled,
              new DiceRoll(new int[] {roll - 1}, 1, a.integer("attack"), false, nation.getName()));
      how = owner.getName() + "'s choice";
    }
    if (hit == null) {
      return;
    }
    final String text =
        rolled + ", hits " + MyFormatter.unitsToText(List.of(hit)) + " (" + how + ")";
    bridge.getHistoryWriter().startEvent(text, List.of(hit));
    if (hit.getUnitAttachment().getHitPoints() <= hit.getHits() + 1) {
      final List<Unit> lost = new ArrayList<>(List.of(hit));
      lost.addAll(hit.getTransporting(t));
      HistoryChangeFactory.removeUnitsFromTerritory(t, lost).perform(bridge);
    } else {
      HistoryChangeFactory.damageUnits(t, IntegerMap.of(Map.of(hit, 1))).perform(bridge);
      // a damaged Capital Ship becomes its damaged type, as after a battle
      if (Matches.unitWhenHitPointsDamagedChangesInto().test(hit)) {
        HistoryChangeFactory.transformDamagedUnits(t, List.of(hit), false).perform(bridge);
      }
    }
    report(bridge, nation, hit.getOwner(), text);
  }

  private static @Nullable Unit ownerChooses(
      final IDelegateBridge bridge,
      final GamePlayer owner,
      final Territory t,
      final List<Unit> ships,
      final String rolled,
      final DiceRoll dice) {
    final GameData data = bridge.getData();
    final CasualtyDetails details =
        CasualtySelector.selectCasualties(
            owner,
            ships,
            CombatValueBuilder.mainCombatValue()
                .enemyUnits(List.of())
                .friendlyUnits(ships)
                .side(BattleState.Side.DEFENSE)
                .gameSequence(data.getSequence())
                .supportAttachments(List.of())
                .lhtrHeavyBombers(Properties.getLhtrHeavyBombers(data.getProperties()))
                .gameDiceSides(data.getDiceSides())
                .territoryEffects(List.of())
                .build(),
            t,
            bridge,
            rolled + ": " + owner.getName() + " chooses the Surface Ship hit",
            dice,
            (UUID) null,
            false,
            1,
            true);
    final List<Unit> picked = new ArrayList<>(details.getKilled());
    picked.addAll(details.getDamaged());
    return picked.stream().filter(ships::contains).findFirst().orElse(null);
  }

  private static void report(
      final IDelegateBridge bridge, final GamePlayer a, final GamePlayer b, final String text) {
    bridge.getDisplayChannelBroadcaster().reportMessageToPlayers(List.of(a, b), null, text, text);
  }

  /**
   * The AI's kamikazes: in its own turn against ships of {@code minValue} or more (attack and
   * defense), the most valuable first; defending, against any. One token for each hit a ship can
   * still take.
   */
  public static Optional<Map<Territory, Map<Unit, IntegerMap<Resource>>>> aiChoose(
      final GamePlayer player, final Map<Territory, Collection<Unit>> possible) {
    final List<Ability> mine = abilities(player);
    if (mine.isEmpty()) {
      return Optional.empty();
    }
    final Ability a = mine.get(0);
    final GameData data = player.getData();
    final Resource r = resource(data, a);
    if (r == null) {
      return Optional.of(Map.of());
    }
    int left = player.getResources().getQuantity(r);
    final GameStep step = data.getSequence().getStep();
    final boolean ownTurn = step != null && player.equals(step.getPlayerId());
    final List<Map.Entry<Territory, Unit>> all = new ArrayList<>();
    possible.forEach((t, units) -> units.forEach(u -> all.add(Map.entry(t, u))));
    all.sort(
        Comparator.comparingInt((Map.Entry<Territory, Unit> e) -> value(e.getValue())).reversed());
    final Map<Territory, Map<Unit, IntegerMap<Resource>>> out = new HashMap<>();
    for (final Map.Entry<Territory, Unit> e : all) {
      final Unit u = e.getValue();
      if (left <= 0 || (ownTurn && value(u) < 10)) {
        break;
      }
      final int tokens = Math.min(left, u.getUnitAttachment().getHitPoints() - u.getHits());
      if (tokens > 0) {
        out.computeIfAbsent(e.getKey(), k -> new HashMap<>())
            .put(u, IntegerMap.of(Map.of(r, tokens)));
        left -= tokens;
      }
    }
    return Optional.of(out);
  }

  private static int value(final Unit u) {
    final var ua = u.getUnitAttachment();
    return (ua.getAttack(u.getOwner()) + ua.getDefense(u.getOwner())) * ua.getHitPoints();
  }

  /** The kamikaze attacks a nation has used (for summaries). */
  public static int used(final GamePlayer nation) {
    return abilities(nation).stream().mapToInt(Kamikaze::used).sum();
  }
}
