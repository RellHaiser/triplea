package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * National special abilities (chapter 15), given by PlayerAttachment "ability" entries: "key=value"
 * fields joined by ";", lists by ":". Each has the rule's "name" and a "kind":
 *
 * <ul>
 *   <li>"barbarossa" ({@link Barbarossa}): Germany's Operation Barbarossa (rule 15.1).
 *   <li>"warDiscount" ({@link WarDiscount}): units cheaper in the first Production Phase at war
 *       with a Major Power (rule 15.3, For the Motherland).
 *   <li>"pairedAttack" ({@link PairedAttacks}): units that may attack only paired 1:1 with other
 *       land units in the nation's Home Country (rule 15.3, For the Motherland).
 *   <li>"slowMobilization" ({@link SlowMobilization}): France's Slow Mobilization (rule 15.6).
 *   <li>"shipTransport" ({@link DestroyerTransports}): ships that carry some units (rule 15.4,
 *       Destroyer Transports).
 *   <li>"kamikaze" ({@link Kamikaze}): Japan's kamikaze attacks (rule 15.4).
 *   <li>"surpriseAttack" ({@link SurpriseAttack}): Japan's Surprise Attack (rule 15.4).
 *   <li>"blitzkrieg" ({@link Blitzkrieg}): Germany's second sequence of moves and combat (rule
 *       15.1).
 *   <li>"gainsAfterFullProduction" ({@link Inefficiency}): the USSR's Inefficiency (rule 15.3).
 *   <li>"demilitarizedBorder" ({@link DemilitarizedBorder}): France's Demilitarized Border (rule
 *       15.6).
 *   <li>"lendLeaseAlso" and "buildAlso" ({@link HomeCountryAlso}): Great Britain's Canadian
 *       Industrial Capacity (rule 15.5).
 *   <li>"factoryMovement" ({@link FactoryMoves}): the USSR's Factory Movement (rule 15.3).
 *   <li>"scorchedEarth" ({@link ScorchedEarth}): the USSR's Scorched Earth (rule 15.3).
 *   <li>"dak" ({@link Dak}): Germany's Deutsches Afrika Korps (rule 15.1).
 * </ul>
 *
 * <p>Japan's Dug in Defense (rule 15.4) is a territory effect (TerritoryEffectAttachment
 * homeDefense), not an entry here.
 *
 * <p>What they have done is recorded in PlayerAttachment abilitiesUsed as "key=value" entries,
 * keyed by the ability's name ("name" or "name#what").
 */
@UtilityClass
public final class Abilities {

  static final Set<String> KINDS =
      Set.of(
          "barbarossa",
          "warDiscount",
          "pairedAttack",
          "slowMobilization",
          "shipTransport",
          "kamikaze",
          "surpriseAttack",
          "blitzkrieg",
          Inefficiency.KIND,
          DemilitarizedBorder.KIND,
          HomeCountryAlso.LEND_LEASE,
          HomeCountryAlso.BUILD,
          FactoryMoves.KIND,
          ScorchedEarth.KIND,
          Dak.KIND);

  /** One special ability of a nation. */
  public record Ability(GamePlayer nation, Map<String, String> fields) {
    public String name() {
      return fields.get("name");
    }

    public String kind() {
      return fields.get("kind");
    }

    @Nullable
    public String get(final String key) {
      return fields.get(key);
    }

    public int integer(final String key) {
      final String value = fields.get(key);
      return value == null ? 0 : Integer.parseInt(value);
    }

    public List<String> list(final String key) {
      final String value = fields.get(key);
      return value == null || value.isEmpty() ? List.of() : List.of(value.split(":"));
    }
  }

  /** Parses one PlayerAttachment ability entry. */
  public static Ability parse(final GamePlayer nation, final String value) {
    final Map<String, String> fields = new LinkedHashMap<>();
    for (final String part : value.split(";")) {
      final String[] kv = part.split("=", 2);
      if (kv.length != 2) {
        throw new IllegalStateException(
            "ability of " + nation.getName() + ": bad field " + part + " in " + value);
      }
      fields.put(kv[0].trim(), kv[1].trim());
    }
    if (fields.get("name") == null || !KINDS.contains(fields.get("kind"))) {
      throw new IllegalStateException(
          "ability of " + nation.getName() + ": needs a name and a known kind: " + value);
    }
    return new Ability(nation, fields);
  }

  /** {@code nation}'s special abilities. */
  public static List<Ability> of(final @Nullable GamePlayer nation) {
    final PlayerAttachment pa = nation == null ? null : PlayerAttachment.get(nation);
    if (pa == null) {
      return List.of();
    }
    return pa.getAbility().stream().map(v -> parse(nation, v)).toList();
  }

  /** {@code nation}'s special abilities of this kind. */
  public static List<Ability> of(final @Nullable GamePlayer nation, final String kind) {
    return of(nation).stream().filter(a -> kind.equals(a.kind())).toList();
  }

  /** Every nation's special abilities of this kind. */
  public static List<Ability> all(final GameState data, final String kind) {
    final List<Ability> out = new ArrayList<>();
    for (final GamePlayer p : data.getPlayerList().getPlayers()) {
      out.addAll(of(p, kind));
    }
    return out;
  }

  /** Whether any nation has a special ability. */
  public static boolean inUse(final GameState data) {
    return data.getPlayerList().getPlayers().stream()
        .map(PlayerAttachment::get)
        .anyMatch(pa -> pa != null && !pa.getAbility().isEmpty());
  }

  /** What {@code nation} recorded under {@code key}, if anything. */
  public static Optional<String> recorded(final GamePlayer nation, final String key) {
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    if (pa == null) {
      return Optional.empty();
    }
    final String prefix = key + "=";
    return pa.getAbilitiesUsed().stream()
        .filter(e -> e.startsWith(prefix))
        .map(e -> e.substring(prefix.length()))
        .findFirst();
  }

  /** Records {@code value} under {@code key} for {@code nation}; null removes it. */
  public static void record(
      final IDelegateBridge bridge,
      final GamePlayer nation,
      final String key,
      final @Nullable String value) {
    final Change change = recordChange(nation, key, value);
    if (!change.isEmpty()) {
      bridge.addChange(change);
    }
  }

  /** The change that records {@code value} under {@code key} for {@code nation}. */
  public static Change recordChange(
      final GamePlayer nation, final String key, final @Nullable String value) {
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    if (pa == null) {
      return new CompositeChange();
    }
    final String prefix = key + "=";
    final List<String> entries = new ArrayList<>();
    pa.getAbilitiesUsed().stream().filter(e -> !e.startsWith(prefix)).forEach(entries::add);
    if (value != null) {
      entries.add(prefix + value);
    }
    return entries.equals(pa.getAbilitiesUsed())
        ? new CompositeChange()
        : ChangeFactory.attachmentPropertyChange(pa, entries, "abilitiesUsed");
  }

  /** The beginning of every step. */
  public static void atStepStart(final IDelegateBridge bridge) {
    if (!inUse(bridge.getData())) {
      return;
    }
    SlowMobilization.atStepStart(bridge);
    Barbarossa.atStepStart(bridge);
    Kamikaze.atStepStart(bridge);
  }
}
