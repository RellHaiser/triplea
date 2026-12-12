package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Defeating a nation (Global War 1936 rule 5.7), for players with PlayerAttachment surrenders:
 *
 * <ul>
 *   <li>A player with surrendersWithout surrenders when the players it is at war with possess all
 *       those land zones at the end of its own turn (its endTurn step); one with surrendersWith
 *       when that player does; one with surrendersWithoutLandZones when it possesses no land zones,
 *       at the end of any Combat Phase.
 *   <li>"Its units are removed from the board": all but facilities, with those in hand. Each ship
 *       still on its build queue is captured by the Attacking player on a die roll of the property
 *       "Surrendered Ships Captured From" or more, otherwise scuttled. The Attacking player is the
 *       possessor of the first land zone of surrendersWithout, or else the player whose Combat
 *       Phase it is.
 *   <li>"Its possessed land zones are no longer possessed, but may be captured via combat movement
 *       by a land unit": they and the facilities in them pass to the neutral player.
 *   <li>"Its controlled Minor Powers become controlled by another member of their Alliance": the
 *       nearest Major Power of its Alliance that has not surrendered ({@link Control}).
 *   <li>"It may not have land zones liberated" ({@link Alignment#ownerAfterCapture}). It keeps no
 *       IPP (my reading). It does not come back.
 * </ul>
 */
public final class Surrender {
  private Surrender() {}

  /** Whether the game has players that surrender. */
  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream().anyMatch(Surrender::surrenders);
  }

  private static boolean surrenders(final GamePlayer p) {
    final PlayerAttachment pa = PlayerAttachment.get(p);
    return pa != null && pa.isSurrenders();
  }

  /** Whether {@code player} has surrendered. */
  public static boolean hasSurrendered(final GamePlayer player) {
    final PlayerAttachment pa = player == null ? null : PlayerAttachment.get(player);
    return pa != null && pa.isSurrendered();
  }

  /** At the end of {@code player}'s turn: whether it surrenders, and those that do with it. */
  public static void atEndOfTurn(final IDelegateBridge bridge, final GamePlayer player) {
    if (player == null || !surrenders(player) || hasSurrendered(player)) {
      return;
    }
    final Set<Territory> cities = PlayerAttachment.get(player).getSurrendersWithout();
    if (cities.isEmpty()
        || !cities.stream().allMatch(t -> !t.getOwner().isNull() && player.isAtWar(t.getOwner()))) {
      return;
    }
    final GamePlayer attacker = cities.iterator().next().getOwner();
    surrender(bridge, player, attacker, "its enemies possess " + names(cities));
  }

  /** At the end of a Combat Phase: those that surrender when they possess no land zones. */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa == null
          || !pa.isSurrenders()
          || !pa.isSurrendersWithoutLandZones()
          || pa.isSurrendered()
          || data.getMap().getTerritories().stream()
              .anyMatch(t -> !t.isWater() && t.isOwnedBy(p))) {
        continue;
      }
      surrender(bridge, p, bridge.getGamePlayer(), "it possesses no land zones");
    }
  }

  private static String names(final Set<Territory> zones) {
    return String.join(", ", zones.stream().map(Territory::getName).toList());
  }

  /** {@code nation} surrenders to {@code attacker}. */
  public static void surrender(
      final IDelegateBridge bridge,
      final GamePlayer nation,
      final GamePlayer attacker,
      final String why) {
    final GameData data = bridge.getData();
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    if (pa == null || pa.isSurrendered()) {
      return;
    }
    bridge.getHistoryWriter().startEvent(nation.getName() + " surrenders: " + why);
    bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, true, "surrendered"));
    final GamePlayer neutral = data.getPlayerList().getNullPlayer();
    final CompositeChange change = new CompositeChange();
    // its units, and its land zones with their facilities
    for (final Territory t : data.getMap().getTerritories()) {
      final List<Unit> units =
          t.getMatches(
              Matches.unitIsOwnedBy(nation)
                  .and(Matches.unitIsInfrastructureAndNotInPort().negate()));
      if (!units.isEmpty()) {
        change.add(ChangeFactory.removeUnits(t, units));
      }
      if (!t.isWater() && t.isOwnedBy(nation)) {
        change.add(ChangeFactory.changeOwner(t, neutral));
        final List<Unit> facilities = t.getMatches(Matches.unitIsOwnedBy(nation));
        facilities.removeAll(units);
        if (!facilities.isEmpty()) {
          change.add(ChangeFactory.changeOwner(facilities, neutral, t));
        }
      }
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
    takeBuildQueue(bridge, nation, attacker);
    final int pus = nation.getResources().getQuantity(Constants.PUS);
    if (pus > 0) {
      bridge.addChange(
          ChangeFactory.changeResourcesChange(
              nation, data.getResourceList().getResourceOrThrow(Constants.PUS), -pus));
    }
    // its controlled Minor Powers
    for (final GamePlayer minor : data.getPlayerList().getPlayers()) {
      if (Control.controls(data, nation, minor)) {
        Control.handOver(bridge, minor, nation);
      }
    }
    // those that surrender with it
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      final PlayerAttachment other = PlayerAttachment.get(p);
      if (other != null
          && other.isSurrenders()
          && nation.getName().equals(other.getSurrendersWith())) {
        surrender(bridge, p, attacker, nation.getName() + " surrenders");
      }
    }
  }

  /** Ships in hand that are the player's own, to be built or not yet placed. */
  static Predicate<Unit> unitIsShipBeingBuilt() {
    return u ->
        (u.getUnitAttachment().isSea() || BuildStages.unitIsUnderConstruction().test(u))
            && !u.getUnitAttachment().isInfrastructure()
            && u.getLendLeaseTo() == null;
  }

  /**
   * {@code nation} has surrendered: {@code attacker} captures the ships on its build queue or they
   * are scuttled, and the rest of what it has in hand is removed.
   */
  static void takeBuildQueue(
      final IDelegateBridge bridge, final GamePlayer nation, final GamePlayer attacker) {
    final GameData data = bridge.getData();
    final List<Unit> inHand = new ArrayList<>(nation.getUnits());
    final List<Unit> ships = inHand.stream().filter(unitIsShipBeingBuilt()).toList();
    final List<Unit> captured = new ArrayList<>();
    final int capturedFrom = Properties.getSurrenderedShipsCapturedFrom(data.getProperties());
    if (!ships.isEmpty() && attacker != null && !attacker.isNull() && capturedFrom > 0) {
      final int[] dice =
          bridge.getRandom(
              data.getDiceSides(),
              ships.size(),
              attacker,
              DiceType.NONCOMBAT,
              attacker.getName() + " rolls for the ships " + nation.getName() + " was building");
      for (int i = 0; i < dice.length; i++) {
        if (dice[i] + 1 >= capturedFrom) {
          captured.add(ships.get(i));
        }
      }
    }
    if (!inHand.isEmpty()) {
      bridge.addChange(ChangeFactory.removeUnits(nation, inHand));
    }
    if (!captured.isEmpty()) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              attacker.getName() + " captures " + MyFormatter.unitsToTextNoOwner(captured),
              captured);
      final List<Unit> theirs = new ArrayList<>();
      captured.forEach(u -> theirs.addAll(u.getType().create(1, attacker)));
      bridge.addChange(ChangeFactory.addUnits(attacker, theirs));
    }
  }
}
