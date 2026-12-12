package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitCollection;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.battle.IBattle.BattleType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.Getter;
import org.triplea.java.PredicateBuilder;
import org.triplea.java.collections.CollectionUtils;
import org.triplea.util.Tuple;

/**
 * ScrambeLogic encapsulates the logic for finding possible units that can scramble to defend a
 * given territory.
 */
public class ScrambleLogic {
  private final GameState data;
  private final GamePlayer player;
  private final Set<Territory> territoriesWithBattles;
  private final BattleTracker battleTracker;
  // whose bases and units may scramble
  private Predicate<GamePlayer> opponents;
  @Getter private final Predicate<Unit> airbaseThatCanScramblePredicate;
  private final Predicate<Territory> canScrambleFromPredicate;
  private final int maxScrambleDistance;

  public ScrambleLogic(final GameState data, final GamePlayer player, final Territory territory) {
    this(data, player, Set.of(territory));
  }

  public ScrambleLogic(
      final GameState data, final GamePlayer player, final Set<Territory> territoriesWithBattles) {
    this(data, player, territoriesWithBattles, new BattleTracker());
  }

  public ScrambleLogic(
      final GameState data,
      final GamePlayer player,
      final Set<Territory> territoriesWithBattles,
      final BattleTracker battleTracker) {
    if (!inEffect(data)) {
      throw new IllegalStateException("Scrambling not supported");
    }
    this.data = data;
    this.player = player;
    this.territoriesWithBattles = territoriesWithBattles;
    this.battleTracker = battleTracker;
    this.opponents = owner -> owner.isAtWar(player);
    this.airbaseThatCanScramblePredicate =
        Matches.unitIsEnemyOf(player)
            .and(Matches.unitIsAirBase())
            .and(Matches.unitIsNotDisabled())
            .and(Matches.unitIsBeingTransported().negate());
    this.canScrambleFromPredicate =
        PredicateBuilder.of(Matches.territoryIsWater().or(Matches.isTerritoryEnemy(player)))
            .and(
                Matches.territoryHasUnitsThatMatch(
                    Matches.unitCanScramble()
                        .and(Matches.unitIsEnemyOf(player))
                        .and(Matches.unitIsNotDisabled())))
            .and(Matches.territoryHasUnitsThatMatch(airbaseThatCanScramblePredicate))
            .andIf(
                Properties.getScrambleFromIslandOnly(data.getProperties()),
                Matches.territoryIsIsland())
            .build();
    this.maxScrambleDistance = computeMaxScrambleDistance(data);
  }

  /** The same for bases that list what they scramble ({@link #isByBase}) of these players. */
  public ScrambleLogic against(final Predicate<GamePlayer> opponents) {
    this.opponents = opponents;
    return this;
  }

  /** Whether anything scrambles: the property, or bases that list what they scramble. */
  public static boolean inEffect(final GameState data) {
    return Properties.getScrambleRulesInEffect(data.getProperties()) || isByBase(data);
  }

  /**
   * Whether bases list what they scramble (UnitAttachment scrambles; e.g. Global War 1936 rule
   * 10.4): aircraft in the base's territory, or ships in port at it ({@link InPort}).
   *
   * <ul>
   *   <li>They scramble into a pending battle in an adjacent territory, where a unit friendly to
   *       the base's owner defends. Naval facilities do so into the sea zones they face, and only
   *       bases that are air bases or carriers into land battles.
   *   <li>The base's owner decides, for its own and its allies' units at war with the attacker.
   *       Each base sends up to its maxScrambleCount each turn (TechAbilityAttachment scrambleCount
   *       changes it; -1 is no limit), and none while damaged.
   *   <li>After combat the survivors go back; those whose territory, facility or carrier is gone
   *       are lost.
   * </ul>
   */
  public static boolean isByBase(final GameState data) {
    return data.getUnitTypeList().stream()
        .anyMatch(t -> !t.getUnitAttachment().getScrambles().isEmpty());
  }

  static boolean isBase(final Unit unit) {
    return !unit.getUnitAttachment().getScrambles().isEmpty();
  }

