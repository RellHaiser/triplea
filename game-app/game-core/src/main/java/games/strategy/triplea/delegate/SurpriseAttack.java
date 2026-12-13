package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Surprise Attack (Global War 1936 rule 15.4), a special ability of kind "surpriseAttack" ({@link
 * Abilities}): "Japan may, as a DoW, make one surprise attack on one land or sea zone (or one sea
 * zone subsequently followed by an amphibious assault on an adjacent land zone, with "Surprise
 * Attack" for both) the first time it declares war on an Allies' Major Power. In this zone, all
 * Japanese aircraft gain first strike. All Enemy units receive a -1 defense on the first round of
 * combat. Scrambling is not allowed into combat subject to a surprise attack (refer to 10.4). If
 * the surprise attack is used on a port attack (refer to 10.6.4), the inherent facility
 * Anti-aircraft Artillery does not get to defend. If the surprise attack is used to attack a city
 * land zone, combat is not limited to three rounds of combat. Japanese ships and aircraft on
 * Carriers gain +1 combat movement bonus to reach this zone. This movement bonus is cumulative with
 * other movement bonuses."
 *
 * <p>Fields: "against" (the nations whose first declaration of war gives it: the Allies' Major
 * Powers), "defense" (the Enemy units' -1, given as 1) and "movement" (+1).
 *
 * <ul>
 *   <li>The first time the nation declares war on one of "against", in its own Player Turn before
 *       its battles, it names the zone (the user's reading, 2026-12-12), and if that is a sea zone,
 *       may name an adjacent land zone for the amphibious assault; or declines. Recorded as
 *       abilitiesUsed "name=round|zone[|land zone]", or "name=none" when declined or when that
 *       declaration is made at another time. It applies in that Player Turn only.
 *   <li>The zones offered: those with units of, or land zones possessed by, the nations it has just
 *       declared war on; for the landing, the adjacent land zones with units of, or possessed by, a
 *       nation it is at war with.
 *   <li>In the zones, in the nation's battles of that Player Turn: its aircraft have first strike
 *       on the first round (also against Destroyers, my reading: the rule gives aircraft first
 *       strike without exception); Enemy units have -"defense" on the first round, outside rule
 *       0.5's highest penalty; no scrambling; a port attack's facility does not fire anti-aircraft;
 *       a land zone's battle round limit (cities) does not apply.
 *   <li>Its ships, and its aircraft that started the phase at sea (on Carriers), have +"movement"
 *       for a combat move that ends in one of the zones.
 * </ul>
 */
@UtilityClass
public final class SurpriseAttack {

  public static final String KIND = "surpriseAttack";

  private static List<Ability> abilities(final @Nullable GamePlayer player) {
    final PlayerAttachment pa = player == null ? null : PlayerAttachment.get(player);
    if (pa == null || pa.getAbility().stream().noneMatch(e -> e.contains("kind=" + KIND))) {
      return List.of();
    }
    return Abilities.of(player, KIND);
  }

  private static @Nullable GamePlayer stepPlayer(final GameState data) {
    final GameStep step = data.getSequence().getStep();
    return step == null ? null : step.getPlayerId();
  }

  /** The zones of the nation's Surprise Attack in this Player Turn (empty if none). */
  public static List<String> zones(final GameState data, final Ability a) {
    final Optional<String> recorded = Abilities.recorded(a.nation(), a.name());
    if (recorded.isEmpty() || !a.nation().equals(stepPlayer(data))) {
      return List.of();
    }
    final String[] parts = recorded.get().split("\\|");
    if (parts.length < 2
        || !parts[0].matches("\\d+")
        || Integer.parseInt(parts[0]) != data.getSequence().getRound()) {
      return List.of();
    }
    return List.of(parts).subList(1, parts.length);
  }

  /** The Surprise Attack of the step's player that applies in {@code t} now, if any. */
  private static Optional<Ability> in(final GameState data, final @Nullable Territory t) {
    if (t == null) {
      return Optional.empty();
    }
    return abilities(stepPlayer(data)).stream()
        .filter(a -> zones(data, a).contains(t.getName()))
        .findFirst();
  }

  /** Whether {@code t} is a zone of a Surprise Attack now (no scrambling into its battles). */
  public static boolean noScramble(final GameState data, final @Nullable Territory t) {
    return in(data, t).isPresent();
  }

  /**
   * Whether a port attack is the Surprise Attack (either zone is its): the facility does not fire
   * anti-aircraft and there is no scrambling.
   */
  public static boolean inPortAttack(
      final GameState data, final Territory battleSite, final Territory land) {
    return in(data, battleSite).isPresent() || in(data, land).isPresent();
  }

  /** Whether a battle the step's player fights in {@code battleSite} has no round limit. */
  public static boolean noRoundLimit(
      final GameState data, final Territory battleSite, final GamePlayer attacker) {
    return attacker.equals(stepPlayer(data)) && in(data, battleSite).isPresent();
  }

  /** Whether {@code unit} is an aircraft of the nation in a zone of its Surprise Attack now. */
  public static boolean firstStrike(final Unit unit) {
    if (!unit.getUnitAttachment().isAir()) {
      return false;
    }
    final GameState data = unit.getData();
    for (final Ability a : abilities(unit.getOwner())) {
      for (final String name : zones(data, a)) {
        final Territory t = data.getMap().getTerritoryOrNull(name);
        if (t != null && t.getUnitCollection().contains(unit)) {
          return true;
        }
      }
    }
    return false;
  }

  /** The defense the Enemy {@code unit} loses in {@code battleSite} in {@code round}. */
  public static int defensePenalty(
      final Unit unit, final @Nullable Territory battleSite, final int round) {
    if (battleSite == null || round != 1) {
      return 0;
    }
    final GameState data = unit.getData();
    return in(data, battleSite)
        .filter(a -> data.getRelationshipTracker().isAtWar(a.nation(), unit.getOwner()))
        .map(a -> a.integer("defense"))
        .orElse(0);
  }

  /**
   * The movement {@code unit} gains for {@code route} (Matches.unitHasEnoughMovementForRoute): a
   * ship of the nation, or its aircraft that started the phase at sea, on a combat move ending in a
   * zone of its Surprise Attack.
   */
  public static int movementBonus(
      final Unit unit, final Route route, final Supplier<Territory> phaseStart) {
    final GameState data = unit.getData();
    final GameStep step = data.getSequence().getStep();
    if (step == null || step.isNonCombat() || !unit.getOwner().equals(step.getPlayerId())) {
      return 0;
    }
    final boolean eligible =
        unit.getUnitAttachment().isSea()
            || (unit.getUnitAttachment().isAir() && phaseStart.get().isWater());
    if (!eligible) {
      return 0;
    }
    return in(data, route.getEnd()).map(a -> a.integer("movement")).orElse(0);
  }

  /**
   * After {@code player} has declared war on {@code declaredOn} (PoliticsDelegate): the first time
   * on one of "against", it names the zone(s), in its own Player Turn before its battles.
   *
   * @return the change recording it, for the caller to make (a move undoes it)
   */
  static Change afterDeclaration(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Collection<GamePlayer> declaredOn) {
    final GameData data = bridge.getData();
    final CompositeChange change = new CompositeChange();
    for (final Ability a : abilities(player)) {
      if (Abilities.recorded(player, a.name()).isPresent()) {
        continue;
      }
      final List<GamePlayer> against =
          declaredOn.stream().filter(p -> a.list("against").contains(p.getName())).toList();
      if (against.isEmpty()) {
        continue;
      }
      if (!beforeBattles(data, player)) {
        change.add(Abilities.recordChange(player, a.name(), "none"));
        bridge
            .getHistoryWriter()
            .addChildToEvent(
                player.getName()
                    + " declares war outside its Player Turn's movement: no "
                    + a.name());
        continue;
      }
      final List<Territory> options =
          data.getMap().getTerritories().stream()
              .filter(
                  t ->
                      t.anyUnitsMatch(Matches.unitIsOwnedByAnyOf(against))
                          || (!t.isWater() && against.contains(t.getOwner())))
              .sorted(Comparator.comparing(Territory::getName))
              .toList();
      final Player remote = bridge.getRemotePlayer(player);
      final Territory zone =
          options.isEmpty() || remote == null
              ? null
              : remote.chooseCivilWarZone(
                  player,
                  CivilWarChoice.SURPRISE_ATTACK,
                  player.getName()
                      + " declares war: choose the zone of its "
                      + a.name()
                      + " (Cancel: none)",
                  options);
      if (zone == null || !options.contains(zone)) {
        change.add(Abilities.recordChange(player, a.name(), "none"));
        bridge.getHistoryWriter().addChildToEvent(player.getName() + " makes no " + a.name());
        continue;
      }
      Territory landing = null;
      if (zone.isWater()) {
        final List<Territory> lands =
            data.getMap().getNeighbors(zone).stream()
                .filter(t -> !t.isWater())
                .filter(
                    t ->
                        data.getRelationshipTracker().isAtWar(player, t.getOwner())
                            || t.anyUnitsMatch(Matches.enemyUnit(player)))
                .sorted(Comparator.comparing(Territory::getName))
                .toList();
        final Territory chosen =
            lands.isEmpty()
                ? null
                : remote.chooseCivilWarZone(
                    player,
                    CivilWarChoice.SURPRISE_LANDING,
                    a.name()
                        + " in "
                        + zone.getName()
                        + ": the land zone of an amphibious assault with it (Cancel: none)",
                    lands);
        landing = chosen != null && lands.contains(chosen) ? chosen : null;
      }
      final List<String> parts = new ArrayList<>();
      parts.add(String.valueOf(data.getSequence().getRound()));
      parts.add(zone.getName());
      if (landing != null) {
        parts.add(landing.getName());
      }
      change.add(Abilities.recordChange(player, a.name(), String.join("|", parts)));
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              player.getName()
                  + " makes its "
                  + a.name()
                  + " in "
                  + zone.getName()
                  + (landing == null ? "" : " and " + landing.getName()));
    }
    return change;
  }

  /**
   * The AI's zone: the one with the most valuable units of the nations it declares war on (attack
   * plus defense, by hit points) that its ships or aircraft are within 2 zones of; none if it has
   * no ship or aircraft that near any of them.
   */
  public static @Nullable Territory aiZone(
      final GameState data, final GamePlayer player, final List<Territory> options) {
    Territory best = null;
    int bestValue = 0;
    for (final Territory t : options) {
      final boolean near =
          t.anyUnitsMatch(
                  Matches.unitIsOwnedBy(player).and(Matches.unitIsSea().or(Matches.unitIsAir())))
              || data.getMap().getNeighbors(t, 2).stream()
                  .anyMatch(
                      n ->
                          n.anyUnitsMatch(
                              Matches.unitIsOwnedBy(player)
                                  .and(Matches.unitIsSea().or(Matches.unitIsAir()))));
      if (!near) {
        continue;
      }
      final int value =
          t.getUnitCollection().stream()
              .filter(u -> data.getRelationshipTracker().isAtWar(player, u.getOwner()))
              .mapToInt(
                  u ->
                      (u.getUnitAttachment().getAttack(u.getOwner())
                              + u.getUnitAttachment().getDefense(u.getOwner()))
                          * Math.max(1, u.getUnitAttachment().getHitPoints()))
              .sum();
      if (value > bestValue) {
        best = t;
        bestValue = value;
      }
    }
    return best;
  }

  /** Whether it is {@code player}'s Player Turn, up to the end of its combat movement. */
  private static boolean beforeBattles(final GameState data, final GamePlayer player) {
    final GameStep step = data.getSequence().getStep();
    if (step == null || !player.equals(step.getPlayerId())) {
      return false;
    }
    final String name = step.getName();
    return name.endsWith("Politics")
        || name.endsWith("Purchase")
        || name.endsWith("Tech")
        || name.endsWith("TechActivation")
        || (name.endsWith("CombatMove") && !step.isNonCombat());
  }
}
