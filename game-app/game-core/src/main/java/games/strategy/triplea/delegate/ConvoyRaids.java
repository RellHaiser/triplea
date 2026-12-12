package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Constants;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.battle.IBattle;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.CollectionUtils;

/**
 * Convoy raiding (e.g. Global War 1936 rule 10.9), on when a unit type has UnitAttachment
 * convoyRaid, the modifier of its convoy roll.
 *
 * <ul>
 *   <li>Declaring: in combat movement the owner names the {@link ConvoyLines} each raiding ship
 *       raids in its sea zone, in the order the losses are taken from them (Unit property
 *       convoyRaid; {@link games.strategy.triplea.delegate.remote.IMoveDelegate#raidConvoys}): open
 *       lines of players at war with it. A raiding ship takes no part in battles; escorts cannot
 *       raid. Aircraft raid only on Maritime Air Patrol ({@link AirPatrol}), and not when an enemy
 *       aircraft protects the lines: one on patrol, or a carrier's.
 *   <li>The raids are made at the end of combat. For each raiding ship both sides roll a die of
 *       six; when the attacker's total is higher, the lines' owners lose the difference in PUs.
 *   <li>The attacker adds convoyRaid, its technologies' convoyRaidBonus, and for submarines their
 *       convoyWolfpackBonus when more than one raids there. The defender adds 1 for each escort
 *       ({@link EscortsAndRaiders}), 2 for each aircraft protecting the lines, and the
 *       convoyDefenseBonus of its technologies, those of all owners of the lines raided together.
 *   <li>A line loses at most its value until the end of its owner's turn (PlayerAttachment
 *       convoyLosses), and its owner no more than the PUs it has.
 *   <li>After the raids in a sea zone, the defender rolls once at convoyDefenseRoll against each
 *       submarine, and once for each escort at its defense value against the submarines left, and
 *       once for each escort against the aircraft.
 * </ul>
 */
@UtilityClass
public final class ConvoyRaids {

  private static final int DIE = 6;
  private static final int AIRCRAFT_BONUS = 2;

  public static boolean inUse(final GameState data) {
    return data.getUnitTypeList().stream().anyMatch(t -> t.getUnitAttachment().getConvoyRaid() > 0);
  }

  /** Whether the ship's owner has declared that it raids convoys this turn. */
  public static boolean isRaiding(final Unit unit) {
    return !unit.getConvoyRaid().isEmpty();
  }

  public static boolean isSubmarine(final Unit unit) {
    final UnitAttachment ua = unit.getUnitAttachment();
    return ua.isSea() && ua.isCanInterdict();
  }

  public static boolean isAircraft(final Unit unit) {
    return unit.getUnitAttachment().isAir();
  }

  /** The PUs {@code line} has lost since the end of its owner's last turn. */
  public static int lost(final ConvoyLines.Line line) {
    final PlayerAttachment attachment = PlayerAttachment.get(line.owner());
    return attachment == null
        ? 0
        : attachment.getConvoyLosses().stream()
            .map(s -> s.split(":"))
            .filter(s -> s[0].equals(line.name()))
            .mapToInt(s -> Integer.parseInt(s[1]))
            .sum();
  }

  /** The most PUs {@code line} can still lose, with what its owner has. */
  public static int left(final ConvoyLines.Line line) {
    return Math.max(
        0, Math.min(line.value() - lost(line), line.owner().getResources().getQuantity(pus(line))));
  }

  private static Resource pus(final ConvoyLines.Line line) {
    return line.owner().getData().getResourceList().getResourceOrThrow(Constants.PUS);
  }

  /** The lines {@code player} may raid in {@code sea}. */
  public static List<ConvoyLines.Line> targets(
      final GameState data, final GamePlayer player, final Territory sea) {
    return ConvoyLines.in(data, sea).stream()
        .filter(line -> line.value() > 0 && line.isOpen() && line.owner().isAtWar(player))
        .toList();
  }

  /** The lines in {@code sea} that {@code unit} has been declared to raid, in order. */
  private static List<ConvoyLines.Line> raided(
      final GameState data, final Unit unit, final Territory sea) {
    final List<ConvoyLines.Line> targets = targets(data, unit.getOwner(), sea);
    return unit.getConvoyRaid().stream()
        .flatMap(name -> targets.stream().filter(line -> line.name().equals(name)))
        .toList();
  }

