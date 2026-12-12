package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Control of Minor Powers (Global War 1936 rule 4.5), in use when the game property "Control
 * Relationship" names a relationship type:
 *
 * <ul>
 *   <li>A nation with PlayerAttachment controlledBy ("Alliance:Major:Major...") that a Major Power
 *       (PlayerAttachment majorPower) of that Alliance is at war with comes under the Control of
 *       one of those Major Powers at the end of the Attacker's Combat Phase: the one whose Home
 *       Country is nearest the nation's land zones, counting borders by land or sea, measured then;
 *       the first listed at the same distance. It and its controller then have the Control
 *       relationship type. Major Powers that have surrendered or are at war with the nation are
 *       left out. Control does not change afterwards.
 *   <li>Until then, in the Attacker's turn, the Major Power that will gain Control makes the
 *       nation's decisions in battle; afterwards its controller makes them.
 *   <li>The controller plays the nation's own steps: those with the GameStep property controlledBy
 *       naming it. They are skipped while the nation has no or another controller.
 *   <li>The controller traces Supply Paths through the nation's land zones and naval facilities;
 *       the relationship type's attachment lets its aircraft fly over them.
 * </ul>
 *
 * <p>The controlled nation's units move and fight as its own: it is at war only with those it was
 * at war with, and it may not declare war (it has no political actions).
 */
public final class Control {
  private Control() {}

  @Nullable
  private static RelationshipType type(final GameState data) {
    final String name = Properties.getControlRelationship(data.getProperties());
    return name.isEmpty() ? null : data.getRelationshipTypeList().getRelationshipType(name);
  }

  public static boolean inUse(final GameState data) {
    return type(data) != null;
  }

  private static List<String> controlledBy(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa == null ? List.of() : pa.getControlledBy();
  }

  /** The Major Power that Controls {@code player}, if any. */
  public static Optional<GamePlayer> controller(final GameState data, final GamePlayer player) {
    final RelationshipType type = type(data);
    if (type == null
        || player == null
        || controlledBy(player).isEmpty()
        || MinorAlignments.incorporated(data, player)) {
      return Optional.empty();
    }
    return data.getPlayerList().getPlayers().stream()
        .filter(p -> !p.equals(player))
        .filter(p -> type.equals(data.getRelationshipTracker().getRelationshipType(player, p)))
        .findFirst();
  }

  /** Whether {@code major} Controls {@code minor}. */
  public static boolean controls(
      final GameState data, final GamePlayer major, final GamePlayer minor) {
    return controller(data, minor).filter(major::equals).isPresent();
  }

  /** Who plays {@code player}'s steps: its controller, or itself. */
  public static GamePlayer actingFor(final GameState data, final GamePlayer player) {
    return controller(data, player).orElse(player);
  }

  /**
   * Who makes {@code player}'s decisions: its controller; in the turn of a Major Power at war with
   * it, the one that will gain Control; otherwise itself.
   */
  public static GamePlayer decider(final GameState data, final GamePlayer player) {
    if (player == null || player.isNull() || controlledBy(player).isEmpty() || !inUse(data)) {
      return player;
    }
    final Optional<GamePlayer> controller = controller(data, player);
    if (controller.isPresent()) {
      return controller.get();
    }
    final GameStep step = data.getSequence().getStep();
    final GamePlayer attacker = step == null ? null : step.getPlayerId();
    return attacker != null && attacker.isAtWar(player)
        ? toGainControl(data, player, attacker).orElse(player)
        : player;
  }

  /** Whether {@code step} is a controlled nation's step that its controller does not play. */
  public static boolean skips(final GameState data, final GameStep step) {
    final String by = step.getProperties().getProperty(GameStep.PropertyKeys.CONTROLLED_BY);
    if (by == null || step.getPlayerId() == null) {
      return false;
    }
    return controller(data, step.getPlayerId()).filter(c -> c.getName().equals(by)).isEmpty();
  }

  private static boolean isMajorPower(final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null && pa.isMajorPower();
  }