  /** How many units {@code base} may scramble each turn, -1 without limit. */
  static int allowedCount(final GameData data, final Unit base) {
    final int count = base.getUnitAttachment().getMaxScrambleCount();
    return isBase(base)
        ? data.getTechTracker().getScrambleCount(base.getOwner(), base.getType()).orElse(count)
        : count;
  }

  /** The bases of one type and owner: they are asked together. */
  public record BaseKind(GamePlayer owner, UnitType type) {}

  /** The bases that could scramble to {@code to} now. */
  public List<BaseKind> baseKinds(final Territory to) {
    return data.getMap().getNeighbors(to).stream()
        .flatMap(from -> from.getMatches(u -> isBase(u) && canSend(u, from)).stream())
        .map(base -> new BaseKind(base.getOwner(), base.getType()))
        .distinct()
        .sorted(
            Comparator.comparing((BaseKind k) -> k.owner().getName())
                .thenComparing(k -> k.type().getName()))
        .toList();
  }

  private boolean canSend(final Unit base, final Territory from) {
    return opponents.test(base.getOwner())
        && base.getMaxScrambleCount() != 0
        && Matches.unitIsNotDisabled().test(base)
        && !InPort.isInPort(base)
        && (from.isWater() || opponents.test(from.getOwner()));
  }

  /** What the bases of {@code kind} could scramble to {@code to} now, by where they are. */
  public Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>> scramblers(
      final Territory to, final BaseKind kind) {
    final Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>> out = new LinkedHashMap<>();
    data.getMap().getNeighbors(to).stream()
        .sorted(Comparator.comparing(Territory::getName))
        .forEach(
            from -> {
              final Collection<Unit> bases = new ArrayList<>();
              final Set<Unit> units = new LinkedHashSet<>();
              for (final Unit base : from.getUnits()) {
                if (kind.type().equals(base.getType())
                    && kind.owner().equals(base.getOwner())
                    && canSend(base, from)) {
                  final List<Unit> fromBase = scramblers(base, from, to);
                  if (!fromBase.isEmpty()) {
                    bases.add(base);
                    units.addAll(fromBase);
                  }
                }
              }
              if (!units.isEmpty()) {
                out.put(from, Tuple.of(bases, new ArrayList<>(units)));
              }
            });
    return out;
  }

  private List<Unit> scramblers(final Unit base, final Territory from, final Territory to) {
    final UnitAttachment ua = base.getUnitAttachment();
    final boolean reaches =
        to.isWater()
            ? from.isWater() || InPort.seas(data, base, from).contains(to)
            : ua.isAirBase() || Matches.unitIsCarrier().test(base);
    if (!reaches) {
      return List.of();
    }
    return from.getMatches(
        u ->
            ua.getScrambles().contains(u.getType())
                && opponents.test(u.getOwner())
                && (Matches.unitIsCarrier().test(base)
                    ? Matches.sharesCarriersWith(base.getOwner()).test(u)
                    : u.getOwner().isAllied(base.getOwner()))
                && !u.getWasScrambled()
                && !u.getWasInAirBattle()
                && Matches.unitIsNotDisabled().test(u)
                && (Matches.unitIsAir().test(u)
                    || (base.equals(u.getInPort())
                        && u.getSkeletonCrew() == 0
                        && base.getUnitDamage() == 0)));
  }

  /** Whether a unit friendly to {@code owner} defends {@code to}. */
  public boolean hasFriendlyDefender(final Territory to, final GamePlayer owner) {
    return to.anyUnitsMatch(
        Matches.unitIsEnemyOf(player)
            .and(Matches.unitIsNotInfrastructure())
            .and(u -> u.getOwner().isAllied(owner)));
  }

  private Map<Territory, Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>>>
      byBaseAndDestination() {
    final Map<Territory, Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>>> out =
        new HashMap<>();
    for (final Territory to : territoriesWithBattles) {
      final Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>> all = new HashMap<>();
      for (final BaseKind kind : baseKinds(to)) {
        if (hasFriendlyDefender(to, kind.owner())) {
          scramblers(to, kind)
              .forEach(
                  (from, tuple) ->
                      all.merge(
                          from,
                          tuple,
                          (a, b) ->
                              Tuple.of(
                                  union(a.getFirst(), b.getFirst()),
                                  union(a.getSecond(), b.getSecond()))));
        }
      }
      if (!all.isEmpty()) {
        out.put(to, all);
      }
    }
    return out;
  }

