package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.BorderDefenses;
import games.strategy.triplea.util.TuvCostsCalculator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;
import org.triplea.java.collections.IntegerMap;

/**
 * A nation's purchase profile (e.g. Global War 1936 milestone 8, data/rules/purchases.toml):
 * PlayerAttachment aiPurchasePeace and aiPurchaseWar, the shares of its spending on land, air and
 * naval units at peace and at war, and aiResearch, the technologies it rolls for first.
 *
 * <p>The shares steer, they do not bind: each turn the AI holds back for air and naval units their
 * share of its IPP while it buys land units, more for a kind its forces are short of (by unit
 * value) and less for one they have plenty of. Defence of threatened territories comes first. A
 * player with a profile also defends only against the players that threaten it ({@link
 * #threatens}), and buys border defenses (fortifications, coastal artillery) where they pay.
 */
public final class ProPurchaseProfile {
  /** What a purchase buys. */
  public enum Kind {
    LAND,
    AIR,
    NAVAL,
    FACILITY
  }

  /** The kinds the shares are of, in the order of aiPurchasePeace and aiPurchaseWar. */
  static final List<Kind> SHARED = List.of(Kind.LAND, Kind.AIR, Kind.NAVAL);

  /** The most and the least a kind's budget leans from its share, by how short its forces are. */
  static final double MOST_LEAN = 2;

  static final double LEAST_LEAN = .5;

  /** Rounds ahead in which a planned war makes its enemy a threat ({@link #threatens}). */
  public static final int SOON = 2;

  /** A border defense is bought only if it costs at most this share of the IPP left. */
  public static final double BORDER_DEFENSE_SHARE = 1.0 / 3;

  private ProPurchaseProfile() {}

  /** Whether {@code player} has a purchase profile. */
  public static boolean inUse(final GamePlayer player) {
    return Optional.ofNullable(PlayerAttachment.get(player))
        .map(pa -> pa.getAiPurchaseWar() != null && pa.getAiPurchasePeace() != null)
        .orElse(false);
  }