  /** {@code major} gains Control of {@code minor}. */
  public static Change change(
      final GameState data, final GamePlayer minor, final GamePlayer major) {
    final RelationshipType type = type(data);
    return type == null
        ? new CompositeChange()
        : ChangeFactory.relationshipChange(
            minor, major, data.getRelationshipTracker().getRelationshipType(minor, major), type);
  }

  /** The Major Power that gains Control of {@code minor} when {@code attacker} attacks it. */
  public static Optional<GamePlayer> toGainControl(
      final GameState data, final GamePlayer minor, final GamePlayer attacker) {
    if (!isMajorPower(attacker)) {
      return Optional.empty();
    }
    // PlayerAttachment controlOverride "Controller:Attacker:Treaty"
    final PlayerAttachment mpa = PlayerAttachment.get(minor);
    for (final String entry : mpa == null ? List.<String>of() : mpa.getControlOverride()) {
      final String[] parts = entry.split(":");
      final GamePlayer controller = data.getPlayerList().getPlayerId(parts[0]);
      if (controller != null
          && parts[1].equals(attacker.getName())
          && PlayerAttachment.getTreaties(attacker).contains(parts[2])
          && !controller.isAtWar(minor)
          && !Alignment.hasSurrendered(controller)) {
        return Optional.of(controller);
      }
    }
    final Collection<String> alliances = data.getAllianceTracker().getAlliancesPlayerIsIn(attacker);
    final List<GamePlayer> candidates = new ArrayList<>();
    for (final String entry : controlledBy(minor)) {
      final String[] parts = entry.split(":");
      if (alliances.contains(parts[0])) {
        for (int i = 1; i < parts.length; i++) {
          final GamePlayer p = data.getPlayerList().getPlayerId(parts[i]);
          if (p != null
              && !p.equals(attacker)
              && !p.isAtWar(minor)
              && !Alignment.hasSurrendered(p)
              && !candidates.contains(p)) {
            candidates.add(p);
          }
        }
      }
    }
    if (candidates.size() <= 1) {
      return candidates.stream().findFirst();
    }
    final Set<Territory> from = landZones(data, minor);
    return candidates.stream()
        .min(Comparator.comparingInt(p -> distance(data, from, homeCountry(data, p))));
  }