  /** Why {@code player} cannot raid {@code lines} with {@code unit}; null when it can. */
  public static @Nullable String raidError(
      final GameData data,
      final GamePlayer player,
      final Unit unit,
      final Territory sea,
      final List<String> lines) {
    final String error = shipError(data, player, unit, sea);
    if (error != null) {
      return error;
    }
    final List<String> targets =
        targets(data, player, sea).stream().map(ConvoyLines.Line::name).toList();
    return lines.stream()
        .filter(line -> !targets.contains(line))
        .findFirst()
        .map(line -> "You cannot raid the " + line + " in " + sea.getName())
        .orElse(null);
  }

  /** Why {@code unit} cannot raid convoys in {@code sea}, whatever the lines; null when it can. */
  public static @Nullable String shipError(
      final GameData data, final GamePlayer player, final Unit unit, final Territory sea) {
    if (!inUse(data)) {
      return "There is no convoy raiding in this game";
    }
    if (!unit.isOwnedBy(player)) {
      return "Only your own ships can raid convoys";
    }
    if (!GameStepPropertiesHelper.isCombatMove(data)) {
      return "Convoy raids are declared in combat movement";
    }
    if (unit.getUnitAttachment().getConvoyRaid() <= 0) {
      return unit.getType().getName() + " cannot raid convoys";
    }
    if (!sea.isWater() || InPort.isInPort(unit)) {
      return "Only units at sea can raid convoys";
    }
    if (isAircraft(unit) && !AirPatrol.isOnPatrol(unit)) {
      return "Aircraft raid convoys only on Maritime Air Patrol";
    }
    if (unit.isEscort()) {
      return "Escorts cannot raid convoys";
    }
    return !isSubmarine(unit) && !isAircraft(unit) && attacks(data, player, unit, sea)
        ? "A ship that attacks cannot raid convoys"
        : null;
  }

  /** Whether {@code unit} moved in against ships it cannot ignore. */
  private static boolean attacks(
      final GameData data, final GamePlayer player, final Unit unit, final Territory sea) {
    final IBattle battle =
        AbstractMoveDelegate.getBattleTracker(data).getPendingBattle(sea, BattleType.NORMAL);
    if (battle == null || !battle.getAttackingUnits().contains(unit)) {
      return false;
    }
    final Set<Unit> ignorable = EscortsAndRaiders.ignorable(sea, player);
    return sea.anyUnitsMatch(Matches.enemyUnit(player).and(u -> !ignorable.contains(u)));
  }

  static Change raid(final Unit unit, final List<String> lines) {
    return ChangeFactory.unitPropertyChange(
        unit, List.copyOf(lines), Unit.PropertyName.CONVOY_RAID);
  }

  /** {@code units} have moved, away from the lines they were to raid. */
  static Change moved(final Collection<Unit> units) {
    final CompositeChange change = new CompositeChange();
    units.stream().filter(ConvoyRaids::isRaiding).forEach(u -> change.add(raid(u, List.of())));
    return change;
  }

  /** A move from {@code start} was undone: raids declared where it ended are off. */
  static Change undone(final GameState data, final Collection<Unit> units, final Territory start) {
    final CompositeChange change = new CompositeChange();
    for (final Unit u : units) {
      if (isRaiding(u) && raided(data, u, start).size() < u.getConvoyRaid().size()) {
        change.add(raid(u, List.of()));
      }
    }
    return change;
  }

