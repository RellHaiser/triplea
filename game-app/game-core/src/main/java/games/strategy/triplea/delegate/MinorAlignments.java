package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Minor Powers that Align with a Major Power (Global War 1936 rules 4.5, 4.6, 4.7): the nation is
 * fully incorporated and ceases to exist. Its land zones and units become the Major Power's
 * (Originally possessed stays the nation's), and the two have the game's allied relationship type.
 *
 * <p>When, from PlayerAttachment alignsWith "Major:condition:args...", Major "*" for the Major
 * Power that Controls the nation ({@link Control}):
 *
 * <ul>
 *   <li>sharedEnemy: at once when the nation and the Major Power are at war with the same Major
 *       Power (rule 4.5).
 *   <li>atWar[:uncontrolled][:wonCampaign]: at once when the Major Power is at war with a Major
 *       Power (and the nation is not controlled; and the nation has won its campaign, {@link
 *       Campaign}: rule 14.2, "If Abyssinia wins, Abyssinia Aligns with France as soon as France is
 *       at war with a Major Power").
 *   <li>atWarWith:Enemy:Surrendered: at once when the Major Power is at war with Enemy, once
 *       Surrendered has surrendered.
 *   <li>controlledAtWarWith:Enemy: at once when the Major Power Controls the nation and is at war
 *       with Enemy.
 *   <li>attacked:by:Players... / attacked:except:Players...: at the end of the Combat Phase of a
 *       player (of these, or not of these) at war with the nation; attacked:declaredBy:Players...
 *       only if that player declared the war (not by a move without one, {@link WarByMove}).
 *   <li>warOn:Attacker:Nations...: at the end of Attacker's Combat Phase, when it is at war with
 *       one of these.
 *   <li>adjacentLandUnit[:Controllers...]: at the beginning of the Major Power's Player Turn (its
 *       politics step), when one of its land units is in a land zone next to the nation's, and the
 *       nation has no controller or one of these.
 *   <li>round:N: at the beginning of the Major Power's Player Turn in round N.
 *   <li>choice:Surrendered:N: once Surrendered has surrendered, the Major Power may Align one of
 *       the nations with this condition at the beginning of each of its next N place steps
 *       (PlayerAttachment alignmentPhases counts them).
 * </ul>
 *
 * <p>Not when the Major Power is at war with the nation, or the nation has Aligned already.
 */
public final class MinorAlignments {
  private MinorAlignments() {}

  private record Rule(String with, String condition, List<String> args) {}

  private static List<Rule> rules(final GamePlayer nation) {
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    if (pa == null) {
      return List.of();
    }
    final List<Rule> rules = new ArrayList<>();
    for (final String entry : pa.getAlignsWith()) {
      final String[] parts = entry.split(":");
      rules.add(new Rule(parts[0], parts[1], List.of(Arrays.copyOfRange(parts, 2, parts.length))));
    }
    return rules;
  }

  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream().anyMatch(p -> !rules(p).isEmpty());
  }

  private static boolean isMajorPower(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.isMajorPower();
  }

  /**
   * Whether {@code nation} has Aligned with a Major Power, or with another nation it may Align with
   * (KMT and CCP for the Chinese warlords, {@link ChineseWarlords}), and so ceased to exist.
   */
  public static boolean incorporated(final GameState data, final GamePlayer nation) {
    final Set<String> with = new java.util.HashSet<>();
    rules(nation).forEach(r -> with.add(r.with()));
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    if (pa != null) {
      for (final String e : pa.getAlignsWhenChinaAttacked()) {
        final String[] parts = e.split(":");
        for (int i = parts.length == 2 ? 1 : 2; i < parts.length; i += 2) {
          with.add(parts[i]);
        }
      }
    }
    if (with.isEmpty()) {
      return false;
    }
    return data.getPlayerList().getPlayers().stream()
        .anyMatch(
            p ->
                !p.equals(nation)
                    && (isMajorPower(p) || with.contains(p.getName()))
                    && data.getRelationshipTracker().isAllied(nation, p));
  }

  @Nullable
  private static GamePlayer major(final GameState data, final GamePlayer nation, final Rule rule) {
    if ("*".equals(rule.with())) {
      return Control.controller(data, nation).orElse(null);
    }
    return data.getPlayerList().getPlayerId(rule.with());
  }

  private static List<GamePlayer> players(final GameState data, final List<String> names) {
    return names.stream()
        .map(n -> data.getPlayerList().getPlayerId(n))
        .filter(Objects::nonNull)
        .toList();
  }

  private static boolean atWarWithAMajorPower(final GameState data, final GamePlayer player) {
    return data.getPlayerList().getPlayers().stream()
        .anyMatch(m -> isMajorPower(m) && !m.equals(player) && m.isAtWar(player));
  }

  /**
   * An "also=A+B" argument: {@code major} is also at war with one of these, and {@code nation}
   * exists (e.g. Global War 1936 rule 15.4: "If Japan is at war with both China and a Major Power,
   * Dadao Aligns with Japan"; the Dadao Government exists once a warlord has joined it).
   */
  private static boolean alsoAtWar(
      final GameState data,
      final GamePlayer nation,
      final GamePlayer major,
      final List<String> args) {
    for (final String arg : args) {
      if (arg.startsWith("also=")) {
        return !Eliminations.isEliminated(data, nation)
            && players(data, Arrays.asList(arg.substring(5).split("\\+"))).stream()
                .anyMatch(major::isAtWar);
      }
    }
    return true;
  }

  private enum When {
    AT_ONCE,
    AFTER_COMBAT,
    TURN_START
  }

  private static boolean holds(
      final GameState data,
      final GamePlayer nation,
      final GamePlayer major,
      final Rule rule,
      final When when,
      final GamePlayer stepPlayer) {
    return switch (rule.condition()) {
      case "sharedEnemy" ->
          when == When.AT_ONCE
              && data.getPlayerList().getPlayers().stream()
                  .anyMatch(
                      m ->
                          isMajorPower(m)
                              && !m.equals(major)
                              && m.isAtWar(nation)
                              && m.isAtWar(major));
      case "atWar" ->
          when == When.AT_ONCE
              && atWarWithAMajorPower(data, major)
              && alsoAtWar(data, nation, major, rule.args())
              && (!rule.args().contains("uncontrolled")
                  || Control.controller(data, nation).isEmpty())
              && (!rule.args().contains("wonCampaign") || Campaign.won(data, nation));
      case "atWarWith" -> {
        final List<GamePlayer> p = players(data, rule.args());
        yield when == When.AT_ONCE
            && p.size() == 2
            && major.isAtWar(p.get(0))
            && (Alignment.hasSurrendered(p.get(1)) || NationFall.hasFallen(p.get(1)));
      }
      case "controlledAtWarWith" -> {
        final List<GamePlayer> p = players(data, rule.args());
        yield when == When.AT_ONCE
            && p.size() == 1
            && major.isAtWar(p.get(0))
            && Control.controller(data, nation).filter(major::equals).isPresent();
      }
      case "attacked" -> {
        final List<GamePlayer> listed = players(data, rule.args().subList(1, rule.args().size()));
        final String how = rule.args().get(0);
        // declaredBy: not when attacked without a declaration of war (a sphere of influence)
        final boolean by = "by".equals(how) || "declaredBy".equals(how);
        yield when == When.AFTER_COMBAT
            && stepPlayer.isAtWar(nation)
            && listed.contains(stepPlayer) == by
            && (!"declaredBy".equals(how)
                || PlayerAttachment.getDeclaredWarOn(stepPlayer).contains(nation));
      }
      case "warOn" -> {
        final List<GamePlayer> p = players(data, rule.args());
        yield when == When.AFTER_COMBAT
            && !p.isEmpty()
            && stepPlayer.equals(p.get(0))
            && p.subList(1, p.size()).stream().anyMatch(stepPlayer::isAtWar);
      }
      case "adjacentLandUnit" ->
          when == When.TURN_START
              && stepPlayer.equals(major)
              && Control.controller(data, nation)
                  .map(c -> rule.args().contains(c.getName()))
                  .orElse(true)
              && landUnitNextTo(data, major, nation);
      case "round" ->
          when == When.TURN_START
              && stepPlayer.equals(major)
              && data.getSequence().getRound() == Integer.parseInt(rule.args().get(0));
      case "possesses" ->
          when == When.AFTER_COMBAT
              && possesses(
                  data,
                  rule.args().get(0),
                  players(data, rule.args().subList(1, rule.args().size())));
      default -> false;
    };
  }

  /**
   * Whether the players possess all land zones of one of {@code groups}: groups split by ";", the
   * zones of a group by "+" (e.g. "London;Gibraltar+Lower Egypt").
   */
  private static boolean possesses(
      final GameState data, final String groups, final List<GamePlayer> players) {
    for (final String group : groups.split(";")) {
      final boolean all =
          java.util.Arrays.stream(group.split("\\+"))
              .map(n -> data.getMap().getTerritoryOrNull(n.trim()))
              .allMatch(t -> t != null && players.contains(t.getOwner()));
      if (all) {
        return true;
      }
    }
    return false;
  }

  private static boolean landUnitNextTo(
      final GameState data, final GamePlayer major, final GamePlayer nation) {
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater() || !t.isOwnedBy(nation)) {
        continue;
      }
      for (final Territory n : data.getMap().getNeighbors(t, Matches.territoryIsLand())) {
        if (n.anyUnitsMatch(
            Matches.unitIsOwnedBy(major)
                .and(Matches.unitIsLand())
                .and(Matches.unitIsNotInfrastructure()))) {
          return true;
        }
      }
    }
    return false;
  }

  private static void check(final IDelegateBridge bridge, final When when) {
    final GameData data = bridge.getData();
    final GamePlayer stepPlayer = bridge.getGamePlayer();
    if (stepPlayer == null && when != When.AT_ONCE) {
      return;
    }
    for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
      // the sides of a civil war Align only once they have won it (e.g. Global War 1936 rule 4.10:
      // Nationalist or Republican Spain)
      if (incorporated(data, nation) || (CivilWar.isSide(nation) && !CivilWar.won(nation))) {
        continue;
      }
      for (final Rule rule : rules(nation)) {
        final GamePlayer major = major(data, nation, rule);
        // nobody Aligns with a nation that has surrendered (rule 4.9: "If KMT has surrendered,
        // the warlord does not Align, but stays neutral")
        if (major != null
            && !major.isAtWar(nation)
            && !Alignment.hasSurrendered(major)
            && holds(data, nation, major, rule, when, stepPlayer)) {
          if ("attacked".equals(rule.condition()) || "warOn".equals(rule.condition())) {
            SphereOfInfluence.exemptAlignment(bridge, stepPlayer, nation);
          }
          align(bridge, nation, major, reason(rule, stepPlayer));
          break;
        }
      }
    }
  }

  private static String reason(final Rule rule, final GamePlayer stepPlayer) {
    return switch (rule.condition()) {
      case "sharedEnemy" -> "at war with the same Major Power as its controller";
      case "atWar", "atWarWith", "controlledAtWarWith" -> "at war";
      case "attacked", "warOn" ->
          "after the Combat Phase of " + (stepPlayer == null ? "" : stepPlayer.getName());
      case "adjacentLandUnit" -> "land units next to it";
      case "round" -> "the date";
      case "possesses" -> "the land zones possessed";
      default -> rule.condition();
    };
  }

  /**
   * Whether {@code nation}, attacked by {@code attacker}, would Align with a nation at war with it
   * (for the AI: e.g. a warlord attacked by CCP joins KMT, rule 4.9).
   */
  public static boolean alignsAgainst(
      final GameState data, final GamePlayer nation, final GamePlayer attacker) {
    for (final Rule rule : rules(nation)) {
      if (!"attacked".equals(rule.condition()) || rule.args().isEmpty()) {
        continue;
      }
      final String how = rule.args().get(0);
      final boolean by = "by".equals(how) || "declaredBy".equals(how);
      final List<GamePlayer> listed = players(data, rule.args().subList(1, rule.args().size()));
      final GamePlayer with = major(data, nation, rule);
      if (listed.contains(attacker) == by && with != null && with.isAtWar(attacker)) {
        return true;
      }
    }
    return false;
  }

  /** The Alignments that happen at once; after every change of relationships. */
  public static void atOnce(final IDelegateBridge bridge) {
    check(bridge, When.AT_ONCE);
  }

  /** The Alignments at the end of the step player's Combat Phase. */
  public static void afterCombat(final IDelegateBridge bridge) {
    check(bridge, When.AFTER_COMBAT);
  }

  /** At the beginning of a step: a Player Turn's Alignments, or the place step's choice. */
  public static void atStepStart(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GameStep step = data.getSequence().getStep();
    if (step == null || bridge.getGamePlayer() == null || !inUse(data)) {
      return;
    }
    if (GameStep.isPoliticsStepName(step.getName())) {
      check(bridge, When.TURN_START);
    } else if (GameStep.isPlaceStepName(step.getName())) {
      choose(bridge);
    }
  }

  /** Rule 4.7: the Major Power may Align one of the nations of its choice. */
  private static void choose(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer major = bridge.getGamePlayer();
    // the surrendered player and the number of place steps -> the nations
    final Map<List<String>, List<GamePlayer>> groups = new LinkedHashMap<>();
    for (final GamePlayer nation : data.getPlayerList().getPlayers()) {
      for (final Rule rule : rules(nation)) {
        if ("choice".equals(rule.condition()) && major.equals(major(data, nation, rule))) {
          groups.computeIfAbsent(rule.args(), k -> new ArrayList<>()).add(nation);
        }
      }
    }
    final PlayerAttachment pa = PlayerAttachment.get(major);
    if (groups.isEmpty() || pa == null) {
      return;
    }
    groups.forEach(
        (args, nations) -> {
          final GamePlayer surrendered = data.getPlayerList().getPlayerId(args.get(0));
          final int phases = pa.getAlignmentPhases();
          if (surrendered == null
              || !(Alignment.hasSurrendered(surrendered) || NationFall.hasFallen(surrendered))
              || phases >= Integer.parseInt(args.get(1))) {
            return;
          }
          bridge.addChange(
              ChangeFactory.attachmentPropertyChange(pa, phases + 1, "alignmentPhases"));
          final List<GamePlayer> open =
              nations.stream().filter(n -> !incorporated(data, n) && !major.isAtWar(n)).toList();
          if (open.isEmpty()) {
            return;
          }
          final int chosen =
              bridge
                  .getRemotePlayer(major)
                  .chooseAlignment(
                      major.getName()
                          + " may Align one of these nations ("
                          + (phases + 1)
                          + " of "
                          + args.get(1)
                          + " Place Units Phases since "
                          + surrendered.getName()
                          + " surrendered):",
                      open.stream().map(GamePlayer::getName).toList());
          if (chosen >= 0 && chosen < open.size()) {
            align(bridge, open.get(chosen), major, "chosen by " + major.getName());
          }
        });
  }

  /** {@code nation} Aligns with {@code major}: its land zones and units become the Major's. */
  public static void align(
      final IDelegateBridge bridge,
      final GamePlayer nation,
      final GamePlayer major,
      final String reason) {
    final GameData data = bridge.getData();
    final CompositeChange change = new CompositeChange();
    final List<Unit> all = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      final List<Unit> units = t.getMatches(Matches.unitIsOwnedBy(nation));
      if (!units.isEmpty()) {
        change.add(ChangeFactory.changeOwner(units, major, t));
        all.addAll(units);
      }
      if (!t.isWater() && t.isOwnedBy(nation)) {
        change.add(ChangeFactory.changeOwner(t, major));
      }
    }
    change.add(
        ChangeFactory.relationshipChange(
            nation,
            major,
            data.getRelationshipTracker().getRelationshipType(nation, major),
            Alignment.alliedType(data)));
    bridge
        .getHistoryWriter()
        .startEvent(
            nation.getName()
                + " Aligns with "
                + major.getName()
                + " ("
                + reason
                + "): its land zones and units become "
                + major.getName()
                + "'s",
            all);
    bridge.addChange(change);
    absorb(bridge, nation, major);
  }

  /**
   * The rest of "fully incorporated": the nation's units in hand (its build queue) and its PUs
   * become {@code major}'s (rule 4.11.3: "IPP collected by Vichy is added to the German income").
   * Units the major was sending it by Lend-lease stay its own; other Lend-lease is cancelled.
   */
  private static void absorb(
      final IDelegateBridge bridge, final GamePlayer nation, final GamePlayer major) {
    absorb(bridge, nation, major, true);
  }

  /**
   * {@code nation}'s units in hand become {@code major}'s, and its PUs, unless {@code keepPus} is
   * false: then they are lost to the bank. Lend-lease to it is cancelled.
   */
  static void absorb(
      final IDelegateBridge bridge,
      final GamePlayer nation,
      final GamePlayer major,
      final boolean keepPus) {
    final GameData data = bridge.getData();
    final CompositeChange change = new CompositeChange();
    final List<Unit> inHand = new ArrayList<>(nation.getUnits());
    if (!inHand.isEmpty()) {
      final List<Unit> theirs = new ArrayList<>();
      inHand.forEach(u -> theirs.addAll(u.getType().create(1, major)));
      change.add(ChangeFactory.removeUnits(nation, inHand));
      change.add(ChangeFactory.addUnits(major, theirs));
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              "In hand, now " + major.getName() + "'s: " + MyFormatter.unitsToTextNoOwner(theirs),
              theirs);
    }
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    final int amount = nation.getResources().getQuantity(pus);
    if (amount > 0) {
      change.add(ChangeFactory.changeResourcesChange(nation, pus, -amount));
      if (keepPus) {
        change.add(ChangeFactory.changeResourcesChange(major, pus, amount));
      }
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              keepPus
                  ? major.getName() + " gets its " + amount + MyFormatter.pluralize(" PU", amount)
                  : "Its " + amount + MyFormatter.pluralize(" PU", amount) + " are lost");
    }
    for (final Unit u : major.getUnitCollection()) {
      if (nation.equals(u.getLendLeaseTo()) && !CivilWar.isWaitingCondorLegion(major, u)) {
        change.add(ChangeFactory.unitPropertyChange(u, null, Unit.PropertyName.LEND_LEASE_TO));
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
    final CompositeChange cancelled = CivilWar.cancelLendLease(bridge, Set.of(nation));
    if (!cancelled.isEmpty()) {
      bridge.addChange(cancelled);
    }
  }

  /** Of the nations named, the one whose land zones produce the most (the AI's choice). */
  public static Optional<GamePlayer> largest(final GameState data, final List<String> names) {
    return players(data, names).stream()
        .max(
            java.util.Comparator.comparingInt(
                n ->
                    data.getMap().getTerritories().stream()
                        .filter(t -> t.isOwnedBy(n))
                        .mapToInt(
                            t ->
                                games.strategy.triplea.attachments.TerritoryAttachment.get(t)
                                    .map(a -> a.getProduction())
                                    .orElse(0))
                        .sum()));
  }
}
