package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.formatter.MyFormatter;
import games.strategy.triplea.util.TuvCostsCalculator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Interdiction (e.g. Global War 1936 rule 12.5), on with the properties "Supply Paths" and
 * "Interdiction": what a player's Supply Paths carry by sea may be destroyed on the way.
 *
 * <ul>
 *   <li>Interdicting units: in a sea zone the path enters, units with UnitAttachment canInterdict,
 *       not submerged, raiders ({@link EscortsAndRaiders}) and aircraft on Maritime Air Patrol
 *       ({@link AirPatrol}), each rolling once at its attack value (times TechAbilityAttachment
 *       interdictionMultiplier for its type); and coastal artillery at a narrow crossing whose line
 *       the path passes ({@link NarrowCrossings}), at war with the sender, each rolling once at its
 *       coastalDefense strength.
 *   <li>Escorts: after the roll of a submarine or an aircraft on patrol, every escort in its sea
 *       zone of the sender's alliance rolls once against it at its defense value, even when their
 *       owners are at peace.
 *   <li>Who: the owners at war with the sender (whose delivery it is) interdict; owners neither at
 *       war with it nor allied may elect to, when at Full Production (no income shortfall) or at
 *       war with the recipient in a civil war (PlayerAttachment civilWarWith). If an elector's roll
 *       hits, the sender gets a 1D6 income increase. Nobody interdicts a delivery to itself. An AI
 *       elects when at war with the recipient; a human is asked.
 *   <li>The path: of the sender's Supply Paths to where the delivery arrives, the one with the
 *       fewest expected hits, counting the owners at war with the sender or with the recipient; a
 *       path by land alone is never interdicted.
 *   <li>Placements: at the end of the Place Units Phase, the units placed this turn at each factory
 *       or shipyard (not facilities, not units placed without a factory, not upgrades) are one
 *       delivery from the player to itself. Each hit eliminates one of them, chosen by their owner
 *       (the cheapest when the owner does not choose).
 *   <li>Lend-lease ({@link LendLease}): one hit eliminates the delivery; every owner that rolls is
 *       recorded (PlayerAttachment lendLeaseInterdictionAttempts, lendLeaseInterdictions).
 * </ul>
 */
@UtilityClass
public final class Interdiction {

  /** A unit that interdicts, where, and the roll it hits on or under (1-based). */
  public record Interdictor(Unit unit, Territory where, int hitOn) {}

  /** The interdiction rolls against one delivery: the players that rolled, those that hit. */
  public record Rolls(int hits, Set<GamePlayer> rolled, Set<GamePlayer> hit) {}

  public static boolean inUse(final GameState data) {
    return Properties.getInterdiction(data.getProperties()) && SupplyPaths.inUse(data);
  }

  /** The units in {@code sea} that interdict {@code player}'s Supply Paths. */
  public static List<Interdictor> inSea(
      final GameData data, final Territory sea, final GamePlayer player) {
    return inSea(data, sea, player, player);
  }

  /**
   * The units in {@code sea} that interdict, or may elect to interdict, what {@code sender}'s
   * Supply Paths carry to {@code recipient}.
   */
  public static List<Interdictor> inSea(
      final GameData data,
      final Territory sea,
      final GamePlayer sender,
      final GamePlayer recipient) {
    final List<Interdictor> out = new ArrayList<>();
    for (final Unit u :
        sea.getMatches(
            u ->
                (u.getUnitAttachment().isCanInterdict()
                        || EscortsAndRaiders.isRaider(u)
                        || AirPatrol.isOnPatrol(u))
                    && !u.getSubmerged()
                    && !u.getOwner().isNull()
                    && !u.isOwnedBy(recipient)
                    && (data.getRelationshipTracker().isAtWar(u.getOwner(), sender)
                        || mayElect(data, u.getOwner(), sender, recipient)))) {
      final UnitAttachment ua = u.getUnitAttachment();
      final int multiplier =
          data.getTechTracker().getInterdictionMultiplier(u.getOwner(), u.getType());
      final int hitOn = Math.min(data.getDiceSides(), ua.getAttack(u.getOwner()) * multiplier);
      if (hitOn > 0) {
        out.add(new Interdictor(u, sea, hitOn));
      }
    }
    return out;
  }

