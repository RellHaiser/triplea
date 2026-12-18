package games.strategy.engine.data;

import games.strategy.triplea.Constants;
import games.strategy.triplea.ai.pro.util.ProPurchaseProfile;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.Abilities;
import games.strategy.triplea.delegate.Blitzkrieg;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.Objectives;
import games.strategy.triplea.delegate.VictoryPoints;
import games.strategy.triplea.util.TuvCostsCalculator;
import games.strategy.triplea.util.TuvUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;

/**
 * The milestone 8 playtest report of an all-AI game: a row per round and nation (the nations that
 * buy units), the wars begun, the Blitzkriegs and the surrenders by round, and history's dates
 * beside the game's. {@link #step} is called around every step the game runs; {@link #report} gives
 * the Markdown.
 */
@Slf4j
final class Gw1936Playtest {
  /** History's dates, as rounds (round 1 is July 1936, two rounds a year). */
  private static final List<String[]> HISTORY =
      List.of(
          new String[] {"Japan at war with KMT", "3", "July 1937"},
          new String[] {"Germany at war with Poland", "7", "September 1939"},
          new String[] {"France surrenders", "8", "June 1940"},
          new String[] {"Germany at war with USSR", "10", "June 1941"},
          new String[] {"Japan at war with USA", "11", "December 1941"},
          new String[] {"Germany at war with USA", "11", "December 1941"},
          new String[] {"Italy at war with Great_Britain", "8", "June 1940"});

  private final GameData data;
  private final List<GamePlayer> nations;
  private final Map<GamePlayer, Long> nanos = new LinkedHashMap<>();
  // IPP left unspent after each nation's Place Units step, before income is collected
  private final Map<GamePlayer, Integer> left = new LinkedHashMap<>();
  // what each nation's Purchase step spent this round: land, air, naval, facilities, other (stage
  // payments, upgrades, repairs)
  private final Map<GamePlayer, int[]> bought = new LinkedHashMap<>();
  // each nation's IPP and units in hand after the last step, to see what a Purchase step spent
  private final Map<GamePlayer, Integer> ippBefore = new LinkedHashMap<>();
  private final Map<GamePlayer, Set<Unit>> handBefore = new LinkedHashMap<>();
  private final Map<String, Integer> firstRound = new LinkedHashMap<>();
  private final Map<Integer, List<String>> events = new TreeMap<>();
  private final List<String> rows = new ArrayList<>();
  private final List<String> allianceRows = new ArrayList<>();
  private final List<String> frontRows = new ArrayList<>();
  private final List<String> armyRows = new ArrayList<>();
  private final long start = System.nanoTime();

  Gw1936Playtest(final GameData data) {
    this.data = data;
    this.nations =
        data.getPlayerList().getPlayers().stream()
            .filter(
                p ->
                    p.getProductionFrontier() != null
                        && !p.getProductionFrontier().getRules().isEmpty())
            .toList();
    // wars and surrenders already in place at the start are not "begun"
    noteChanges(0);
  }

  /** {@code step} has run in {@code elapsed} ns; at the end of a round, a row per nation. */
  void step(final GameStep step, final long elapsed, final int roundBefore) {
    final GamePlayer player = step.getPlayerId();
    if (player != null && !player.isNull()) {
      nanos.merge(player, elapsed, Long::sum);
      if (step.getName().endsWith("Place")) {
        left.put(player, player.getResources().getQuantity(Constants.PUS));
      }
      if (step.getName().endsWith("Purchase") && ippBefore.containsKey(player)) {
        noteBought(player);
      }
    }
    for (final GamePlayer p : nations) {
      ippBefore.put(p, p.getResources().getQuantity(Constants.PUS));
      handBefore.put(p, new HashSet<>(p.getUnits()));
    }
    if (data.getSequence().getRound() != roundBefore) {
      endOfRound(roundBefore);
    }
  }