  /** The start of {@code player}'s combat movement: its raids of last turn are over. */
  static Change startTurn(final GameState data, final GamePlayer player) {
    final CompositeChange change = new CompositeChange();
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getMatches(Matches.unitIsOwnedBy(player))) {
        if (u.isRaidedConvoy()) {
          change.add(ChangeFactory.unitPropertyChange(u, false, Unit.PropertyName.RAIDED_CONVOY));
        }
      }
    }
    return change;
  }

  /** The end of {@code player}'s turn: its lines can lose their whole values again. */
  static Change endTurn(final GamePlayer player) {
    final CompositeChange change = new CompositeChange();
    final PlayerAttachment attachment = PlayerAttachment.get(player);
    if (attachment != null && !attachment.getConvoyLosses().isEmpty()) {
      change.add(
          ChangeFactory.attachmentPropertyChange(
              attachment, new ArrayList<String>(), "convoyLosses"));
    }
    return change;
  }

  /**
   * Whether an enemy of {@code player} that raided on its last turn is on an open line of {@code
   * owners}.
   */
  public static boolean hasRaiders(
      final GameState data, final GamePlayer player, final Collection<GamePlayer> owners) {
    return owners.stream()
        .flatMap(owner -> ConvoyLines.of(data, owner).stream())
        .filter(ConvoyLines.Line::isOpen)
        .flatMap(line -> line.seas().stream())
        .anyMatch(
            sea -> sea.anyUnitsMatch(u -> u.isRaidedConvoy() && u.getOwner().isAtWar(player)));
  }

  /** The modifier of {@code unit}'s convoy roll, with {@code submarines} raiding there. */
  public static int attackBonus(final GameData data, final Unit unit, final int submarines) {
    final GamePlayer owner = unit.getOwner();
    return unit.getUnitAttachment().getConvoyRaid()
        + data.getTechTracker().getConvoyRaidBonus(owner)
        + (isSubmarine(unit) && submarines > 1
            ? data.getTechTracker().getConvoyWolfpackBonus(owner)
            : 0);
  }

  /** The modifier of the defender's convoy rolls. */
  public static int defenseBonus(
      final GameData data,
      final GamePlayer attacker,
      final Territory sea,
      final List<ConvoyLines.Line> lines) {
    return escorts(data, attacker, sea, lines).size()
        + AIRCRAFT_BONUS * aircraft(data, attacker, sea, lines).size()
        + data.getTechTracker().getConvoyDefenseBonus(owners(lines));
  }

  private static Set<GamePlayer> owners(final List<ConvoyLines.Line> lines) {
    final Set<GamePlayer> owners = new LinkedHashSet<>();
    lines.forEach(line -> owners.add(line.owner()));
    return owners;
  }

  /** The escorts that protect {@code lines} against {@code attacker}. */
  public static Set<Unit> escorts(
      final GameData data,
      final GamePlayer attacker,
      final Territory sea,
      final List<ConvoyLines.Line> lines) {
    final Set<Unit> escorts = new LinkedHashSet<>();
    owners(lines)
        .forEach(owner -> escorts.addAll(EscortsAndRaiders.escorts(data, sea, owner, attacker)));
    return escorts;
  }

  /**
   * The aircraft on patrol, or on carriers, that protect {@code lines} against {@code attacker}.
   * Its own aircraft cannot raid where there are any.
   */
  public static Set<Unit> aircraft(
      final GameData data,
      final GamePlayer attacker,
      final Territory sea,
      final List<ConvoyLines.Line> lines) {
    final Set<Unit> aircraft = new LinkedHashSet<>();
    owners(lines)
        .forEach(
            owner ->
                aircraft.addAll(
                    EscortsAndRaiders.protecting(
                        data,
                        sea,
                        owner,
                        attacker,
                        u -> AirPatrol.actsOnDefense(u) && !u.getWasScrambled())));
    return aircraft;
  }

  /** The roll at or under which the owners of {@code lines} sink a raiding submarine, or 0. */
  public static int defenseRoll(final GameData data, final List<ConvoyLines.Line> lines) {
    return owners(lines).stream()
        .mapToInt(data.getTechTracker()::getConvoyDefenseRoll)
        .max()
        .orElse(0);
  }

  /** The PUs a raid takes on average, when the lines have {@code left} to lose. */
  public static double expectedLoss(
      final int attackBonus, final int defenseBonus, final double left) {
    double sum = 0;
    for (int a = 1; a <= DIE; a++) {
      for (int d = 1; d <= DIE; d++) {
        sum += Math.max(0, Math.min(left, a + attackBonus - d - defenseBonus));
      }
    }
    return sum / (DIE * DIE);
  }

  /** Makes the raids {@code player} declared. */
  public static void resolve(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    if (!inUse(data)) {
      return;
    }
    for (final Territory sea : data.getMap().getTerritories()) {
      final List<Unit> raiders = new ArrayList<>();
      for (final Unit u : sea.getMatches(u -> u.isOwnedBy(player) && isRaiding(u))) {
        if (sea.isWater() && !raided(data, u, sea).isEmpty()) {
          raiders.add(u);
        } else {
          bridge.addChange(raid(u, List.of()));
        }
      }
      if (!raiders.isEmpty()) {
        resolve(bridge, player, sea, raiders);
      }
    }
  }

  private static void resolve(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Territory sea,
      final List<Unit> raiders) {
    final GameData data = bridge.getData();
    final int submarines = CollectionUtils.countMatches(raiders, ConvoyRaids::isSubmarine);
    raiders.sort(Comparator.comparingInt((Unit u) -> -attackBonus(data, u, submarines)));
    final Report report = new Report(bridge, new ArrayList<>());
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " raids convoys in "
                + sea.getName()
                + " with "
                + MyFormatter.unitsToText(raiders),
            new ArrayList<>(raiders));
    final Set<GamePlayer> defenders = new LinkedHashSet<>();
    // the escorts that roll against the submarines, and against the aircraft
    final Set<Unit> escorts = new LinkedHashSet<>();
    final Set<Unit> escortsAgainstAircraft = new LinkedHashSet<>();
    for (final Unit raider : List.copyOf(raiders)) {
      final List<ConvoyLines.Line> lines = raided(data, raider, sea);
      defenders.addAll(owners(lines));
      if (isSubmarine(raider)) {
        escorts.addAll(escorts(data, player, sea, lines));
      } else if (isAircraft(raider)) {
        final Set<Unit> aircraft = aircraft(data, player, sea, lines);
        if (!aircraft.isEmpty()) {
          report.add(
              MyFormatter.unitsToText(aircraft)
                  + " keeps the "
                  + raider.getType().getName()
                  + " from raiding");
          raiders.remove(raider);
          bridge.addChange(raid(raider, List.of()));
          continue;
        }
        escortsAgainstAircraft.addAll(escorts(data, player, sea, lines));
      }
      convoyRoll(bridge, report, player, sea, raider, lines, submarines);
    }
    escorts.forEach(u -> defenders.add(u.getOwner()));
    escortsAgainstAircraft.forEach(u -> defenders.add(u.getOwner()));
    final List<Unit> sunk = defend(bridge, report, sea, raiders, escorts);
    final List<Unit> shotDown =
        escortsFire(
            bridge,
            report,
            escortsAgainstAircraft,
            CollectionUtils.getMatches(raiders, ConvoyRaids::isAircraft));
    final CompositeChange change = new CompositeChange();
    for (final Unit raider : raiders) {
      change.add(raid(raider, List.of()));
      change.add(ChangeFactory.unitPropertyChange(raider, true, Unit.PropertyName.RAIDED_CONVOY));
    }
    if (!sunk.isEmpty()) {
      report.add("Sunk: " + MyFormatter.unitsToText(sunk));
      change.add(ChangeFactory.removeUnits(sea, sunk));
    }
    if (!shotDown.isEmpty()) {
      report.add("Shot down: " + MyFormatter.unitsToText(shotDown));
      change.add(ChangeFactory.removeUnits(sea, shotDown));
    }
    bridge.addChange(change);
    final List<GamePlayer> players = new ArrayList<>(defenders);
    players.add(player);
    bridge
        .getDisplayChannelBroadcaster()
        .reportMessageToPlayers(
            players,
            List.of(),
            String.join("\n", report.lines()),
            player.getName() + " raids convoys in " + sea.getName());
  }

  /** The rolls against the submarines among {@code raiders}; returns those sunk. */
  private static List<Unit> defend(
      final IDelegateBridge bridge,
      final Report report,
      final Territory sea,
      final List<Unit> raiders,
      final Set<Unit> escorts) {
    final GameData data = bridge.getData();
    final List<Unit> sunk = new ArrayList<>();
    final List<Unit> left = CollectionUtils.getMatches(raiders, ConvoyRaids::isSubmarine);
    for (final Unit submarine : List.copyOf(left)) {
      final List<ConvoyLines.Line> lines = raided(data, submarine, sea);
      final int hitOn = defenseRoll(data, lines);
      if (hitOn == 0) {
        continue;
      }
      final GamePlayer defender =
          owners(lines).stream()
              .filter(p -> data.getTechTracker().getConvoyDefenseRoll(p) == hitOn)
              .findFirst()
              .orElseThrow();
      final String what =
          defender.getName() + " convoy against the " + submarine.getType().getName();
      if (hits(bridge, report, defender, hitOn, what)) {
        left.remove(submarine);
        sunk.add(submarine);
      }
    }
    sunk.addAll(escortsFire(bridge, report, escorts, left));
    return sunk;
  }

  /** Each escort rolls once against {@code raiders}; returns those hit, removed from the list. */
  private static List<Unit> escortsFire(
      final IDelegateBridge bridge,
      final Report report,
      final Set<Unit> escorts,
      final List<Unit> raiders) {
    final List<Unit> hit = new ArrayList<>();
    for (final Unit escort : escorts) {
      if (raiders.isEmpty()) {
        break;
      }
      final GamePlayer owner = escort.getOwner();
      final int hitOn = escort.getUnitAttachment().getDefense(owner);
      final String what = owner.getName() + " escort " + escort.getType().getName();
      if (hits(bridge, report, owner, hitOn, what)) {
        // the raiding player loses its least useful unit
        hit.add(raiders.remove(raiders.size() - 1));
      }
    }
    return hit;
  }

  /** What happened, for the history and the players. */
  private record Report(IDelegateBridge bridge, List<String> lines) {
    void add(final String line) {
      lines.add(line);
      bridge.getHistoryWriter().addChildToEvent(line);
    }
  }

  private static void convoyRoll(
      final IDelegateBridge bridge,
      final Report report,
      final GamePlayer player,
      final Territory sea,
      final Unit raider,
      final List<ConvoyLines.Line> lines,
      final int submarines) {
    final GameData data = bridge.getData();
    final String name = raider.getType().getName();
    if (lines.stream().allMatch(line -> left(line) == 0)) {
      report.add("The " + name + " finds nothing left to take");
      return;
    }
    final GamePlayer defender = lines.get(0).owner();
    final int attackBonus = attackBonus(data, raider, submarines);
    final int defenseBonus = defenseBonus(data, player, sea, lines);
    final int attack = roll(bridge, DIE, player, "Convoy roll of the " + name);
    final int defense = roll(bridge, DIE, defender, "Convoy roll against the " + name);
    int loss = Math.max(0, attack + attackBonus - defense - defenseBonus);
    report.add(
        String.format(
            "The %s rolls %d + %d = %d, %s %d + %d = %d",
            name,
            attack,
            attackBonus,
            attack + attackBonus,
            defender.getName(),
            defense,
            defenseBonus,
            defense + defenseBonus));
    for (final ConvoyLines.Line line : lines) {
      final int taken = Math.min(loss, left(line));
      if (taken > 0) {
        loss -= taken;
        bridge.addChange(lose(line, taken));
        report.add(line.owner().getName() + " loses " + taken + " PUs from the " + line.name());
      }
    }
  }

  private static Change lose(final ConvoyLines.Line line, final int amount) {
    final PlayerAttachment attachment = PlayerAttachment.get(line.owner());
    final List<String> losses = new ArrayList<>(attachment.getConvoyLosses());
    losses.add(line.name() + ":" + amount);
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.attachmentPropertyChange(attachment, losses, "convoyLosses"));
    change.add(ChangeFactory.changeResourcesChange(line.owner(), pus(line), -amount));
    return change;
  }

  private static boolean hits(
      final IDelegateBridge bridge,
      final Report report,
      final GamePlayer player,
      final int hitOn,
      final String what) {
    final int roll = roll(bridge, bridge.getData().getDiceSides(), player, what);
    report.add(
        String.format(
            "%s rolls %d (hits on %d): %s", what, roll, hitOn, roll <= hitOn ? "hit" : "miss"));
    return roll <= hitOn;
  }

  private static int roll(
      final IDelegateBridge bridge, final int sides, final GamePlayer player, final String what) {
    return bridge.getRandom(sides, 1, player, DiceType.COMBAT, what)[0] + 1;
  }
}