  /**
   * Whether {@code owner}, neither at war with {@code sender} nor allied to it, may elect to
   * interdict what it sends to {@code recipient} (rule 12.5's diplomatic table): at Full
   * Production, or in a civil war with the recipient.
   */
  public static boolean mayElect(
      final GameState data,
      final GamePlayer owner,
      final GamePlayer sender,
      final GamePlayer recipient) {
    if (owner.equals(sender)
        || owner.equals(recipient)
        || data.getRelationshipTracker().isAtWar(owner, sender)
        || data.getRelationshipTracker().isAllied(owner, sender)) {
      return false;
    }
    return PlayerAttachment.getIncomeShortfall(owner) == 0 || inCivilWar(data, owner, recipient);
  }

  private static boolean inCivilWar(
      final GameState data, final GamePlayer owner, final GamePlayer recipient) {
    final PlayerAttachment pa = PlayerAttachment.get(owner);
    return pa != null
        && pa.getCivilWarWith().contains(recipient)
        && data.getRelationshipTracker().isAtWar(owner, recipient);
  }

  /** Whether {@code owner}'s units are counted when choosing the path: likely to interdict. */
  private static boolean likely(
      final GameState data,
      final GamePlayer owner,
      final GamePlayer sender,
      final GamePlayer recipient) {
    return data.getRelationshipTracker().isAtWar(owner, sender)
        || data.getRelationshipTracker().isAtWar(owner, recipient);
  }

  /**
   * The coastal artillery that interdicts {@code player}'s Supply Paths passing from sea zone
   * {@code a} to {@code b} across narrow crossing lines.
   */
  public static List<Interdictor> atPassage(
      final GameState data, final Territory a, final Territory b, final GamePlayer player) {
    final List<Interdictor> out = new ArrayList<>();
    for (final NarrowCrossings.Crossing c : NarrowCrossings.passed(data, a, b)) {
      for (final Unit u : NarrowCrossings.coastalArtillery(data, c, player)) {
        out.add(new Interdictor(u, b, u.getUnitAttachment().getCoastalDefenseStrength()));
      }
    }
    return out;
  }

  /**
   * The units that interdict what {@code player}'s Supply Paths carry to land zone {@code target},
   * along the path with the fewest expected hits: none when the path needs no sea or meets none;
   * empty when no Supply Path reaches {@code target}.
   */
  public static Optional<List<Interdictor>> along(
      final GameData data, final GamePlayer player, final Territory target) {
    return SupplyPaths.cheapestSeaRoute(
            data, player, target, seaCost(data, player, player), stepCost(data, player))
        .map(seas -> along(data, player, player, seas));
  }

  /** The units that interdict, or may elect to, along sea zones {@code seas}, in order. */
  public static List<Interdictor> along(
      final GameData data,
      final GamePlayer sender,
      final GamePlayer recipient,
      final List<Territory> seas) {
    final List<Interdictor> out = new ArrayList<>();
    for (int i = 0; i < seas.size(); i++) {
      if (i > 0) {
        out.addAll(atPassage(data, seas.get(i - 1), seas.get(i), sender));
      }
      out.addAll(inSea(data, seas.get(i), sender, recipient));
    }
    return out;
  }

  /** The expected hits in a sea zone, for choosing the path {@code sender} delivers by. */
  public static ToDoubleFunction<Territory> seaCost(
      final GameData data, final GamePlayer sender, final GamePlayer recipient) {
    final double sides = data.getDiceSides();
    return sea ->
        inSea(data, sea, sender, recipient).stream()
            .filter(i -> likely(data, i.unit().getOwner(), sender, recipient))
            .mapToDouble(i -> i.hitOn() / sides)
            .sum();
  }

  /** The expected hits passing from one sea zone to the next (coastal artillery at a line). */
  public static ToDoubleBiFunction<Territory, Territory> stepCost(
      final GameData data, final GamePlayer sender) {
    final double sides = data.getDiceSides();
    return (a, b) ->
        atPassage(data, a, b, sender).stream().mapToDouble(i -> i.hitOn() / sides).sum();
  }