  /** What {@code player}'s Purchase step bought: the new units in hand, by kind, and the rest. */
  private void noteBought(final GamePlayer player) {
    final int spent = ippBefore.get(player) - player.getResources().getQuantity(Constants.PUS);
    final Map<UnitType, Integer> cost = new LinkedHashMap<>();
    for (final ProductionRule rule : player.getProductionFrontier().getRules()) {
      final int pus =
          rule.getCosts().keySet().stream()
              .filter(r -> r.getName().equals(Constants.PUS))
              .mapToInt(r -> rule.getCosts().getInt(r))
              .sum();
      rule.getResults().keySet().stream()
          .filter(UnitType.class::isInstance)
          .forEach(k -> cost.put((UnitType) k, pus / Math.max(1, rule.getResults().getInt(k))));
    }
    final int[] row = bought.computeIfAbsent(player, p -> new int[5]);
    int units = 0;
    for (final Unit u : player.getUnits()) {
      if (!handBefore.get(player).contains(u)) {
        final int c = cost.getOrDefault(u.getType(), 0);
        row[ProPurchaseProfile.kind(u.getType()).ordinal()] += c;
        units += c;
      }
    }
    row[4] += spent - units;
  }

  private void endOfRound(final int round) {
    final var costs = new TuvCostsCalculator();
    final StringBuilder line = new StringBuilder();
    for (final GamePlayer p : nations) {
      final List<Territory> land =
          data.getMap().getTerritories().stream()
              .filter(t -> !t.isWater() && t.isOwnedBy(p))
              .toList();
      final int production =
          land.stream()
              .map(TerritoryAttachment::get)
              .flatMap(Optional::stream)
              .mapToInt(TerritoryAttachment::getProduction)
              .sum();
      final List<Unit> units =
          data.getMap().getTerritories().stream()
              .flatMap(t -> t.getUnitCollection().getUnits().stream())
              .filter(u -> u.isOwnedBy(p))
              .toList();
      final int tuv = TuvUtils.getTuv(units, costs.getCostsForTuv(p));
      final String wars =
          nations.stream()
              .filter(o -> !o.equals(p) && p.isAtWar(o))
              .map(Gw1936Playtest::shortName)
              .collect(Collectors.joining(" "));
      final long met = Objectives.of(p).stream().filter(Objectives::isMet).count();
      final double seconds = nanos.getOrDefault(p, 0L) / 1e9;
      rows.add(
          String.format(
              "| %d | %s | %s | %d | %d | %d | %s | %s | %d | %d | %d | %d | %.0f | %s |",
              round,
              date(round),
              p.getName(),
              land.size(),
              production,
              p.getResources().getQuantity(Constants.PUS),
              left.containsKey(p) ? String.valueOf(left.get(p)) : "-",
              bought.containsKey(p)
                  ? java.util.Arrays.stream(bought.get(p))
                      .mapToObj(String::valueOf)
                      .collect(Collectors.joining("/"))
                  : "-",
              units.size(),
              tuv,
              VictoryPoints.of(data, p),
              met,
              seconds,
              wars.isEmpty() ? "-" : wars));
      line.append(
          String.format(
              " %s %d/%d/%d", shortName(p), land.size(), production, VictoryPoints.of(data, p)));
    }
    final Map<String, Integer> points = VictoryPoints.byAlliance(data);
    allianceRows.add(
        String.format(
            "| %d | %s | %s |",
            round,
            date(round),
            points.entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue())
                .collect(Collectors.joining(", "))));
    final String fronts = fronts(costs);
    if (!fronts.isEmpty()) {
      frontRows.add(String.format("| %d | %s | %s |", round, date(round), fronts));
    }
    for (final GamePlayer p : nations) {
      if (!ARMIES.contains(p.getName())) {
        continue;
      }
      final String armies = armies(p, costs);
      if (!armies.isEmpty()) {
        armyRows.add(
            String.format("| %d | %s | %s | %s |", round, date(round), shortName(p), armies));
      }
    }
    noteChanges(round);
    log.info(
        "GW1936 round {} ({}): zones/production/VP{}; Alliances {}; {} min",
        round,
        date(round),
        line,
        points,
        String.format("%.0f", (System.nanoTime() - start) / 6e10));
    nanos.clear();
    left.clear();
    bought.clear();
  }

  /**
   * For each two listed nations at war that border each other by land: the value of the land units
   * each has in its own land zones next to the other's.
   */
  private String fronts(final TuvCostsCalculator costs) {
    final List<String> out = new ArrayList<>();
    for (int i = 0; i < nations.size(); i++) {
      for (int j = i + 1; j < nations.size(); j++) {
        final GamePlayer a = nations.get(i);
        final GamePlayer b = nations.get(j);
        if (!a.isAtWar(b)) {
          continue;
        }
        final int ab = front(a, b, costs);
        final int ba = front(b, a, costs);
        if (ab >= 0 && ba >= 0) {
          out.add(String.format("%s %d v %s %d", shortName(a), ab, shortName(b), ba));
        }
      }
    }
    return String.join("; ", out);
  }

  /** The Major Powers whose armies the report lists. */
  private static final List<String> ARMIES =
      List.of("Germany", "Italy", "Japan", "France", "Great_Britain", "USSR");

  /** The value of {@code p}'s land units in each land zone, the largest five, largest first. */
  private String armies(final GamePlayer p, final TuvCostsCalculator costs) {
    final Map<String, Integer> by = new LinkedHashMap<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater()) {
        continue;
      }
      final List<Unit> units =
          t.getUnitCollection().getUnits().stream()
              .filter(u -> u.isOwnedBy(p) && Matches.unitIsLand().test(u))
              .toList();
      final int tuv = TuvUtils.getTuv(units, costs.getCostsForTuv(p));
      if (tuv > 0) {
        by.put(t.getName(), tuv);
      }
    }
    return by.entrySet().stream()
        .sorted(
            Map.Entry.<String, Integer>comparingByValue()
                .reversed()
                .thenComparing(Map.Entry.comparingByKey()))
        .limit(5)
        .map(e -> e.getKey() + " " + e.getValue())
        .collect(Collectors.joining(", "));
  }

  /** {@code p}'s land units in its land zones next to {@code o}'s; -1 if none border them. */
  private int front(final GamePlayer p, final GamePlayer o, final TuvCostsCalculator costs) {
    boolean borders = false;
    final List<Unit> units = new ArrayList<>();
    for (final Territory t : data.getMap().getTerritories()) {
      if (t.isWater()
          || !t.isOwnedBy(p)
          || data.getMap().getNeighbors(t).stream()
              .noneMatch(n -> !n.isWater() && n.isOwnedBy(o))) {
        continue;
      }
      borders = true;
      t.getUnitCollection().getUnits().stream()
          .filter(u -> u.isOwnedBy(p) && Matches.unitIsLand().test(u))
          .forEach(units::add);
    }
    return borders ? TuvUtils.getTuv(units, costs.getCostsForTuv(p)) : -1;
  }

  /** Wars begun and surrenders since the last call, recorded as happening in {@code round}. */
  private void noteChanges(final int round) {
    for (final GamePlayer p : nations) {
      for (final GamePlayer o : data.getPlayerList().getPlayers()) {
        // a war between two listed nations is noted once, under the first name in order
        if (!o.equals(p)
            && p.isAtWar(o)
            && (!nations.contains(o) || p.getName().compareTo(o.getName()) < 0)) {
          note(round, p.getName() + " at war with " + o.getName());
        }
      }
      final PlayerAttachment pa = PlayerAttachment.get(p);
      if (pa != null && pa.isSurrendered()) {
        note(round, p.getName() + " surrenders");
      }
      // a Blitzkrieg (rule 15.1), with the land zones its first sequence took, recorded when its
      // second sequence starts
      for (final Abilities.Ability a : Abilities.of(p, Blitzkrieg.KIND)) {
        Abilities.recorded(p, a.name() + "#captured")
            .map(v -> v.split("\\|"))
            .ifPresent(
                parts ->
                    note(
                        Integer.parseInt(parts[0]),
                        p.getName()
                            + " uses Blitzkrieg"
                            + (parts.length > 1
                                ? " (first sequence: "
                                    + String.join(
                                        ", ", Arrays.asList(parts).subList(1, parts.length))
                                    + ")"
                                : " (first sequence: no land zone)")));
      }
    }
  }

  private void note(final int round, final String event) {
    if (firstRound.putIfAbsent(event, round) == null && round > 0) {
      events.computeIfAbsent(round, r -> new ArrayList<>()).add(event);
    }
  }

  private static String shortName(final GamePlayer p) {
    final String name = p.getName();
    return name.contains("_")
        ? name.chars()
            .filter(Character::isUpperCase)
            .mapToObj(c -> String.valueOf((char) c))
            .collect(Collectors.joining())
        : name.length() <= 5 ? name : name.substring(0, 3);
  }

  /** Round 1 is July 1936; rounds alternate July and January. */
  static String date(final int round) {
    return (round % 2 == 1 ? "Jul " : "Jan ") + (1936 + round / 2);
  }

  /** The round in which {@code event} first happened, or -1. */
  int roundOf(final String event) {
    final String war = " at war with ";
    if (!firstRound.containsKey(event) && event.contains(war)) {
      final String[] sides = event.split(war);
      return firstRound.getOrDefault(sides[1] + war + sides[0], -1);
    }
    return firstRound.getOrDefault(event, -1);
  }

  String report(final boolean gameOver, final String result) {
    final StringBuilder out = new StringBuilder();
    out.append("# GW1936 all-AI playtest\n\n");
    out.append(
        String.format(
            "Ended after round %d (%s), %s, in %.0f minutes. %s%n%n",
            data.getSequence().getRound() - (gameOver ? 0 : 1),
            gameOver ? "game over" : "round limit",
            date(data.getSequence().getRound() - (gameOver ? 0 : 1)),
            (System.nanoTime() - start) / 6e10,
            result));
    out.append(
"""
## History's dates

| Event | History | Game |
|---|---|---|
""");
    for (final String[] h : HISTORY) {
      final int r = roundOf(h[0]);
      out.append(
          String.format(
              "| %s | round %s (%s) | %s |%n",
              h[0],
              h[1],
              h[2],
              r < 0 ? "never" : r == 0 ? "at start" : "round " + r + " (" + date(r) + ")"));
    }
    out.append(
"""

## Wars begun and surrenders

""");
    events.forEach(
        (r, list) ->
            out.append(
                String.format("- Round %d (%s): %s%n", r, date(r), String.join("; ", list))));
    out.append(
"""

## Victory points by Alliance

| Round | Date | Points |
|---|---|---|
""");
    allianceRows.forEach(r -> out.append(r).append('\n'));
    out.append(
"""

## Fronts

For each two nations at war that border each other by land, the value (TUV) of the land units each has in its own land zones next to the other's, at the end of the round.

| Round | Date | Fronts |
|---|---|---|
""");
    frontRows.forEach(r -> out.append(r).append('\n'));
    out.append(
"""

## Armies

The value (TUV) of each listed Major Power's land units in its five largest land forces, by land zone, at the end of the round.

| Round | Date | Nation | Largest land forces |
|---|---|---|---|
""");
    armyRows.forEach(r -> out.append(r).append('\n'));
    out.append(
"""

## Nations by round

Zones: land zones owned; Prod: their production; IPP: held at the end of the round, after income; Left: IPP left unspent after its Place Units step; Bought: IPP its Purchase step spent on land, air and naval units, facilities, and other things (stage payments, upgrades, repairs); TUV: the value of its units; VP: its victory points; Obj: strategic objectives met; Sec: seconds its AI spent in the round; Wars: the nations listed here it is at war with.

| Round | Date | Nation | Zones | Prod | IPP | Left | Bought | Units | TUV | VP | Obj | Sec | Wars |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
""");
    rows.forEach(r -> out.append(r).append('\n'));
    return out.toString();
  }

  /** Writes the report to {@code file}, if one is given. */
  void write(final String file, final boolean gameOver, final String result) {
    final String report = report(gameOver, result);
    if (file == null || file.isBlank()) {
      return;
    }
    try {
      final Path path = Path.of(file);
      if (path.getParent() != null) {
        Files.createDirectories(path.getParent());
      }
      Files.writeString(path, report, StandardCharsets.UTF_8);
      log.info("GW1936 playtest report written to {}", file);
    } catch (final IOException e) {
      // keep the report in the log, so a long game is not lost
      log.warn("GW1936 playtest report not written to {}:\n{}", file, report, e);
    }
  }
}