  /** The land zones {@code player} possesses, or without any those it Originally possessed. */
  private static Set<Territory> landZones(final GameState data, final GamePlayer player) {
    final Set<Territory> own = new HashSet<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (!t.isWater() && t.isOwnedBy(player)) {
        own.add(t);
      }
    }
    if (own.isEmpty()) {
      OriginalOwnerTracker.getOriginallyOwned(data, player).stream()
          .filter(t -> !t.isWater())
          .forEach(own::add);
    }
    return own;
  }

  private static Set<Territory> homeCountry(final GameState data, final GamePlayer player) {
    final Set<Territory> home = PlayerAttachment.get(player).getHomeCountry();
    return home.isEmpty() ? landZones(data, player) : home;
  }

  /** The fewest borders, by land or sea, from {@code from} to {@code to}. */
  private static int distance(
      final GameState data, final Set<Territory> from, final Set<Territory> to) {
    final Set<Territory> seen = new HashSet<>(from);
    Set<Territory> edge = from;
    for (int d = 0; !edge.isEmpty(); d++) {
      if (edge.stream().anyMatch(to::contains)) {
        return d;
      }
      final Set<Territory> next = new HashSet<>();
      for (final Territory t : edge) {
        for (final Territory n : data.getMap().getNeighbors(t)) {
          if (!impassable(n) && seen.add(n)) {
            next.add(n);
          }
        }
      }
      edge = next;
    }
    return Integer.MAX_VALUE;
  }

  private static boolean impassable(final Territory t) {
    return TerritoryAttachment.get(t).map(TerritoryAttachment::getIsImpassable).orElse(false);
  }

  /**
   * Rule 4.11.3: {@code nation}, with PlayerAttachment incomeToController, has collected income and
   * had {@code before} PUs: its controller "decides how income ... should be allocated", added to
   * its own or kept by the nation. Returns what happened, for the end of turn report.
   */
  public static String shareIncome(
      final IDelegateBridge bridge, final GamePlayer nation, final int before) {
    final GameState data = bridge.getData();
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    final GamePlayer controller = controller(data, nation).orElse(null);
    final Resource pus = data.getResourceList().getResourceOrThrow(Constants.PUS);
    final int income = nation.getResources().getQuantity(pus) - before;
    if (pa == null || !pa.isIncomeToController() || controller == null || income <= 0) {
      return "";
    }
    final String name = nation.getName().replace('_', ' ');
    final boolean takes =
        bridge
            .getRemotePlayer(controller)
            .takeControlledIncome(
                nation,
                income,
                name
                    + " collects "
                    + income
                    + MyFormatter.pluralize(" PU", income)
                    + ". Does it go to "
                    + controller.getName().replace('_', ' ')
                    + ", or does "
                    + name
                    + " keep it to spend itself?");
    if (!takes) {
      return "";
    }
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.changeResourcesChange(nation, pus, -income));
    change.add(ChangeFactory.changeResourcesChange(controller, pus, income));
    final String text =
        controller.getName()
            + " takes "
            + nation.getName()
            + "'s income of "
            + income
            + MyFormatter.pluralize(" PU", income);
    bridge.getHistoryWriter().startEvent(text);
    bridge.addChange(change);
    return text + "<br />";
  }

  /**
   * {@code former} has surrendered (rule 5.7): {@code minor} comes under the Control of the Major
   * Power of its Alliance whose Home Country is nearest, that has not surrendered and is not at war
   * with it; with none, it has no controller.
   */
  public static void handOver(
      final IDelegateBridge bridge, final GamePlayer minor, final GamePlayer former) {
    final GameState data = bridge.getData();
    final RelationshipType type = type(data);
    if (type == null) {
      return;
    }
    final Collection<String> alliances = data.getAllianceTracker().getAlliancesPlayerIsIn(former);
    final Set<Territory> from = landZones(data, minor);
    final Optional<GamePlayer> next =
        data.getPlayerList().getPlayers().stream()
            .filter(p -> !p.equals(former) && !p.equals(minor) && isMajorPower(p))
            .filter(
                p ->
                    data.getAllianceTracker().getAlliancesPlayerIsIn(p).stream()
                        .anyMatch(alliances::contains))
            .filter(p -> !Surrender.hasSurrendered(p) && !Alignment.hasSurrendered(p))
            .filter(p -> !p.isAtWar(minor))
            .min(Comparator.comparingInt(p -> distance(data, from, homeCountry(data, p))));
    final RelationshipType before =
        next.map(p -> data.getRelationshipTracker().getRelationshipType(minor, p))
            .orElse(data.getRelationshipTypeList().getDefaultAlliedRelationship());
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.relationshipChange(minor, former, type, before));
    next.ifPresent(p -> change.add(ChangeFactory.relationshipChange(minor, p, before, type)));
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            minor.getName()
                + next.map(p -> " comes under the Control of " + p.getName())
                    .orElse(" is no longer Controlled"));
    bridge.addChange(change);
  }

  /**
   * At the end of a Major Power's Combat Phase: the nations it is at war with that have no
   * controller come under the Control of a Major Power of another Alliance.
   */
  public static void assign(final IDelegateBridge bridge) {
    final GameState data = bridge.getData();
    final RelationshipType type = type(data);
    final GamePlayer attacker = bridge.getGamePlayer();
    if (type == null || attacker == null || !isMajorPower(attacker)) {
      return;
    }
    for (final GamePlayer minor : data.getPlayerList().getPlayers()) {
      if (controlledBy(minor).isEmpty()
          || !attacker.isAtWar(minor)
          || controller(data, minor).isPresent()
          || MinorAlignments.incorporated(data, minor)) {
        continue;
      }
      toGainControl(data, minor, attacker)
          .ifPresent(
              major -> {
                bridge
                    .getHistoryWriter()
                    .startEvent(
                        minor.getName()
                            + " comes under the Control of "
                            + major.getName()
                            + ", having been attacked by "
                            + attacker.getName());
                bridge.addChange(
                    ChangeFactory.relationshipChange(
                        minor,
                        major,
                        data.getRelationshipTracker().getRelationshipType(minor, major),
                        type));
              });
    }
  }
}
