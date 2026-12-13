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
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.data.RecruitmentOption;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import org.triplea.java.collections.IntegerMap;

/**
 * Recruitment rolls (e.g. Global War 1936 rule 12.7), in use with the game property "Recruitment
 * Rolls":
 *
 * <ul>
 *   <li>At the end of its Place Units step, a nation that is not a Major Power (PlayerAttachment
 *       majorPower) and has not Aligned away rolls a die if it is Controlled ({@link Control}) or
 *       has PlayerAttachment recruits (a Minor Power its scenario's controller plays, or one its
 *       national sheet gives rolls, e.g. CCP). With recruitmentAtWarWith, only while at war with
 *       that player.
 *   <li>The roll succeeds at or under the number of land zones it possesses, offshore land zones
 *       left out: those not joined over land, through any land zones, to its Home Country (all
 *       count with recruitmentCountsAllZones, or without a Home Country).
 *   <li>On success the nation's decider chooses one: the units of an entry of recruitmentUnits (or
 *       the game property "Recruitment Units"), each to a land zone it has possessed since the
 *       start of the turn (with an IPP value with recruitmentNeedsValue, in its Home Country with
 *       recruitmentInHomeCountry), with no placement limit; the advance of one of its ships on the
 *       build queue by a stage ({@link BuildStages}); or the full repair of one of its damaged
 *       facilities. recruitmentUnitsOnly leaves out the last two.
 * </ul>
 */
@UtilityClass
public final class Recruitment {

  public static boolean inUse(final GameState data) {
    return Properties.getRecruitmentRolls(data.getProperties());
  }

  /** Whether {@code player} makes a recruitment roll in its Place Units step. */
  public static boolean rolls(final GameState data, final @Nullable GamePlayer player) {
    if (!inUse(data) || player == null || player.isNull()) {
      return false;
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null
        || pa.isMajorPower()
        || pa.isEliminated()
        || MinorAlignments.incorporated(data, player)) {
      return false;
    }
    if (!pa.isRecruits() && Control.controller(data, player).isEmpty()) {
      return false;
    }
    final String enemy = pa.getRecruitmentAtWarWith();
    if (enemy != null) {
      final GamePlayer other = data.getPlayerList().getPlayerId(enemy);
      return other != null && player.isAtWar(other);
    }
    return true;
  }