  /**
   * The shares (summing to 1) of {@code player}'s profile now: its war shares once it is at war
   * with anyone, its peace shares before. Empty without a profile.
   */
  public static Optional<Map<Kind, Double>> shares(final GamePlayer player) {
    if (!inUse(player)) {
      return Optional.empty();
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final boolean atWar =
        player.getData().getPlayerList().getPlayers().stream().anyMatch(player::isAtWar);
    final int[] s =
        Arrays.stream((atWar ? pa.getAiPurchaseWar() : pa.getAiPurchasePeace()).split(":"))
            .mapToInt(Integer::parseInt)
            .toArray();
    final double total = Arrays.stream(s).sum();
    final Map<Kind, Double> out = new EnumMap<>(Kind.class);
    for (int i = 0; i < SHARED.size(); i++) {
      out.put(SHARED.get(i), s[i] / total);
    }
    return Optional.of(out);
  }

  /**
   * What buying {@code type} buys: a stage payment counts as the unit it builds, an upgrade as what
   * it upgrades to; facilities (infrastructure) are no share.
   */
  public static Kind kind(final UnitType type) {
    UnitType t = type;
    final UnitAttachment ua = type.getUnitAttachment();
    if (ua.getBuildStageAdvance() != null) {
      t = ua.getBuildStageAdvance();
    } else if (ua.getUpgradesTo() != null) {
      t = ua.getUpgradesTo();
    }
    final UnitAttachment finished = t.getUnitAttachment().getFinishedType(t).getUnitAttachment();
    if (finished.isInfrastructure()) {
      return Kind.FACILITY;
    }
    if (finished.isSea()) {
      return Kind.NAVAL;
    }
    return finished.isAir() ? Kind.AIR : Kind.LAND;
  }

  /**
   * The value (TUV) of {@code units} by kind (land, air, naval); a unit under construction counts
   * as the one it will be.
   */
  public static Map<Kind, Double> force(final GamePlayer player, final Collection<Unit> units) {
    final IntegerMap<UnitType> costs = new TuvCostsCalculator().getCostsForTuv(player);
    final Map<Kind, Double> out = new EnumMap<>(Kind.class);
    SHARED.forEach(k -> out.put(k, 0.0));
    for (final Unit u : units) {
      final UnitType type = u.getType();
      final Kind kind = kind(type);
      if (kind != Kind.FACILITY) {
        final UnitType finished = type.getUnitAttachment().getFinishedType(type);
        out.merge(kind, (double) Math.max(costs.getInt(type), costs.getInt(finished)), Double::sum);
      }
    }
    return out;
  }

  /** {@code player}'s units on the map and in hand. */
  public static List<Unit> units(final GameData data, final GamePlayer player) {
    final List<Unit> out = new ArrayList<>(player.getUnits());
    data.getMap().getTerritories().forEach(t -> out.addAll(t.getMatches(u -> u.isOwnedBy(player))));
    return out;
  }

  /**
   * The budget shares (summing to 1) for a turn: each kind's share leans towards what {@code force}
   * (value by kind) is short of: by its share over its part of the force, between {@link
   * #LEAST_LEAN} and {@link #MOST_LEAN}.
   */
  public static Map<Kind, Double> budget(
      final Map<Kind, Double> shares, final Map<Kind, Double> force) {
    final double total = SHARED.stream().mapToDouble(k -> force.getOrDefault(k, 0.0)).sum();
    final Map<Kind, Double> out = new EnumMap<>(Kind.class);
    double sum = 0;
    for (final Kind k : SHARED) {
      final double share = shares.getOrDefault(k, 0.0);
      if (share <= 0) {
        out.put(k, 0.0);
        continue;
      }
      final double part = total <= 0 ? share : force.getOrDefault(k, 0.0) / total;
      final double lean =
          part <= 0 ? MOST_LEAN : Math.max(LEAST_LEAN, Math.min(MOST_LEAN, share / part));
      out.put(k, share * lean);
      sum += share * lean;
    }
    final double norm = sum;
    if (norm > 0) {
      out.replaceAll((k, v) -> v / norm);
    }
    return out;
  }

  /**
   * Whether {@code other} threatens {@code player}, so that it buys defence against it: it is at
   * war with it, or a person plays it (who may declare war at any time), or a war one plans on the
   * other comes within {@link #SOON} rounds (by its window and conditions, whatever the strength).
   * Another player (an AI, or a nation no one plays) without such a war does not.
   */
  public static boolean threatens(
      final GameData data, final GamePlayer player, final GamePlayer other) {
    if (other == null || other.isNull() || other.equals(player)) {
      return false;
    }
    if (player.isAtWar(other) || "Human".equalsIgnoreCase(other.getPlayerType().id)) {
      return true;
    }
    return ProWarPlans.warSoon(data, player, other, SOON)
        || ProWarPlans.warSoon(data, other, player, SOON);
  }

  /** The units among {@code units} whose owners threaten {@code player}. */
  public static List<Unit> threatening(
      final GameData data, final GamePlayer player, final Collection<Unit> units) {
    final Map<GamePlayer, Boolean> cache = new java.util.HashMap<>();
    return units.stream()
        .filter(u -> cache.computeIfAbsent(u.getOwner(), o -> threatens(data, player, o)))
        .toList();
  }

  /**
   * The technologies {@code player}'s profile rolls for first (their names in the game), in order;
   * empty without one.
   */
  public static List<String> research(final GamePlayer player) {
    return Optional.ofNullable(PlayerAttachment.get(player))
        .map(PlayerAttachment::getAiResearch)
        .map(s -> List.of(s.split(":")))
        .orElse(List.of());
  }

  /**
   * Where a new border defense of {@code type} pays most: among {@code candidates} (land
   * territories it may be placed in), those with room for one and a free border towards a {@code
   * threat} ({@link BorderDefenses#freeBorders}), or any for one guarding the whole zone; of those
   * that {@code threatened} holds for, the most {@code worth}. Coastal artillery needs a sea border
   * and an enemy navy ({@code threatened}).
   */
  public static Optional<Territory> borderDefenseSite(
      final UnitType type,
      final Collection<Territory> candidates,
      final Predicate<Territory> threat,
      final Predicate<Territory> threatened,
      final ToDoubleFunction<Territory> worth) {
    return candidates.stream()
        .filter(t -> !t.isWater() && BorderDefenses.capacity(type, t, t.getUnits()) != 0)
        .filter(
            t ->
                BorderDefenses.isWholeZone(t)
                    ? t.getData().getMap().getNeighbors(t).stream().anyMatch(threat)
                    : BorderDefenses.freeBorders(type, t, t.getUnits(), Map.of()).stream()
                        .anyMatch(threat))
        .filter(threatened)
        .filter(t -> worth.applyAsDouble(t) > 0)
        .max(
            Comparator.comparingDouble(worth)
                .thenComparing(Territory::getName, Comparator.reverseOrder()));
  }

  /** The options among {@code lists} that build border defenses. */
  @SafeVarargs
  public static <T> List<T> borderDefenses(
      final java.util.function.Function<T, UnitType> typeOf, final List<T>... lists) {
    return Stream.of(lists)
        .flatMap(List::stream)
        .filter(
            o -> {
              final UnitType type = typeOf.apply(o);
              return type.getUnitAttachment()
                  .getFinishedType(type)
                  .getUnitAttachment()
                  .isBorderDefense();
            })
        .distinct()
        .toList();
  }
}
