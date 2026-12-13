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
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Objectives.Objective;
import games.strategy.triplea.delegate.data.RecruitmentOption;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * The units and facilities strategic objectives place (e.g. Global War 1936 rule 3.3: "Bonuses that
 * provide a unit or facility each Player Turn allow placement of that unit/facility in the Place
 * Units Phase"). An objective's "placeEach" is "turn" (each of the nation's Place Units steps while
 * it is completed) or "game" (once, each "placeN" entry on its own, in the first Place Units step
 * while it is completed in which it can be placed). Each "placeN" entry is
 * "types/count/zones/flags": unit types joined by "|" of which the player places one, how many, the
 * land zones (none: any), and flags joined by ":": city, ipp (with an IPP value), sinceTurnStart
 * (possessed since the beginning of the Player Turn), distinct (each unit in a land zone of its
 * own) and factory.
 *
 * <ul>
 *   <li>A factory entry (one unit) is given to the player at the start of its purchase and place
 *       steps ({@link #hand}), to be placed at a factory like a bought unit, using its capacity;
 *       recorded in objectivesHanded. At the end of the place step ({@link #place}) it is placed if
 *       none of its type is left unplaced (objectivesPlaced); otherwise one is taken back and it
 *       waits.
 *   <li>The others are placed at the end of the place step: the player picks the type and a land
 *       zone for each unit ({@link Player#chooseObjectivePlacement}) among those the objective's
 *       holders possess that meet the flags (and where a border defense still fits), facilities
 *       complete; a new border defense faces a border the player picks, as a bought one does.
 * </ul>
 */
@UtilityClass
public final class ObjectivePlacements {

  /** One "placeN" entry of {@code objective}. */
  record Placement(
      Objective objective,
      String key,
      List<UnitType> types,
      int count,
      List<String> zones,
      Set<String> flags) {

    String id() {
      return objective.name() + "#" + key;
    }

    boolean factory() {
      return flags.contains("factory");
    }

    boolean distinct() {
      return flags.contains("distinct");
    }

    boolean once() {
      return "game".equals(objective.get("placeEach"));
    }
  }

  /** The "placeN" entries of {@code o}, in order. */
  static List<Placement> of(final GameState data, final Objective o) {
    final List<Placement> out = new ArrayList<>();
    for (int i = 1; o.get("place" + i) != null; i++) {
      final String[] parts = Objects.requireNonNull(o.get("place" + i)).split("/", -1);
      final List<UnitType> types = new ArrayList<>();
      for (final String name : parts[0].split("\\|")) {
        data.getUnitTypeList().getUnitType(name).ifPresent(types::add);
      }
      out.add(
          new Placement(
              o,
              "place" + i,
              types,
              parts.length > 1 && !parts[1].isEmpty() ? Integer.parseInt(parts[1]) : 1,
              parts.length > 2 && !parts[2].isEmpty() ? List.of(parts[2].split(":")) : List.of(),
              parts.length > 3 && !parts[3].isEmpty() ? Set.of(parts[3].split(":")) : Set.of()));
    }
    return out;
  }

  public static boolean inUse(final GameState data) {
    return Objectives.all(data).stream().anyMatch(o -> o.get("place1") != null);
  }

  private static boolean due(final Objective o) {
    return Objectives.isMet(o) && !Objectives.isLost(o);
  }

  /**
   * Start of {@code player}'s purchase or place step: the units its completed objectives give to
   * place at a factory, not yet given.
   */
  public static void hand(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || GameStepPropertiesHelper.isBid(data)) {
      return;
    }
    final List<String> handed = new ArrayList<>(pa.getObjectivesHanded());
    final CompositeChange change = new CompositeChange();
    for (final Objective o : Objectives.of(player)) {
      if (!due(o)) {
        continue;
      }
      for (final Placement p : of(data, o)) {
        if (!p.factory()
            || p.types().isEmpty()
            || handed.contains(p.id())
            || pa.getObjectivesPlaced().contains(p.id())) {
          continue;
        }
        final List<Unit> units = p.types().get(0).create(p.count(), player);
        handed.add(p.id());
        bridge
            .getHistoryWriter()
            .startEvent(
                player.getName()
                    + " gets "
                    + MyFormatter.unitsToTextNoOwner(units)
                    + " from its "
                    + o.what()
                    + " "
                    + o.name()
                    + ", to place at a factory",
                units);
        change.add(ChangeFactory.addUnits(player, units));
      }
    }
    if (!handed.equals(pa.getObjectivesHanded())) {
      change.add(
          ChangeFactory.attachmentPropertyChange(pa, new ArrayList<>(handed), "objectivesHanded"));
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  /**
   * End of {@code player}'s place step: the factory units given ({@link #hand}) are placed or wait,
   * and the other units of its completed objectives are placed. {@code heldSinceTurnStart}: the
   * land zones it has possessed since the beginning of the Player Turn.
   */
  public static void place(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Predicate<Territory> heldSinceTurnStart) {
    final GameData data = bridge.getData();
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null || GameStepPropertiesHelper.isBid(data)) {
      return;
    }
    final List<String> placed = new ArrayList<>(pa.getObjectivesPlaced());
    // the factory units given: placed, or one taken back to wait
    for (final Objective o : Objectives.of(player)) {
      for (final Placement p : of(data, o)) {
        if (!pa.getObjectivesHanded().contains(p.id()) || p.types().isEmpty()) {
          continue;
        }
        final UnitType type = p.types().get(0);
        final List<Unit> left =
            player.getUnitCollection().getMatches(u -> u.getType().equals(type)).stream()
                .limit(p.count())
                .toList();
        if (left.isEmpty()) {
          placed.add(p.id());
        } else {
          bridge
              .getHistoryWriter()
              .startEvent(
                  MyFormatter.unitsToTextNoOwner(left)
                      + " from "
                      + player.getName()
                      + "'s "
                      + o.what()
                      + " "
                      + o.name()
                      + " not placed: they wait for a later turn",
                  left);
          bridge.addChange(ChangeFactory.removeUnits(player, left));
        }
      }
    }
    if (!pa.getObjectivesHanded().isEmpty()) {
      bridge.addChange(
          ChangeFactory.attachmentPropertyChange(pa, new ArrayList<String>(), "objectivesHanded"));
    }
    // the others
    for (final Objective o : Objectives.of(player)) {
      if (!due(o)) {
        continue;
      }
      for (final Placement p : of(data, o)) {
        if (p.factory() || (p.once() && placed.contains(p.id()))) {
          continue;
        }
        if (placeOne(bridge, player, p, heldSinceTurnStart) && p.once()) {
          placed.add(p.id());
        }
      }
    }
    if (!placed.equals(pa.getObjectivesPlaced())) {
      bridge.addChange(
          ChangeFactory.attachmentPropertyChange(pa, new ArrayList<>(placed), "objectivesPlaced"));
    }
  }

  /** The land zones where a unit of {@code type} of {@code p} may go now. */
  static List<Territory> zones(
      final GameState data,
      final Placement p,
      final UnitType type,
      final Predicate<Territory> heldSinceTurnStart) {
    final Set<GamePlayer> holders = Objectives.holders(data, p.objective());
    final List<Territory> candidates =
        p.zones().isEmpty()
            ? data.getMap().getTerritories()
            : p.zones().stream()
                .map(n -> data.getMap().getTerritoryOrNull(n))
                .filter(Objects::nonNull)
                .toList();
    return candidates.stream()
        .filter(t -> !t.isWater() && holders.contains(t.getOwner()))
        .filter(t -> !p.flags().contains("city") || isCity(t))
        .filter(t -> !p.flags().contains("ipp") || TerritoryAttachment.getProduction(t) > 0)
        .filter(t -> !p.flags().contains("sinceTurnStart") || heldSinceTurnStart.test(t))
        .filter(t -> BorderDefenses.capacity(type, t, t.getUnits()) != 0)
        .toList();
  }

  private static boolean isCity(final Territory t) {
    return TerritoryAttachment.get(t)
        .map(ta -> ta.getTerritoryEffect().stream().anyMatch(e -> e.getName().equals("city")))
        .orElse(false);
  }

  /** Places the units of {@code p}; false if there is nowhere to place them. */
  private static boolean placeOne(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Placement p,
      final Predicate<Territory> heldSinceTurnStart) {
    final GameData data = bridge.getData();
    final List<RecruitmentOption> options = new ArrayList<>();
    for (final UnitType type : p.types()) {
      final List<Territory> zones = zones(data, p, type, heldSinceTurnStart);
      if (!zones.isEmpty() && (!p.distinct() || zones.size() >= p.count())) {
        options.add(RecruitmentOption.units(type, p.count(), zones));
      }
    }
    if (options.isEmpty()) {
      return false;
    }
    final Player remote = bridge.getRemotePlayer(player);
    final RecruitmentOption answer =
        remote == null
            ? null
            : remote.chooseObjectivePlacement(
                player,
                (p.objective().isAbility() ? "Special ability " : "Strategic objective ")
                    + p.objective().name()
                    + ": what does "
                    + player.getName()
                    + " place?",
                List.copyOf(options));
    final RecruitmentOption option =
        options.stream().filter(o -> o.sameChoiceAs(answer)).findFirst().orElse(options.get(0));
    final UnitType type = Objects.requireNonNull(option.getUnitType());
    final List<Territory> where =
        validZones(option, answer != null && option.sameChoiceAs(answer) ? answer : null, p);
    final List<Unit> units = type.create(p.count(), player);
    final CompositeChange change = new CompositeChange();
    final Map<Territory, List<Unit>> byZone = new HashMap<>();
    for (int i = 0; i < units.size(); i++) {
      byZone.computeIfAbsent(where.get(i), t -> new ArrayList<>()).add(units.get(i));
    }
    final List<String> facings = new ArrayList<>();
    for (final Map.Entry<Territory, List<Unit>> e : byZone.entrySet()) {
      final Territory at = e.getKey();
      change.add(ChangeFactory.addUnits(at, e.getValue()));
      // a new border defense faces a border the player picks (rule 13.2.6)
      if (at.isWater() || BorderDefenses.isWholeZone(at)) {
        continue;
      }
      final Map<Territory, Integer> chosen = new HashMap<>();
      for (final Unit unit : e.getValue()) {
        if (!unit.getUnitAttachment().isBorderDefense()) {
          continue;
        }
        final List<Territory> free =
            BorderDefenses.freeBorders(unit.getType(), at, at.getUnits(), chosen);
        if (free.isEmpty()) {
          continue;
        }
        Territory facing =
            free.size() == 1 || remote == null
                ? free.get(0)
                : remote.selectBorderFacing(unit, at, free);
        if (facing == null || !free.contains(facing)) {
          facing = free.get(0);
        }
        change.add(ChangeFactory.unitPropertyChange(unit, facing, Unit.PropertyName.BORDER_FACING));
        chosen.merge(facing, 1, Integer::sum);
        facings.add(
            unit.getType().getName() + " in " + at.getName() + " faces " + facing.getName());
      }
    }
    final Set<String> names = new LinkedHashSet<>();
    where.forEach(t -> names.add(t.getName()));
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " places "
                + MyFormatter.unitsToTextNoOwner(units)
                + " in "
                + String.join(", ", names)
                + " from its "
                + p.objective().what()
                + " "
                + p.objective().name(),
            units);
    facings.forEach(f -> bridge.getHistoryWriter().addChildToEvent(f));
    bridge.addChange(change);
    return true;
  }

  /**
   * The land zone of each unit: the answer's where it is one of the option's (and, for distinct,
   * not taken), otherwise the first free one.
   */
  private static List<Territory> validZones(
      final RecruitmentOption option, final @Nullable RecruitmentOption answer, final Placement p) {
    final List<Territory> allowed = option.getZones();
    final List<Territory> given = answer == null ? List.of() : answer.getZones();
    final List<Territory> out = new ArrayList<>();
    final Set<Territory> used = new HashSet<>();
    for (int i = 0; i < option.getCount(); i++) {
      Territory t = i < given.size() ? given.get(i) : null;
      if (t == null || !allowed.contains(t) || (p.distinct() && used.contains(t))) {
        t =
            allowed.stream()
                .filter(z -> !p.distinct() || !used.contains(z))
                .findFirst()
                .orElse(allowed.get(0));
      }
      out.add(t);
      used.add(t);
    }
    return out;
  }
}