  private static Collection<Unit> union(final Collection<Unit> a, final Collection<Unit> b) {
    final Set<Unit> all = new LinkedHashSet<>(a);
    all.addAll(b);
    return new ArrayList<>(all);
  }

  /** {@code bases} have scrambled {@code count} units. */
  static Change use(final Collection<Unit> bases, final int count) {
    final CompositeChange change = new CompositeChange();
    if (getMaxScrambleCount(bases) == Integer.MAX_VALUE) {
      return change;
    }
    int left = count;
    for (final Unit base : bases) {
      final int used = Math.min(left, base.getMaxScrambleCount());
      if (used > 0) {
        change.add(
            ChangeFactory.unitPropertyChange(
                base, base.getMaxScrambleCount() - used, Unit.PropertyName.MAX_SCRAMBLE_COUNT));
        left -= used;
      }
    }
    return change;
  }

  private static int computeMaxScrambleDistance(final GameState data) {
    int maxScrambleDistance = 0;
    for (final UnitType unitType : data.getUnitTypeList()) {
      final UnitAttachment ua = unitType.getUnitAttachment();
      if (ua.canScramble() && maxScrambleDistance < ua.getMaxScrambleDistance()) {
        maxScrambleDistance = ua.getMaxScrambleDistance();
      }
    }
    return maxScrambleDistance;
  }

  /**
   * Returns all units that can be scrambled for the given construction parameters.
   *
   * @return The units that can be scrambled.
   */
  public Collection<Unit> getUnitsThatCanScramble() {
    final var units = new HashSet<Unit>();
    for (final var entries : getUnitsThatCanScrambleByDestination().values()) {
      for (final var tuple : entries.values()) {
        units.addAll(tuple.getSecond());
      }
    }
    return units;
  }

