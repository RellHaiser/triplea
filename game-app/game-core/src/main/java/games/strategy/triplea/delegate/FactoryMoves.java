package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.delegate.Abilities.Ability;
import games.strategy.triplea.delegate.data.FactoryMoveOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Factories moved by rail (e.g. Global War 1936 rule 15.3, the USSR's Factory Movement: "Once at
 * war with a Major Power, USSR may use 1 Strategic Rail Move to move a Minor or Medium Factory and
 * 2 Strategic Rail Moves to move a Major Factory within Soviet Home Country").
 *
 * <p>An ability of kind "factoryMovement" ({@link Abilities}): while the nation is at war with a
 * Major Power, at the start of its Non-combat Movement (before its units move), it may move its
 * factories of {@code units} (1 Strategic Rail Move each) and {@code unitsTwoMoves} (2) by rail
 * ({@link StrategicRail#routes}) from a zone of its Home Country to another, through its Home
 * Country, within the rail capacity it has left. A factory moves once a Player Turn, in whatever
 * state of damage it is, and produces nothing and may not be upgraded that Player Turn (its
 * technology rolls and repairs come in the Production Phase, before it moves).
 *
 * <p>With the strategic objective {@code anywhereWith} completed, one factory of {@code
 * anywhereUnits} a Player Turn may move anywhere by rail, ignoring gauge changes, for 1 Strategic
 * Rail Move ("Access to the Mediterranean").
 *
 * <p>Each move is recorded in PlayerAttachment abilitiesUsed as "name#unit id" = "round,rail
 * moves,regions joined by +,1 if anywhere else 0".
 */
@UtilityClass
public final class FactoryMoves {
  public static final String KIND = "factoryMovement";

  /** A move and the route it takes. */
  private record Move(FactoryMoveOption option, Route route) {}

  private static Optional<Ability> ability(final @Nullable GamePlayer nation) {
    return Abilities.of(nation, KIND).stream().findFirst();
  }

  /** The Strategic Rail Moves a factory of {@code type} takes; 0 if it may not move. */
  private static int railMoves(final Ability a, final UnitType type) {
    if (a.list("units").contains(type.getName())) {
      return 1;
    }
    return a.list("unitsTwoMoves").contains(type.getName()) ? 2 : 0;
  }

  /** What was recorded for {@code key} this round: round, rail moves, regions, anywhere. */
  private static Optional<String[]> thisRound(
      final GamePlayer nation, final String key, final int round) {
    return Abilities.recorded(nation, key)
        .map(v -> v.split(",", -1))
        .filter(v -> v.length == 4 && v[0].equals(String.valueOf(round)));
  }

  private static List<String[]> movesThisRound(final GamePlayer nation, final Ability a) {
    final PlayerAttachment pa = PlayerAttachment.get(nation);
    if (pa == null) {
      return List.of();
    }
    final int round = nation.getData().getSequence().getRound();
    final String prefix = a.name() + "#";
    final List<String[]> out = new ArrayList<>();
    for (final String entry : pa.getAbilitiesUsed()) {
      if (entry.startsWith(prefix)) {
        final String key = entry.substring(0, entry.indexOf('='));
        thisRound(nation, key, round).ifPresent(out::add);
      }
    }
    return out;
  }

  /** The rail capacity in {@code region} that {@code player}'s factory moves used this turn. */
  public static int railUsed(final GamePlayer player, final String region) {
    int used = 0;
    for (final Ability a : Abilities.of(player, KIND)) {
      for (final String[] move : movesThisRound(player, a)) {
        if (Set.of(move[2].split("\\+")).contains(region)) {
          used += Integer.parseInt(move[1]);
        }
      }
    }
    return used;
  }

  /** Whether {@code factory} was moved this Player Turn: it produces nothing and isn't upgraded. */
  public static boolean movedThisTurn(final Unit factory) {
    final GamePlayer owner = factory.getOwner();
    return ability(owner)
        .filter(
            a ->
                thisRound(
                        owner,
                        a.name() + "#" + factory.getId(),
                        owner.getData().getSequence().getRound())
                    .isPresent())
        .isPresent();
  }

  /** Whether {@code nation} may move factories now: it has the ability and is at war. */
  public static boolean mayMove(final GameData data, final GamePlayer nation) {
    return ability(nation).isPresent()
        && StrategicRail.inUse(data)
        && WarDiscount.atWarWithMajorPower(data, nation)
        && !Blitzkrieg.holdsRail(data, nation);
  }

  private static boolean anywhereAvailable(final Ability a, final GamePlayer nation) {
    final String objective = a.get("anywhereWith");
    if (objective == null
        || Objectives.of(nation).stream()
            .noneMatch(
                o -> o.name().equals(objective) && Objectives.isMet(o) && !Objectives.isLost(o))) {
      return false;
    }
    return movesThisRound(nation, a).stream().noneMatch(m -> m[3].equals("1"));
  }

  /** The factory moves {@code nation} may make now. */
  public static List<FactoryMoveOption> options(final GameData data, final GamePlayer nation) {
    return moves(data, nation).stream().map(Move::option).toList();
  }

  private static List<Move> moves(final GameData data, final GamePlayer nation) {
    final List<Move> out = new ArrayList<>();
    final Ability a = ability(nation).orElse(null);
    if (a == null || !mayMove(data, nation)) {
      return out;
    }
    final boolean anywhere = anywhereAvailable(a, nation);
    final Map<String, Integer> left = StrategicRail.left(data, nation, List.of());
    final var tracker = data.getBattleDelegate().getBattleTracker();
    for (final Territory from : data.getMap().getTerritories()) {
      if (from.isWater() || !from.isOwnedBy(nation) || tracker.wasConquered(from)) {
        continue;
      }
      for (final Unit u : from.getUnits()) {
        if (!u.isOwnedBy(nation)
            || u.getTransportedBy() != null
            || movedThisTurn(u)
            || railMoves(a, u.getType()) == 0) {
          continue;
        }
        final int cost = railMoves(a, u.getType());
        final Set<Territory> offered = new java.util.HashSet<>();
        if (PlayerAttachment.isHomeCountry(nation, from)) {
          for (final Map.Entry<Territory, Route> e :
              StrategicRail.routes(
                      data, nation, from, t -> PlayerAttachment.isHomeCountry(nation, t), false)
                  .entrySet()) {
            if (fits(left, e.getValue(), cost)) {
              out.add(
                  new Move(new FactoryMoveOption(u, from, e.getKey(), cost, false), e.getValue()));
              offered.add(e.getKey());
            }
          }
        }
        if (anywhere && a.list("anywhereUnits").contains(u.getType().getName())) {
          for (final Map.Entry<Territory, Route> e :
              StrategicRail.routes(data, nation, from, t -> true, true).entrySet()) {
            if (!offered.contains(e.getKey()) && fits(left, e.getValue(), 1)) {
              out.add(new Move(new FactoryMoveOption(u, from, e.getKey(), 1, true), e.getValue()));
            }
          }
        }
      }
    }
    return out;
  }

  private static boolean fits(final Map<String, Integer> left, final Route route, final int cost) {
    return StrategicRail.regions(route).stream()
        .allMatch(region -> left.getOrDefault(region, 0) >= cost);
  }

  /**
   * The start of {@code player}'s Non-combat Movement: it moves factories, one at a time, until it
   * declines or has none it may move.
   */
  static void atNonCombatMoveStart(final IDelegateBridge bridge, final GamePlayer player) {
    final GameData data = bridge.getData();
    final Ability a = ability(player).orElse(null);
    if (a == null) {
      return;
    }
    final Player remote = bridge.getRemotePlayer(player);
    // each move uses a factory or rail capacity, so this ends; the bound is a safeguard
    for (int i = 0; i < 50 && remote != null; i++) {
      final List<FactoryMoveOption> options = options(data, player);
      if (options.isEmpty()) {
        return;
      }
      final String question =
          player.getName().replace('_', ' ')
              + ": move a factory by rail ("
              + a.name()
              + ")? A factory moved produces nothing and cannot be upgraded this Player Turn.";
      final FactoryMoveOption chosen = remote.chooseFactoryMove(player, question, options);
      if (chosen == null || !move(bridge, player, chosen)) {
        return;
      }
    }
  }

  /** Makes {@code chosen}, if {@code player} may make it now; whether it did. */
  public static boolean move(
      final IDelegateBridge bridge, final GamePlayer player, final FactoryMoveOption chosen) {
    final GameData data = bridge.getData();
    final Ability a = ability(player).orElse(null);
    if (a == null) {
      return false;
    }
    final Move m =
        moves(data, player).stream()
            .filter(
                x ->
                    x.option().getFactory().equals(chosen.getFactory())
                        && x.option().getTo().equals(chosen.getTo())
                        && x.option().isAnywhere() == chosen.isAnywhere())
            .findFirst()
            .orElse(null);
    if (m == null) {
      return false;
    }
    final FactoryMoveOption o = m.option();
    final Unit factory = o.getFactory();
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.moveUnits(o.getFrom(), o.getTo(), List.of(factory)));
    change.add(ChangeFactory.unitPropertyChange(factory, 0, Unit.PropertyName.PRODUCTION_LIMIT));
    change.add(
        Abilities.recordChange(
            player,
            a.name() + "#" + factory.getId(),
            data.getSequence().getRound()
                + ","
                + o.getRailMoves()
                + ","
                + String.join("+", StrategicRail.regions(m.route()))
                + ","
                + (o.isAnywhere() ? "1" : "0")));
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " moves its "
                + factory.getType().getName()
                + " from "
                + o.getFrom().getName()
                + " to "
                + o.getTo().getName()
                + " by rail ("
                + a.name()
                + (o.isAnywhere() ? ", outside its Home Country" : "")
                + ", "
                + o.getRailMoves()
                + (o.getRailMoves() == 1 ? " Strategic Rail Move" : " Strategic Rail Moves")
                + "): it produces nothing this Player Turn",
            List.of(factory));
    bridge.addChange(change);
    return true;
  }
}
