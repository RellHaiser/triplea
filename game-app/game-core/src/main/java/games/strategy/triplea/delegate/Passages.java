package games.strategy.triplea.delegate;

import games.strategy.engine.data.Change;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RelationshipTypeAttachment;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Passages (e.g. Global War 1936 rules 1.8, 1.13): moves between two sea zones that are not
 * otherwise joined, from the game property "Passages": for each, "name|sea|sea|land zones joined by
 * +|owner|units|per turn|flags joined by +", ";" between them.
 *
 * <ul>
 *   <li>A move from one sea zone straight to the other, when the units' movement does not allow it
 *       as an ordinary move, goes through the passage, as one sea zone.
 *   <li>Those that control it: the owner, or the possessors of all the land zones (two different
 *       possessors must both permit a nation). They and their allies (land zones) or they alone
 *       (owner) use it; another nation with the permission of each (PlayerAttachment passageGranted
 *       "Passage:Nation", given and withdrawn at any time through the Game menu) or a right of
 *       passage by treaty (RelationshipTypeAttachment rightOfPassage "Nation:Passage" of their
 *       relationship). No nation at war with one of them passes.
 *   <li>units "submarines" or "naval"; at most per turn of them each Player Turn, for each player
 *       (PlayerAttachment passageUsed "round:Passage", one entry for each unit); nonCombat: only in
 *       Non-combat Movement; wholeMove: the units start their move at either end and it uses all
 *       their movement.
 * </ul>
 *
 * <p>The AI neither uses passages nor permits them.
 */
public final class Passages {
  private Passages() {}

  /** A passage. */
  public record Passage(
      String name,
      Territory a,
      Territory b,
      List<Territory> possessor,
      @Nullable GamePlayer owner,
      String units,
      int perTurn,
      boolean nonCombat,
      boolean wholeMove) {}

  /** The game's passages. */
  public static List<Passage> all(final GameState data) {
    final String property = Properties.getPassages(data.getProperties());
    if (property == null || property.isBlank()) {
      return List.of();
    }
    final List<Passage> out = new ArrayList<>();
    for (final String entry : property.split(";")) {
      final String[] p = entry.split("\\|", -1);
      if (p.length < 8) {
        continue;
      }
      final List<Territory> possessor = new ArrayList<>();
      for (final String name : p[3].split("\\+")) {
        if (!name.isBlank()) {
          possessor.add(data.getMap().getTerritoryOrThrow(name));
        }
      }
      final List<String> flags = List.of(p[7].split("\\+"));
      out.add(
          new Passage(
              p[0],
              data.getMap().getTerritoryOrThrow(p[1]),
              data.getMap().getTerritoryOrThrow(p[2]),
              possessor,
              p[4].isBlank() ? null : data.getPlayerList().getPlayerId(p[4]),
              p[5],
              Integer.parseInt(p[6]),
              flags.contains("nonCombat"),
              flags.contains("wholeMove")));
    }
    return out;
  }

  /** The passage named {@code name}. */
  public static Optional<Passage> named(final GameState data, final @Nullable String name) {
    return name == null
        ? Optional.empty()
        : all(data).stream().filter(p -> p.name().equals(name)).findFirst();
  }

  /** The passage between {@code from} and {@code to}, either way. */
  public static Optional<Passage> between(final Territory from, final Territory to) {
    return all(from.getData()).stream()
        .filter(
            p ->
                (p.a().equals(from) && p.b().equals(to))
                    || (p.b().equals(from) && p.a().equals(to)))
        .findFirst();
  }

  /** The players that control {@code passage} now. */
  public static Set<GamePlayer> controllers(final Passage passage) {
    final Set<GamePlayer> out = new LinkedHashSet<>();
    if (passage.owner() != null) {
      out.add(passage.owner());
    }
    passage.possessor().forEach(t -> out.add(t.getOwner()));
    return out;
  }

  /** Whether {@code granter} permits {@code nation} to use {@code passage}. */
  public static boolean grants(
      final GamePlayer granter, final Passage passage, final GamePlayer nation) {
    final PlayerAttachment pa = PlayerAttachment.get(granter);
    return pa != null && pa.getPassageGranted().contains(passage.name() + ":" + nation.getName());
  }

  private static boolean hasRightOfPassage(
      final GameState data,
      final GamePlayer player,
      final GamePlayer controller,
      final Passage passage) {
    final RelationshipType type =
        data.getRelationshipTracker().getRelationshipType(player, controller);
    final RelationshipTypeAttachment rta = RelationshipTypeAttachment.get(type);
    return rta != null && rta.getRightOfPassage().contains(player.getName() + ":" + passage.name());
  }

