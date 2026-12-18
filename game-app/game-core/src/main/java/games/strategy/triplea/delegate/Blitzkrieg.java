package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import games.strategy.triplea.delegate.battle.BattleDelegate;
import games.strategy.triplea.delegate.battle.BattleTracker;
import games.strategy.triplea.delegate.battle.ScrambleLogic;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Blitzkrieg (rule 15.1), a special ability of kind "blitzkrieg" ({@link Abilities}): "Once per
 * game, and prior to July, 1941, all German land and air units may make an additional sequence of
 * combat movement, combat (including blitz) and non-combat movement. The second sequence of attacks
 * takes place immediately after the end of the first non-combat movement. All participating land
 * and air units have their movement allowance reset after the first sequence. In the second
 * sequence, land units may not combat move or non-combat move through just captured land zones.
 * Units with blitz may use this ability both sequences if possible. Attacking vehicle-class units
 * do not suffer -2 attack penalty when attacking cities. On the turn Blitzkrieg is used, Strategic
 * Rail Movement only occurs during the second sequence of non-combat movement."
 *
 * <p>Fields: "before" (the first round it may no longer be used in: 11, July 1941) and
 * "noPenaltyIn" (territory effects whose attack modifiers the nation's units do without that Player
 * Turn: the city's -2 for vehicles).
 *
 * <ul>
 *   <li>The nation decides at the start of its first Combat Movement (the user's reading,
 *       2026-12-12), so the cities' penalty is lifted in both sequences; the round is recorded
 *       (abilitiesUsed "name=round").
 *   <li>The second sequence is the nation's steps with the step property "blitzkrieg", after its
 *       Non-combat Movement; they are skipped unless it uses Blitzkrieg that Player Turn. Unit
 *       state is reset at the end of the first Non-combat Movement as at the end of any, so every
 *       unit has its full movement again; the nation's units that had moved are marked (Unit
 *       movedEarlier). Units on both sides may fight in a battle of each sequence (rule 10.1).
 *   <li>In the second sequence the nation's ships, and the land units aboard them, do not move, and
 *       its land units do not go by sea (the user's reading). Its land units may not pass through
 *       the land zones captured before it (recorded as "name#captured=round|zone|zone..."); they
 *       may start or end a move there.
 *   <li>Strategic Rail Movement: none in the first Non-combat Movement; in the second only for
 *       units that moved in neither sequence (the user's reading).
 * </ul>
 */
@UtilityClass
public final class Blitzkrieg {

  public static final String KIND = "blitzkrieg";

  /** The step property of the second sequence's steps. */
  public static final String STEP_PROPERTY = "blitzkrieg";

  /** Whether {@code step} belongs to a second sequence. */
  public static boolean isSecondSequence(final GameStep step) {
    return Boolean.parseBoolean(step.getProperties().getProperty(STEP_PROPERTY));
  }

  /** Whether the current step belongs to a second sequence. */
  public static boolean isSecondSequence(final GameState data) {
    return data.getSequence().size() > 0 && isSecondSequence(data.getSequence().getStep());
  }

  private static Optional<Ability> ability(final @Nullable GamePlayer nation) {
    return Abilities.of(nation, KIND).stream().findFirst();
  }

  private static @Nullable GamePlayer stepPlayer(final GameState data) {
    return data.getSequence().size() > 0 ? data.getSequence().getStep().getPlayerId() : null;
  }

  /** Whether {@code nation} uses Blitzkrieg in this round's Player Turn. */
  public static boolean usedThisTurn(final GameState data, final @Nullable GamePlayer nation) {
    return ability(nation)
        .flatMap(a -> Abilities.recorded(a.nation(), a.name()))
        .map(r -> Integer.parseInt(r) == data.getSequence().getRound())
        .orElse(false);
  }

  /** Whether {@code step} is skipped: a second sequence's step in a Player Turn without it. */
  public static boolean skips(final GameState data, final GameStep step) {
    return isSecondSequence(step) && !usedThisTurn(data, step.getPlayerId());
  }

  /** Whether {@code nation} may still use it. */
  public static boolean available(final GameState data, final GamePlayer nation) {
    return ability(nation)
        .filter(a -> Abilities.recorded(nation, a.name()).isEmpty())
        .filter(a -> data.getSequence().getRound() < a.integer("before"))
        .isPresent();
  }

  /** The start of {@code player}'s first Combat Movement: it decides whether to use it. */
  static void atCombatMoveStart(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    if (!available(data, player)) {
      return;
    }
    final Ability a = ability(player).orElseThrow();
    final Player remote = bridge.getRemotePlayer(player);
    final String question =
        player.getName().replace('_', ' ')
            + ": use "
            + a.name()
            + " this Player Turn? Its land and air units make a second sequence of combat"
            + " movement, combat and non-combat movement (once per game).";
    if (remote == null || !remote.useAbility(player, KIND, question)) {
      return;
    }
    Abilities.record(bridge, player, a.name(), String.valueOf(data.getSequence().getRound()));
    final List<String> lifted = a.list("noPenaltyIn");
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " uses "
                + a.name()
                + ": its land and air units make a second sequence of combat movement, combat"
                + " and non-combat movement this Player Turn"
                + (lifted.isEmpty()
                    ? ""
                    : ", attacking without the penalties of " + String.join(", ", lifted))
                + "; Strategic Rail Movement only in the second non-combat movement");
  }

  /**
   * {@code player}'s units that have moved this Player Turn, at the end of the first sequence of a
   * Blitzkrieg turn (before unit state is reset); none otherwise.
   */
  static List<Unit> firstSequenceMovers(final GameState data, final GamePlayer player) {
    if (isSecondSequence(data) || !usedThisTurn(data, player)) {
      return List.of();
    }
    return data.getUnits().getUnits().stream()
        .filter(u -> u.isOwnedBy(player) && u.getAlreadyMoved().signum() != 0)
        .toList();
  }

  /** Marks {@code units} as having moved in the first sequence, after unit state is reset. */
  static void markMovedEarlier(final IDelegateBridge bridge, final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    units.forEach(
        u ->
            change.add(ChangeFactory.unitPropertyChange(u, true, Unit.PropertyName.MOVED_EARLIER)));
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  /**
   * The start of the second sequence's Combat Movement: the land zones captured so far are
   * recorded, the ships and the land units aboard them stay, and scrambling aircraft may scramble
   * again.
   */
  static void startSecondSequence(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final Ability a = ability(player).orElse(null);
    if (a == null) {
      return;
    }
    final BattleTracker tracker = data.getBattleDelegate().getBattleTracker();
    final String captured =
        tracker.getConquered().stream()
            .filter(t -> !t.isWater())
            .map(Territory::getName)
            .sorted()
            .map(n -> "|" + n)
            .collect(Collectors.joining());
    Abilities.record(
        bridge, player, a.name() + "#captured", data.getSequence().getRound() + captured);
    final List<Unit> staying =
        data.getUnits().getUnits().stream()
            .filter(u -> u.isOwnedBy(player))
            .filter(
                u ->
                    Matches.unitIsSea().test(u)
                        || (u.getTransportedBy() != null
                            && Matches.unitIsSea().test(u.getTransportedBy())))
            .filter(Matches.unitHasMovementLeft())
            .toList();
    if (!staying.isEmpty()) {
      bridge.addChange(ChangeFactory.markNoMovementChange(staying));
    }
    if (ScrambleLogic.isByBase(data)) {
      BattleDelegate.resetMaxScrambleCount(bridge);
    }
  }

  private static Set<String> captured(final GameState data, final GamePlayer player) {
    return ability(player)
        .flatMap(a -> Abilities.recorded(player, a.name() + "#captured"))
        .map(v -> v.split("\\|"))
        .filter(parts -> parts[0].equals(String.valueOf(data.getSequence().getRound())))
        .map(parts -> Set.copyOf(Arrays.asList(parts).subList(1, parts.length)))
        .orElse(Set.of());
  }

  /**
   * Whether {@code player}'s units may move from {@code t} into enemy land zones although it was
   * conquered this turn: in the second sequence, a land zone captured in the first, with no enemy
   * units left (rule 15.1: the units' movement is reset, and they may start a move there, only not
   * pass through it). Otherwise a zone conquered this turn holds its units back (MoveValidator's
   * "Cannot blitz out of a battle"), and the second sequence could not go on from the first.
   */
  public static boolean mayLeaveCaptured(
      final GameState data, final GamePlayer player, final Territory t) {
    return !t.isWater()
        && inSecondSequence(data, player)
        && captured(data, player).contains(t.getName())
        && !t.getUnitCollection().anyMatch(Matches.enemyUnit(player));
  }

  private static boolean inSecondSequence(final GameState data, final GamePlayer player) {
    return isSecondSequence(data) && player.equals(stepPlayer(data)) && usedThisTurn(data, player);
  }

  /** Whether {@code player}'s land units may not pass through {@code t} now. */
  public static boolean closedToLandPassage(final GamePlayer player, final Territory t) {
    final GameState data = player.getData();
    return !t.isWater()
        && inSecondSequence(data, player)
        && captured(data, player).contains(t.getName());
  }

  /** Why {@code units} may not move along {@code route} in the second sequence, if they may not. */
  public static @Nullable String moveError(
      final GameState data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route) {
    if (!inSecondSequence(data, player)
        || units.stream().noneMatch(Matches.unitIsLand())
        || units.stream().anyMatch(Matches.unitIsAirTransport())) {
      return null;
    }
    if (route.getAllTerritories().stream().anyMatch(Territory::isWater)) {
      return "In the second sequence of Blitzkrieg land units do not go by sea (rule 15.1)";
    }
    final Set<String> captured = captured(data, player);
    final Optional<Territory> through =
        route.getMiddleSteps().stream().filter(t -> captured.contains(t.getName())).findFirst();
    return through
        .map(
            t ->
                "In the second sequence of Blitzkrieg land units may not pass through "
                    + t.getName()
                    + ", just captured (rule 15.1)")
        .orElse(null);
  }

  /** Whether {@code player}'s units may not move by rail now: the first sequence of its turn. */
  public static boolean holdsRail(final GameState data, final GamePlayer player) {
    return usedThisTurn(data, player) && !isSecondSequence(data);
  }

  /**
   * {@code effects} without those whose attack modifiers {@code unit} does without: in its owner's
   * Blitzkrieg turn, those named by "noPenaltyIn".
   */
  public static Collection<TerritoryEffect> attackEffects(
      final Unit unit, final Collection<TerritoryEffect> effects) {
    final GamePlayer owner = unit.getOwner();
    final PlayerAttachment pa = PlayerAttachment.get(owner);
    if (effects.isEmpty() || pa == null || pa.getAbility().isEmpty()) {
      return effects;
    }
    final GameState data = unit.getData();
    final Optional<Ability> a = ability(owner);
    if (a.isEmpty() || !owner.equals(stepPlayer(data)) || !usedThisTurn(data, owner)) {
      return effects;
    }
    final List<String> lifted = a.get().list("noPenaltyIn");
    return effects.stream().filter(e -> !lifted.contains(e.getName())).toList();
  }
}