  /**
   * Rolls {@code interdictors} against a delivery from {@code sender} to {@code recipient}: an
   * owner not at war with the sender first elects whether to; if an elector hits, the sender gets a
   * 1D6 income increase. {@code announce} starts the history event, before the first roll.
   */
  public static Rolls roll(
      final IDelegateBridge bridge,
      final GamePlayer sender,
      final GamePlayer recipient,
      final List<Interdictor> interdictors,
      final String what,
      final Runnable announce) {
    final GameData data = bridge.getData();
    final Map<GamePlayer, Boolean> elects = new HashMap<>();
    int hits = 0;
    final Set<GamePlayer> rolled = new LinkedHashSet<>();
    final Set<GamePlayer> hit = new LinkedHashSet<>();
    boolean electorHit = false;
    for (final Interdictor i : interdictors) {
      final GamePlayer owner = i.unit().getOwner();
      final boolean atWar = data.getRelationshipTracker().isAtWar(owner, sender);
      if (!atWar
          && !elects.computeIfAbsent(
              owner, o -> elects(bridge, o, sender, recipient, i.where(), what))) {
        continue;
      }
      if (rolled.isEmpty()) {
        announce.run();
      }
      final int roll =
          bridge
              .getRandom(
                  data.getDiceSides(),
                  1,
                  owner,
                  DiceType.COMBAT,
                  i.unit().getType().getName() + " in " + i.where().getName() + " interdicts")[0];
      final boolean isHit = roll < i.hitOn();
      rolled.add(owner);
      if (isHit) {
        hits++;
        hit.add(owner);
        electorHit |= !atWar;
      }
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              String.format(
                  "%s %s in %s rolls %d (hits on %d): %s",
                  owner.getName(),
                  i.unit().getType().getName(),
                  i.where().getName(),
                  roll + 1,
                  i.hitOn(),
                  isHit ? "hit" : "miss"));
      if (i.where().isWater()
          && (i.unit().getUnitAttachment().isCanInterdict() || AirPatrol.isOnPatrol(i.unit()))) {
        escortsFire(bridge, sender, i);
      }
    }
    if (electorHit) {
      incomeIncrease(bridge, sender);
    }
    return new Rolls(hits, rolled, hit);
  }

  /** Each escort in the sea zone rolls against the submarine or aircraft that has just rolled. */
  private static void escortsFire(
      final IDelegateBridge bridge, final GamePlayer sender, final Interdictor i) {
    final GameData data = bridge.getData();
    final GamePlayer enemy = i.unit().getOwner();
    for (final Unit escort : EscortsAndRaiders.escorts(data, i.where(), sender, enemy)) {
      final GamePlayer owner = escort.getOwner();
      final int hitOn = escort.getUnitAttachment().getDefense(owner);
      final int roll =
          bridge
              .getRandom(
                  data.getDiceSides(),
                  1,
                  owner,
                  DiceType.COMBAT,
                  "Escort " + escort.getType().getName() + " in " + i.where().getName())[0];
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              String.format(
                  "%s escort %s rolls %d (hits on %d): %s",
                  owner.getName(),
                  escort.getType().getName(),
                  roll + 1,
                  hitOn,
                  roll < hitOn
                      ? enemy.getName()
                          + " "
                          + i.unit().getType().getName()
                          + (AirPatrol.isOnPatrol(i.unit()) ? " shot down" : " sunk")
                      : "miss"));
      if (roll < hitOn) {
        bridge.addChange(ChangeFactory.removeUnits(i.where(), List.of(i.unit())));
        return;
      }
    }
  }

  /** Whether {@code owner}, at peace with {@code sender}, elects to interdict. */
  private static boolean elects(
      final IDelegateBridge bridge,
      final GamePlayer owner,
      final GamePlayer sender,
      final GamePlayer recipient,
      final Territory where,
      final String what) {
    if (owner.isAi()) {
      return bridge.getData().getRelationshipTracker().isAtWar(owner, recipient);
    }
    return bridge
        .getRemotePlayer(owner)
        .acceptAction(
            sender,
            owner.getName()
                + ": elect to interdict "
                + what
                + " in "
                + where.getName()
                + "? If you succeed, "
                + sender.getName()
                + " gets a 1D6 income increase.",
            false);
  }

  /** Rule 12.5: a 1D6 income increase for {@code player}, up to its Full Production. */
  private static void incomeIncrease(final IDelegateBridge bridge, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final int shortfall = pa == null ? 0 : pa.getIncomeShortfall();
    if (shortfall == 0) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(player.getName() + " is at Full Production: no income increase");
      return;
    }
    final int amount =
        bridge
                .getRandom(
                    6,
                    1,
                    player,
                    DiceType.NONCOMBAT,
                    "Income increase 1D6 for " + player.getName())[0]
            + 1;
    final int left = Math.max(0, shortfall - amount);
    bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, left, "incomeShortfall"));
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            player.getName()
                + " income +"
                + (shortfall - left)
                + " (rolled "
                + amount
                + " on 1D6)"
                + (left == 0 ? "; at Full Production" : "; " + left + " below Full Production"));
  }

  /**
   * The deliveries of this turn's placements: the units each factory or shipyard territory placed,
   * with where each unit is now.
   */
  public static Map<Territory, Map<Unit, Territory>> deliveries(
      final Collection<UndoablePlacement> placements) {
    final Map<Territory, Map<Unit, Territory>> out = new LinkedHashMap<>();
    for (final UndoablePlacement p : placements) {
      if (!p.getCreatedUnits().isEmpty() || p.getProducerTerritory() == null) {
        continue; // an upgrade
      }
      for (final Unit u : p.getUnits()) {
        final UnitAttachment ua = u.getUnitAttachment();
        if (ua.isInfrastructure()
            || ua.isConstruction()
            || ua.isPlacedWithoutFactory()
            || !p.getPlaceTerritory().getUnitCollection().contains(u)) {
          continue;
        }
        out.computeIfAbsent(p.getProducerTerritory(), k -> new LinkedHashMap<>())
            .put(u, p.getPlaceTerritory());
      }
    }
    return out;
  }

  /**
   * Rolls interdiction against this turn's placements by {@code player}, and eliminates a unit of a
   * delivery for each hit.
   */
  public static void interdictPlacements(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Collection<UndoablePlacement> placements) {
    final GameData data = bridge.getData();
    for (final Map.Entry<Territory, Map<Unit, Territory>> delivery :
        deliveries(placements).entrySet()) {
      final Territory producer = delivery.getKey();
      final Map<Unit, Territory> units = delivery.getValue();
      final List<Interdictor> interdictors = along(data, player, producer).orElse(List.of());
      if (interdictors.isEmpty()) {
        continue;
      }
      final int hits =
          roll(
                  bridge,
                  player,
                  player,
                  interdictors,
                  player.getName() + "'s units placed at " + producer.getName(),
                  () ->
                      bridge
                          .getHistoryWriter()
                          .startEvent(
                              MyFormatter.unitsToTextNoOwner(units.keySet())
                                  + " placed at "
                                  + producer.getName()
                                  + " are interdicted",
                              new HashSet<>(units.keySet())))
              .hits();
      if (hits == 0) {
        continue;
      }
      final List<Unit> lost = chooseLost(bridge, player, producer, units.keySet(), hits);
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              MyFormatter.unitsToTextNoOwner(lost) + " eliminated by interdiction",
              new HashSet<>(lost));
      final CompositeChange change = new CompositeChange();
      final Map<Territory, List<Unit>> byTerritory = new LinkedHashMap<>();
      lost.forEach(u -> byTerritory.computeIfAbsent(units.get(u), k -> new ArrayList<>()).add(u));
      byTerritory.forEach((t, us) -> change.add(ChangeFactory.removeUnits(t, us)));
      bridge.addChange(change);
    }
  }

  /** {@code hits} of {@code units} (all, if fewer), chosen by their owner or else the cheapest. */
  private static List<Unit> chooseLost(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Territory producer,
      final Collection<Unit> units,
      final int hits) {
    final int count = Math.min(hits, units.size());
    if (count == units.size()) {
      return List.copyOf(units);
    }
    final Collection<Unit> chosen =
        bridge
            .getRemotePlayer(player)
            .selectUnitsQuery(
                producer,
                // remote arguments must be serializable, and a map's key set is not
                new ArrayList<>(units),
                "Interdiction: choose "
                    + count
                    + (count == 1 ? " unit" : " units")
                    + " placed at "
                    + producer.getName()
                    + " to lose");
    if (chosen != null && chosen.size() == count && units.containsAll(chosen)) {
      return List.copyOf(chosen);
    }
    final IntegerMap<UnitType> costs = new TuvCostsCalculator().getCostsForTuv(player);
    final List<Unit> cheapest = new ArrayList<>(units);
    cheapest.sort(Comparator.comparingInt(u -> costs.getInt(u.getType())));
    return List.copyOf(cheapest.subList(0, count));
  }
}