  /** Whether {@code player} may use {@code passage} now. */
  public static boolean mayUse(
      final GameState data, final GamePlayer player, final Passage passage) {
    final Set<GamePlayer> controllers = controllers(passage);
    if (controllers.isEmpty()) {
      return false;
    }
    for (final GamePlayer c : controllers) {
      if (c.isNull() || player.isAtWar(c)) {
        return false;
      }
      final boolean may =
          c.equals(player)
              || (passage.owner() == null && player.isAllied(c))
              || grants(c, passage, player)
              || hasRightOfPassage(data, player, c, passage);
      if (!may) {
        return false;
      }
    }
    return true;
  }

  private static String entry(final GameState data, final Passage passage) {
    return data.getSequence().getRound() + ":" + passage.name();
  }

  /** How many units {@code player} has taken through {@code passage} this Player Turn. */
  public static int used(final GameState data, final GamePlayer player, final Passage passage) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null) {
      return 0;
    }
    final String entry = entry(data, passage);
    return (int) pa.getPassageUsed().stream().filter(entry::equals).count();
  }

  private static boolean isOfKind(final Passage passage, final Unit u) {
    return u.getUnitAttachment().isSea()
        && (!passage.units().equals("submarines") || AirPatrol.isSubmarine(u));
  }

  /** Why {@code player} may not move {@code units} through the passage {@code route} takes. */
  public static @Nullable String error(
      final GameState data,
      final GamePlayer player,
      final Collection<Unit> units,
      final Route route,
      final boolean nonCombat) {
    final Optional<Passage> found = between(route.getStart(), route.getEnd());
    if (found.isEmpty()) {
      return "There is no passage there";
    }
    final Passage passage = found.get();
    final String name = "the " + passage.name();
    if (passage.nonCombat() && !nonCombat) {
      return "Units go through " + name + " only in non-combat movement";
    }
    if (units.stream().anyMatch(u -> !isOfKind(passage, u) || !u.isOwnedBy(player))) {
      return passage.units().equals("submarines")
          ? "Only your own submarines go through " + name
          : "Only your own naval units go through " + name;
    }
    if (units.stream().anyMatch(Matches.unitHasMovementLeft().negate())) {
      return "The units have no movement left";
    }
    if (passage.wholeMove() && units.stream().anyMatch(Matches.unitHasMoved())) {
      return "Units going through " + name + " start their move at either end";
    }
    if (used(data, player, passage) + units.size() > passage.perTurn()) {
      return passage.perTurn()
          + (passage.perTurn() == 1 ? " unit" : " units")
          + " a turn may go through "
          + name;
    }
    if (!mayUse(data, player, passage)) {
      return player.getName().replace('_', ' ') + " may not use " + name;
    }
    if (nonCombat && route.getEnd().anyUnitsMatch(Matches.enemyUnit(player))) {
      return "Enemy units are at the other end of " + name;
    }
    return null;
  }

  /** The use of {@code passage} by {@code units}, counted against this Player Turn. */
  public static Change use(
      final GameState data,
      final GamePlayer player,
      final Passage passage,
      final Collection<Unit> units) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final String round = data.getSequence().getRound() + ":";
    final List<String> now = new ArrayList<>(pa.getPassageUsed());
    now.removeIf(e -> !e.startsWith(round));
    for (int i = 0; i < units.size(); i++) {
      now.add(entry(data, passage));
    }
    return ChangeFactory.attachmentPropertyChange(pa, now, "passageUsed");
  }

  /** {@code granter} permits {@code nation} to use {@code passage}, or withdraws it. */
  public static void grant(
      final IDelegateBridge bridge,
      final GamePlayer granter,
      final String passage,
      final GamePlayer nation,
      final boolean permit) {
    final PlayerAttachment pa = PlayerAttachment.get(granter);
    final String entry = passage + ":" + nation.getName();
    if (pa == null
        || named(bridge.getData(), passage).isEmpty()
        || pa.getPassageGranted().contains(entry) == permit) {
      return;
    }
    final List<String> now = new ArrayList<>(pa.getPassageGranted());
    if (permit) {
      now.add(entry);
    } else {
      now.remove(entry);
    }
    bridge
        .getHistoryWriter()
        .startEvent(
            granter.getName()
                + (permit ? " permits " : " withdraws the permission of ")
                + nation.getName()
                + " to use the "
                + passage);
    bridge.addChange(ChangeFactory.attachmentPropertyChange(pa, now, "passageGranted"));
  }

  /** The passages {@code player} controls, alone or with another. */
  public static List<Passage> controlled(final GameState data, final GamePlayer player) {
    return all(data).stream().filter(p -> controllers(p).contains(player)).toList();
  }
}