  /** The land zones {@code player} possesses that count for its roll, by name. */
  public static List<Territory> countedZones(final GameState data, final GamePlayer player) {
    final List<Territory> owned =
        data.getMap().getTerritoriesOwnedBy(player).stream()
            .filter(t -> !t.isWater())
            .sorted(Comparator.comparing(Territory::getName))
            .collect(Collectors.toList());
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || pa.isRecruitmentCountsAllZones() || pa.getHomeCountry().isEmpty()) {
      return owned;
    }
    final Set<Territory> joined = new HashSet<>(pa.getHomeCountry());
    final Deque<Territory> queue = new ArrayDeque<>(joined);
    while (!queue.isEmpty()) {
      for (final Territory next :
          data.getMap().getNeighbors(queue.poll(), Matches.territoryIsLand())) {
        if (joined.add(next)) {
          queue.add(next);
        }
      }
    }
    return owned.stream().filter(joined::contains).collect(Collectors.toList());
  }

  /**
   * The land zones {@code player}'s recruits may go to: those it possesses and {@code
   * heldSinceTurnStart}, by name.
   */
  public static List<Territory> placeableZones(
      final GameState data,
      final GamePlayer player,
      final Predicate<Territory> heldSinceTurnStart) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return data.getMap().getTerritoriesOwnedBy(player).stream()
        .filter(t -> !t.isWater())
        .filter(heldSinceTurnStart)
        .filter(
            t ->
                pa == null
                    || !pa.isRecruitmentNeedsValue()
                    || TerritoryAttachment.getProduction(t) > 0)
        .filter(
            t ->
                pa == null
                    || !pa.isRecruitmentInHomeCountry()
                    || PlayerAttachment.isHomeCountry(player, t))
        .sorted(Comparator.comparing(Territory::getName))
        .collect(Collectors.toList());
  }

  /** The units a successful roll may give {@code player}: type and count, in order. */
  public static Map<UnitType, Integer> units(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final List<String> entries =
        pa != null && !pa.getRecruitmentUnits().isEmpty()
            ? pa.getRecruitmentUnits()
            : List.of(Properties.getRecruitmentUnits(data.getProperties()).split(":"));
    final Map<UnitType, Integer> result = new LinkedHashMap<>();
    for (final String entry : entries) {
      if (entry.isBlank()) {
        continue;
      }
      final String[] parts = entry.split("\\*");
      final int count = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 1;
      data.getUnitTypeList()
          .getUnitType(parts[0].trim())
          .ifPresent(type -> result.put(type, count));
    }
    return result;
  }

  /** What a successful roll may give {@code player} now. */
  public static List<RecruitmentOption> options(
      final GameState data,
      final GamePlayer player,
      final Predicate<Territory> heldSinceTurnStart) {
    final List<RecruitmentOption> result = new ArrayList<>();
    final List<Territory> zones = placeableZones(data, player, heldSinceTurnStart);
    if (!zones.isEmpty()) {
      units(data, player)
          .forEach((type, count) -> result.add(RecruitmentOption.units(type, count, zones)));
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa != null && pa.isRecruitmentUnitsOnly()) {
      return result;
    }
    // one ship of each type on the build queue
    final Set<UnitType> shipTypes = new HashSet<>();
    player.getUnitCollection().getUnits().stream()
        .filter(u -> u.getLendLeaseTo() == null)
        .filter(u -> u.getUnitAttachment().getNextBuildStage() != null)
        .filter(u -> !u.getUnitAttachment().isInfrastructure())
        .sorted(
            Comparator.comparing((Unit u) -> u.getType().getName())
                .thenComparing(u -> u.getId().toString()))
        .filter(u -> shipTypes.add(u.getType()))
        .forEach(u -> result.add(RecruitmentOption.ship(u)));
    // its damaged facilities
    data.getMap().getTerritories().stream()
        .sorted(Comparator.comparing(Territory::getName))
        .forEach(
            t ->
                t
                    .getMatches(
                        Matches.unitIsOwnedBy(player)
                            .and(Matches.unitCanBeDamaged())
                            .and(Matches.unitHasTakenSomeBombingUnitDamage())
                            .and(u -> !CityBombing.isCity(u)))
                    .stream()
                    .sorted(Comparator.comparing(u -> u.getId().toString()))
                    .forEach(u -> result.add(RecruitmentOption.repair(u, t))));
    return result;
  }

  /** {@code option} with all its units in its first land zone. */
  public static RecruitmentOption byDefault(final RecruitmentOption option) {
    if (option.getKind() != RecruitmentOption.Kind.UNITS) {
      return option;
    }
    final List<Territory> where = new ArrayList<>();
    for (int i = 0; i < option.getCount(); i++) {
      where.add(option.getZones().get(0));
    }
    return option.placing(where);
  }

  /**
   * {@code answer} if it is one of {@code options} (for units, one allowed land zone for each);
   * otherwise the first option, by default; null if the answer is null (nothing taken).
   */
  public static @Nullable RecruitmentOption valid(
      final List<RecruitmentOption> options, final @Nullable RecruitmentOption answer) {
    if (answer == null) {
      return null;
    }
    for (final RecruitmentOption option : options) {
      if (!option.sameChoiceAs(answer)) {
        continue;
      }
      if (option.getKind() != RecruitmentOption.Kind.UNITS) {
        return option;
      }
      if (answer.getZones().size() == option.getCount()
          && option.getZones().containsAll(answer.getZones())) {
        return answer;
      }
    }
    return byDefault(options.get(0));
  }

  /**
   * {@code player}'s recruitment roll, if it makes one, and what it takes on success. {@code
   * heldSinceTurnStart} tells the land zones it has possessed since the start of the turn.
   */
  public static void roll(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Predicate<Territory> heldSinceTurnStart) {
    final GameData data = bridge.getData();
    if (!rolls(data, player)) {
      return;
    }
    rollOnce(bridge, player, heldSinceTurnStart, "recruitment roll");
    // e.g. Global War 1936 rule 15.1: the Spanish Republicans' extra roll for the Condor Legion
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final int extra = pa.getExtraRecruitmentRolls();
    if (extra > 0) {
      bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, 0, "extraRecruitmentRolls"));
      for (int i = 0; i < extra; i++) {
        rollOnce(bridge, player, heldSinceTurnStart, "extra recruitment roll");
      }
    }
  }

  private static void rollOnce(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Predicate<Territory> heldSinceTurnStart,
      final String which) {
    final GameData data = bridge.getData();
    final int zones = countedZones(data, player).size();
    if (zones == 0) {
      return;
    }
    final String name = player.getName().replace('_', ' ');
    final int die =
        bridge.getRandom(data.getDiceSides(), player, DiceType.NONCOMBAT, name + " " + which) + 1;
    bridge
        .getHistoryWriter()
        .startEvent(
            String.format(
                "%s %s: %d; it recruits on %d or less (the land zones it possesses): %s",
                name, which, die, zones, die <= zones ? "it recruits" : "nothing"));
    if (die > zones) {
      return;
    }
    final List<RecruitmentOption> options = options(data, player, heldSinceTurnStart);
    if (options.isEmpty()) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              "Nothing to recruit: no land zone to place units in, no ship to advance and no"
                  + " facility to repair");
      return;
    }
    final RecruitmentOption chosen =
        valid(
            options,
            bridge
                .getRemotePlayer(player)
                .chooseRecruitment(
                    player, name + " recruits. What does it take?", List.copyOf(options)));
    if (chosen == null) {
      bridge.getHistoryWriter().addChildToEvent(name + " takes nothing");
      return;
    }
    take(bridge, player, chosen);
  }

  /** Gives {@code player} what {@code chosen} gives. */
  public static void take(
      final IDelegateBridge bridge, final GamePlayer player, final RecruitmentOption chosen) {
    final String name = player.getName().replace('_', ' ');
    final CompositeChange change = new CompositeChange();
    final List<Unit> involved = new ArrayList<>();
    final String text;
    switch (chosen.getKind()) {
      case UNITS -> {
        final Map<Territory, List<Unit>> placed = new LinkedHashMap<>();
        for (final Territory where : chosen.getZones()) {
          final Unit unit = chosen.getUnitType().create(player);
          placed.computeIfAbsent(where, t -> new ArrayList<>()).add(unit);
        }
        final List<String> parts = new ArrayList<>();
        placed.forEach(
            (where, units) -> {
              change.add(ChangeFactory.addUnits(where, units));
              involved.addAll(units);
              parts.add(MyFormatter.unitsToTextNoOwner(units) + " in " + where.getName());
            });
        text = name + " recruits " + String.join(" and ", parts);
      }
      case SHIP -> {
        final Unit ship = chosen.getUnit();
        final Unit advanced =
            BuildStages.replace(
                change,
                new BuildStages.Queued(ship, null),
                ship.getUnitAttachment().getNextBuildStage(),
                0);
        involved.add(advanced);
        text =
            name
                + " advances "
                + MyFormatter.unitsToTextNoOwner(List.of(ship))
                + " on the build queue to "
                + MyFormatter.unitsToTextNoOwner(List.of(advanced));
      }
      default -> {
        final Unit facility = chosen.getUnit();
        final Territory where = chosen.getZones().get(0);
        change.add(
            ChangeFactory.bombingUnitDamage(IntegerMap.of(Map.of(facility, 0)), List.of(where)));
        involved.add(facility);
        text =
            name
                + " repairs "
                + MyFormatter.unitsToTextNoOwner(List.of(facility))
                + " in "
                + where.getName();
      }
    }
    bridge.getHistoryWriter().addChildToEvent(text, involved);
    bridge.addChange(change);
  }
}