  /**
   * Returns the possible scramblers keyed by territory to scramble to. The value is a map from
   * territory to scramble from to a Tuple of unit collections, with the first being the airbases
   * used for scrambling and the second being the units to scramble.
   *
   * <p>Note: Since the same unit may be able scramble to different territories, the same unit may
   * appear in the list of scramblers for different 'to' territories.
   *
   * <p>TODO: Simplify by getting rid of the Tuple - make a dedicated class or don't return
   * airbases.
   *
   * @return The units that can be scrambled keyed by territory to scramble to.
   */
  public Map<Territory, Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>>>
      getUnitsThatCanScrambleByDestination() {
    if (isByBase(data)) {
      return byBaseAndDestination();
    }
    // first, figure out all the territories where scrambling units could scramble to
    // then ask the defending player if they wish to scramble units there, and actually move the
    // units there
    final boolean toSeaOnly = Properties.getScrambleToSeaOnly(data.getProperties());
    final boolean toAnyAmphibious =
        Properties.getScrambleToAnyAmphibiousAssault(data.getProperties());

    final Collection<Territory> territoriesWithBattlesWater =
        CollectionUtils.getMatches(territoriesWithBattles, Matches.territoryIsWater());
    final Collection<Territory> territoriesWithBattlesLand =
        CollectionUtils.getMatches(territoriesWithBattles, Matches.territoryIsLand());
    final Map<Territory, Set<Territory>> scrambleTerrs = new HashMap<>();
    for (final Territory battleTerr : territoriesWithBattlesWater) {
      final Collection<Territory> canScrambleFrom = getCanScrambleFromTerritories(battleTerr);
      if (!canScrambleFrom.isEmpty()) {
        scrambleTerrs.put(battleTerr, new HashSet<>(canScrambleFrom));
      }
    }
    for (final Territory battleTerr : territoriesWithBattlesLand) {
      if (!toSeaOnly) {
        final Collection<Territory> canScrambleFrom = getCanScrambleFromTerritories(battleTerr);
        if (!canScrambleFrom.isEmpty()) {
          scrambleTerrs.put(battleTerr, new HashSet<>(canScrambleFrom));
        }
      }
      final IBattle battle = battleTracker.getPendingBattle(battleTerr, BattleType.NORMAL);
      // do not forget we may already have the territory in the list, so we need to add to the
      // collection, not overwrite it.
      if (battle != null && battle.isAmphibious() && battle instanceof DependentBattle) {
        final Collection<Territory> amphibFromTerrs =
            ((DependentBattle) battle).getAmphibiousAttackTerritories();
        amphibFromTerrs.removeAll(territoriesWithBattlesWater);
        for (final Territory amphibFrom : amphibFromTerrs) {
          if (toAnyAmphibious) {
            final Collection<Territory> territories = getCanScrambleFromTerritories(amphibFrom);
            scrambleTerrs.computeIfAbsent(amphibFrom, key -> new HashSet<>()).addAll(territories);
          } else if (canScrambleFromPredicate.test(battleTerr)) {
            scrambleTerrs.computeIfAbsent(amphibFrom, key -> new HashSet<>()).add(battleTerr);
          }
        }
      }
    }
    // now scrambleTerrs is a list of places we can scramble from
    if (scrambleTerrs.isEmpty()) {
      return Map.of();
    }
    final Predicate<Unit> unitCanScramble =
        Matches.unitIsEnemyOf(player)
            .and(Matches.unitCanScramble())
            .and(Matches.unitIsNotDisabled())
            .and(Matches.unitWasScrambled().negate());

    final Map<Territory, Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>>>
        scramblersByTerritory = new HashMap<>();
    for (final Territory to : scrambleTerrs.keySet()) {
      final Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>> scramblers = new HashMap<>();
      for (final Territory from : scrambleTerrs.get(to)) {
        // find how many is the max this territory can scramble
        final UnitCollection fromUnits = from.getUnitCollection();
        final Collection<Unit> airbases = fromUnits.getMatches(airbaseThatCanScramblePredicate);
        if (getMaxScrambleCount(airbases) == 0) {
          continue;
        }
        // TODO: consider movement cost and canals by checking each air unit separately
        final Route toBattleRoute =
            data.getMap()
                .getRoute(from, to, Matches.territoryIsNotImpassable())
                .orElseThrow(() -> new IllegalStateException("Route object should be found"));
        final Collection<Unit> canScrambleAir =
            fromUnits.getMatches(
                unitCanScramble.and(Matches.unitCanScrambleOnRouteDistance(toBattleRoute)));
        if (!canScrambleAir.isEmpty()) {
          scramblers.put(from, Tuple.of(airbases, canScrambleAir));
        }
      }
      if (scramblers.isEmpty()) {
        continue;
      }
      scramblersByTerritory.put(to, scramblers);
    }
    return scramblersByTerritory;
  }

  private Collection<Territory> getCanScrambleFromTerritories(final Territory battleTerr) {
    return CollectionUtils.getMatches(
        data.getMap().getNeighbors(battleTerr, maxScrambleDistance), canScrambleFromPredicate);
  }

  /**
   * Returns the maximum number of units that can scramble from the specified air bases.
   *
   * @return {@link Integer#MAX_VALUE} if any air base can scramble an infinite number of units.
   */
  public static int getMaxScrambleCount(final Collection<Unit> airbases) {
    if (airbases.isEmpty()
        || !airbases.stream()
            .allMatch(
                Matches.unitIsAirBase()
                    .or(ScrambleLogic::isBase)
                    .and(Matches.unitIsNotDisabled()))) {
      throw new IllegalStateException("All units must be viable airbases");
    }
    // find how many is the max this territory can scramble
    int maxScrambled = 0;
    for (final Unit airbase : airbases) {
      final int baseMax = airbase.getMaxScrambleCount();
      if (baseMax == -1) {
        return Integer.MAX_VALUE;
      }
      maxScrambled += baseMax;
    }
    return maxScrambled;
  }
}
