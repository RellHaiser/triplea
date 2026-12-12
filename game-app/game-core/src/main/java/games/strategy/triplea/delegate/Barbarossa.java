package games.strategy.triplea.delegate;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameSequence;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import games.strategy.triplea.delegate.battle.BattleTracker;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Operation Barbarossa (rule 15.1), a special ability of kind "barbarossa" ({@link Abilities}):
 * "Once per game, if Germany declares war on USSR, in the subsequent German Combat Phase, all
 * German land and air units get +1 attack against Soviet units and all Soviet units get -1 defense
 * on all rounds of combat and subsequent blitzes. USSR may not attack more than one
 * German-possessed land zone on its next Player Turn following this combat phase. (Note: Germany
 * can not use this special ability if USSR declares war first)."
 *
 * <p>Fields: "against" (the nation, USSR), "attack" (+1), "defense" (-1, given as 1) and "limit"
 * (the land zones of the nation it may attack on its next Player Turn, 1).
 *
 * <ul>
 *   <li>It applies in the nation's first Player Turn whose Combat Phase follows its declaration of
 *       war on "against" (PlayerAttachment declaredWarOn), unless "against" had declared war on it.
 *       The round is recorded (abilitiesUsed "name=round") at the start of that turn's battle step;
 *       until then it applies in the nation's turn as soon as war is declared (screening battles,
 *       the AI's planning).
 *   <li>The +1 is for the nation's land and air units in any battle with defenders of "against"
 *       (the user's reading, 2026-12-12); the -1 for the defending units of "against". Rule 0.5:
 *       both add to the highest bonus and penalty; a value never goes below 1, and a unit without a
 *       value is not modified.
 *   <li>The limit: in the first Player Turn of "against" after that battle step, it may attack at
 *       most "limit" of the land zones the nation possessed at the start of its combat move
 *       (recorded as "name#zones=round|zone|zone..."). A zone is attacked when a combat move ends
 *       in it, or land units pass through it (blitz).
 * </ul>
 */
@UtilityClass
public final class Barbarossa {

  public static final String KIND = "barbarossa";

  private static @Nullable GamePlayer against(final GameState data, final Ability a) {
    final String name = a.get("against");
    return name == null ? null : data.getPlayerList().getPlayerId(name);
  }

  private static boolean declared(final Ability a, final GamePlayer against) {
    return PlayerAttachment.getDeclaredWarOn(a.nation()).contains(against)
        && !PlayerAttachment.getDeclaredWarOn(against).contains(a.nation());
  }

  private static Optional<Integer> round(final Ability a) {
    return Abilities.recorded(a.nation(), a.name()).map(Integer::parseInt);
  }

  private static @Nullable GamePlayer stepPlayer(final GameState data) {
    final GameStep step = data.getSequence().getStep();
    return step == null ? null : step.getPlayerId();
  }

  /** Whether {@code a} applies to the battles of the current step. */
  static boolean active(final GameState data, final Ability a) {
    final GamePlayer against = against(data, a);
    if (against == null
        || !a.nation().equals(stepPlayer(data))
        || !data.getRelationshipTracker().isAtWar(a.nation(), against)) {
      return false;
    }
    final Optional<Integer> round = round(a);
    return round.isPresent() ? round.get() == data.getSequence().getRound() : declared(a, against);
  }

  private static boolean landOrAir(final Unit u) {
    return Matches.unitIsLand().test(u) || Matches.unitIsAir().test(u);
  }

  /** The attack bonus of {@code unit} against {@code defenders}. */
  public static int attackBonus(final Unit unit, final Collection<Unit> defenders) {
    final GamePlayer owner = unit.getOwner();
    final PlayerAttachment pa = PlayerAttachment.get(owner);
    if (pa == null || pa.getAbility().isEmpty() || !landOrAir(unit)) {
      return 0;
    }
    final GameState data = unit.getData();
    for (final Ability a : Abilities.of(owner, KIND)) {
      final GamePlayer against = against(data, a);
      if (against != null
          && defenders.stream().anyMatch(Matches.unitIsOwnedBy(against))
          && active(data, a)) {
        return a.integer("attack");
      }
    }
    return 0;
  }

  /** The defense penalty (a positive number) of {@code unit} against {@code attackers}. */
  public static int defensePenalty(final Unit unit, final Collection<Unit> attackers) {
    final GameState data = unit.getData();
    final Set<GamePlayer> owners = new LinkedHashSet<>();
    attackers.forEach(u -> owners.add(u.getOwner()));
    for (final GamePlayer p : owners) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa == null || pa.getAbility().isEmpty()) {
        continue;
      }
      for (final Ability a : Abilities.of(p, KIND)) {
        if (unit.getOwner().equals(against(data, a)) && active(data, a)) {
          return a.integer("defense");
        }
      }
    }
    return 0;
  }

  /** The start of every step: the round is recorded when the nation's battle step begins. */
  static void atStepStart(final IDelegateBridge bridge) {
    final GameState data = bridge.getData();
    final GameStep step = data.getSequence().getStep();
    if (step == null) {
      return;
    }
    for (final Ability a : Abilities.all(data, KIND)) {
      final GamePlayer against = against(data, a);
      if (against == null) {
        continue;
      }
      if (a.nation().equals(step.getPlayerId())
          && GameStep.isBattleStepName(step.getName())
          && round(a).isEmpty()
          && active(data, a)) {
        final int round = data.getSequence().getRound();
        Abilities.record(bridge, a.nation(), a.name(), String.valueOf(round));
        bridge
            .getHistoryWriter()
            .startEvent(
                a.nation().getName()
                    + " uses "
                    + a.name()
                    + ": its land and air units get +"
                    + a.integer("attack")
                    + " attack against "
                    + against.getName()
                    + " units, and "
                    + against.getName()
                    + " units get -"
                    + a.integer("defense")
                    + " defense, in this Combat Phase");
      }
      if (against.equals(step.getPlayerId())
          && GameStep.isCombatMoveStepName(step.getName())
          && a.integer("limit") > 0
          && limitedTurn(data, a)) {
        final int round = data.getSequence().getRound();
        final String key = a.name() + "#zones";
        final boolean recorded =
            Abilities.recorded(a.nation(), key)
                .map(v -> v.startsWith(round + "|") || v.equals(String.valueOf(round)))
                .orElse(false);
        if (!recorded) {
          final List<String> parts = new ArrayList<>();
          parts.add(String.valueOf(round));
          for (final Territory t : data.getMap().getTerritories()) {
            if (!t.isWater() && t.isOwnedBy(a.nation())) {
              parts.add(t.getName());
            }
          }
          Abilities.record(bridge, a.nation(), key, String.join("|", parts));
          bridge
              .getHistoryWriter()
              .startEvent(
                  against.getName()
                      + " may attack at most "
                      + a.integer("limit")
                      + " "
                      + a.nation().getName()
                      + "-possessed land zone this Player Turn ("
                      + a.name()
                      + ")");
        }
      }
    }
  }

  /**
   * Whether the current step is in the first Player Turn of "against" after the nation's battle
   * step of the round recorded.
   */
  private static boolean limitedTurn(final GameState data, final Ability a) {
    final Optional<Integer> round = round(a);
    final GamePlayer against = against(data, a);
    if (round.isEmpty() || against == null || !against.equals(stepPlayer(data))) {
      return false;
    }
    final GameSequence sequence = data.getSequence();
    int battle = -1;
    int move = -1;
    for (int i = 0; i < sequence.size(); i++) {
      final GameStep s = sequence.getStep(i);
      if (battle < 0
          && a.nation().equals(s.getPlayerId())
          && GameStep.isBattleStepName(s.getName())) {
        battle = i;
      }
      if (move < 0
          && against.equals(s.getPlayerId())
          && GameStep.isCombatMoveStepName(s.getName())) {
        move = i;
      }
    }
    if (battle < 0 || move < 0) {
      return false;
    }
    final int limited = move > battle ? round.get() : round.get() + 1;
    return sequence.getRound() == limited;
  }

  /** The Barbarossa that limits {@code player}'s attacks in the current step, if any. */
  public static Optional<Ability> limiting(final GameState data, final GamePlayer player) {
    return Abilities.all(data, KIND).stream()
        .filter(a -> player.equals(against(data, a)) && a.integer("limit") > 0)
        .filter(a -> limitedTurn(data, a))
        .findFirst();
  }

  /** The land zones the nation possessed at the start of the limited combat move. */
  public static Set<Territory> limitedZones(final GameState data, final Ability a) {
    final Set<Territory> out = new LinkedHashSet<>();
    final String value = Abilities.recorded(a.nation(), a.name() + "#zones").orElse("");
    final String[] parts = value.split("\\|");
    if (parts.length == 0 || !parts[0].equals(String.valueOf(data.getSequence().getRound()))) {
      // not recorded yet this turn: the zones it possesses now
      for (final Territory t : data.getMap().getTerritories()) {
        if (!t.isWater() && t.isOwnedBy(a.nation())) {
          out.add(t);
        }
      }
      return out;
    }
    for (int i = 1; i < parts.length; i++) {
      final Territory t = data.getMap().getTerritoryOrNull(parts[i]);
      if (t != null) {
        out.add(t);
      }
    }
    return out;
  }

  /** The zones of {@code zones} (the nation's at the start of the turn) already attacked. */
  public static Set<Territory> attacked(
      final GameData data, final GamePlayer nation, final Set<Territory> zones) {
    final BattleTracker tracker = MoveDelegate.getBattleTracker(data);
    final Set<Territory> out = new LinkedHashSet<>();
    for (final Territory t : zones) {
      if (!t.isOwnedBy(nation)
          || tracker.wasConquered(t)
          || tracker.wasBattleFought(t)
          || tracker.getPendingBattleSitesWithoutBombing().contains(t)
          || tracker.getPendingBattleSitesWithBombing().contains(t)) {
        out.add(t);
      }
    }
    return out;
  }

  /** The zones of {@code zones} a move attacks. */
  public static Set<Territory> attackedBy(
      final Collection<Unit> units, final Route route, final Set<Territory> zones) {
    final Set<Territory> out = new LinkedHashSet<>();
    if (zones.contains(route.getEnd())) {
      out.add(route.getEnd());
    }
    if (units.stream().anyMatch(Matches.unitIsLand())) {
      for (final Territory t : route.getMiddleSteps()) {
        if (zones.contains(t)) {
          out.add(t);
        }
      }
    }
    return out;
  }

  /** Why {@code player} may not make this combat move, or null. */
  public static @Nullable String moveError(
      final GameData data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    final Optional<Ability> limiting = limiting(data, player);
    if (limiting.isEmpty() || route.numberOfSteps() == 0) {
      return null;
    }
    final Ability a = limiting.get();
    final Set<Territory> zones = limitedZones(data, a);
    final Set<Territory> attacked = attacked(data, a.nation(), zones);
    attacked.addAll(attackedBy(units, route, zones));
    if (attacked.size() <= a.integer("limit")) {
      return null;
    }
    return player.getName()
        + " may not attack more than "
        + a.integer("limit")
        + " "
        + a.nation().getName()
        + "-possessed land zone this Player Turn ("
        + a.name()
        + ")";
  }
}
