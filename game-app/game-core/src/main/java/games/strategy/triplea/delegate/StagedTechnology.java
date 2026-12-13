package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.TechnologyFrontier;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.random.IRandomStats.DiceType;
import games.strategy.triplea.Properties;
import games.strategy.triplea.UnitUtils;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TechAbilityAttachment;
import games.strategy.triplea.delegate.data.TechResults;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;

/**
 * Technology researched in stages (e.g. Global War 1936 rule 8.2), with the property "Staged
 * Technology".
 *
 * <p>Each of a player's technology categories is one technology, its advances the stages in order
 * (e.g. "Radar Stage I", "Radar Stage II", "Radar Stage III", "Radar"). A roll gains the next
 * advance when the die shows at least its TechAbilityAttachment stageRoll; an advance with
 * stageNotBeforeRound cannot be rolled for before that round. Rolls are free: each undamaged unit
 * with UnitAttachment techRolls, in a territory its owner holds, gives that many a turn, and a
 * technology is rolled for at most once a turn. Players the player shares technology with
 * (PlayerAttachment shareTechnology) add their units' rolls and gain its advances with it. A player
 * whose income is below its PlayerAttachment techMinimumIncome has no rolls.
 */
@UtilityClass
public final class StagedTechnology {

  /**
   * A technology the player may research: its next advance ({@code null} when complete), how many
   * of its advances the player has, the least roll for the next and whether it may be rolled for
   * this round.
   */
  public record Option(
      TechnologyFrontier technology,
      @Nullable TechAdvance next,
      int stage,
      int stages,
      int roll,
      boolean available) {

    public boolean isComplete() {
      return next == null;
    }

    public String getName() {
      return technology.getName();
    }
  }

  public static boolean inUse(final GameState data) {
    return Properties.getStagedTechnology(data.getProperties());
  }

  /** The player's income: what its territories produce, less its income shortfall. */
  public static int income(final GameState data, final GamePlayer player) {
    final int production =
        Inefficiency.counted(
            data,
            player,
            AbstractEndTurnDelegate.getProduction(
                data.getMap().getTerritoriesOwnedBy(player), data));
    return production - Math.min(PlayerAttachment.getIncomeShortfall(player), production);
  }

  /** The player and those it shares technology with. */
  public static Set<GamePlayer> sharing(final GamePlayer player) {
    final Set<GamePlayer> players = new LinkedHashSet<>();
    players.add(player);
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa != null) {
      players.addAll(pa.getShareTechnology());
    }
    return players;
  }

  /** How many technology rolls the player has this turn. */
  public static int rolls(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    // rule 14.3.1: KMT and CCP develop technology once evolved to Major Powers
    if (pa != null && pa.getEvolvesAt() > 0 && !pa.isMajorPower()) {
      return 0;
    }
    // a treaty's rolls, whatever the income (e.g. Global War 1936 rule 6.4)
    final int extra =
        (pa == null ? 0 : pa.getExtraTechRolls())
            // strategic objectives' rolls (e.g. Global War 1936 rule 3.3, Rapid Industrialization)
            + ObjectiveBonuses.techRolls(player);
    if (pa != null && income(data, player) < pa.getTechMinimumIncome()) {
      return extra;
    }
    final Set<GamePlayer> owners = sharing(player);
    int rolls = extra;
    for (final Territory t : data.getMap().getTerritories()) {
      for (final Unit u : t.getUnits()) {
        final int n = u.getUnitAttachment().getTechRolls();
        if (n > 0
            && owners.contains(u.getOwner())
            && t.getOwner().equals(u.getOwner())
            && u.getUnitDamage() == 0
            && !u.getDisabled()) {
          rolls += n;
        }
      }
    }
    return rolls;
  }

  /** The player's technologies and how far it has researched each. */
  public static List<Option> options(final GameData data, final GamePlayer player) {
    final int round = data.getSequence().getRound();
    final List<Option> options = new ArrayList<>();
    for (final TechnologyFrontier tech : TechAdvance.getPlayerTechCategories(player)) {
      final List<TechAdvance> stages = tech.getTechs();
      int held = 0;
      while (held < stages.size() && stages.get(held).hasTech(player.getTechAttachment())) {
        held++;
      }
      if (held == stages.size()) {
        options.add(new Option(tech, null, held, stages.size(), -1, false));
        continue;
      }
      final TechAdvance next = stages.get(held);
      final TechAbilityAttachment taa = TechAbilityAttachment.get(next);
      final int roll =
          taa != null && taa.getStageRoll() > 0 ? taa.getStageRoll() : data.getDiceSides();
      final boolean available = taa == null || round >= taa.getStageNotBeforeRound();
      options.add(new Option(tech, next, held, stages.size(), roll, available));
    }
    return options;
  }

  /** Whether the player may still roll this turn, having rolled for {@code rolled} already. */
  public static boolean canRoll(
      final GameData data, final GamePlayer player, final Collection<String> rolled) {
    return rolls(data, player) > rolled.size()
        && options(data, player).stream()
            .anyMatch(o -> o.available() && !rolled.contains(o.getName()));
  }

  /**
   * Rolls once for each of {@code chosen}, having rolled for {@code rolled} already this turn, and
   * gives the player (and those it shares technology with) the advances its rolls gain.
   */
  public static TechResults roll(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final List<TechnologyFrontier> chosen,
      final Collection<String> rolled) {
    final GameData data = bridge.getData();
    final Map<String, Option> byName = new HashMap<>();
    options(data, player).forEach(o -> byName.put(o.getName(), o));
    final Set<String> names = new HashSet<>();
    final List<Option> toRoll = new ArrayList<>();
    for (final TechnologyFrontier tech : chosen) {
      final Option o = byName.get(tech.getName());
      if (o == null || o.isComplete()) {
        return new TechResults(tech.getName() + " cannot be researched");
      }
      if (!o.available()) {
        return new TechResults(tech.getName() + " cannot be rolled for yet");
      }
      if (rolled.contains(o.getName()) || !names.add(o.getName())) {
        return new TechResults(tech.getName() + " may be rolled for only once a turn");
      }
      toRoll.add(o);
    }
    final int rolls = rolls(data, player) - rolled.size();
    if (toRoll.size() > rolls) {
      return new TechResults("Only " + Math.max(0, rolls) + " technology rolls left this turn");
    }
    if (toRoll.isEmpty()) {
      return new TechResults(new int[0], 0, 0, List.of());
    }
    final int[] dice =
        bridge.getRandom(
            data.getDiceSides(),
            toRoll.size(),
            player,
            DiceType.TECH,
            player.getName() + " rolls for technology");
    bridge.getHistoryWriter().startEvent(player.getName() + " rolls for technology");
    final List<String> gained = new ArrayList<>();
    for (int i = 0; i < toRoll.size(); i++) {
      final Option o = toRoll.get(i);
      final int value = dice[i] + 1;
      final boolean success = value >= o.roll();
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              String.format(
                  "%s: rolled %d, needs %d+: %s",
                  o.getName(),
                  value,
                  o.roll(),
                  success ? "gains " + o.next().getName() : "no progress"));
      if (success) {
        gained.add(o.next().getName());
        grant(bridge, player, o.next());
      }
    }
    return new TechResults(dice, 0, gained.size(), gained);
  }

  /** Gives {@code advance} to the player and to those it shares technology with. */
  static void grant(
      final IDelegateBridge bridge, final GamePlayer player, final TechAdvance advance) {
    for (final GamePlayer p : sharing(player)) {
      if (advance.hasTech(p.getTechAttachment())) {
        continue;
      }
      TechTracker.addAdvance(p, bridge, advance);
      final TechAbilityAttachment taa = TechAbilityAttachment.get(advance);
      if (taa != null) {
        taa.getUnitsBecome().forEach((from, to) -> convert(bridge, p, from, to));
      }
    }
  }

  /** Turns the player's units of type {@code from}, on the map and in hand, into {@code to}. */
  private static void convert(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final UnitType from,
      final UnitType to) {
    final CompositeChange change = new CompositeChange();
    int count = 0;
    for (final Territory t : bridge.getData().getMap().getTerritories()) {
      final List<Unit> old =
          t.getMatches(u -> u.getType().equals(from) && u.getOwner().equals(player));
      for (final Unit u : old) {
        final Unit unit = to.create(player);
        change.add(ChangeFactory.addUnits(t, List.of(unit)));
        change.add(UnitUtils.translateAttributesToOtherUnits(u, List.of(unit), t));
        if (u.getTransportedBy() != null) {
          change.add(
              ChangeFactory.unitPropertyChange(
                  unit, u.getTransportedBy(), Unit.PropertyName.TRANSPORTED_BY));
        }
        change.add(ChangeFactory.removeUnits(t, List.of(u)));
        count++;
      }
    }
    final List<Unit> held = player.getUnitCollection().getMatches(u -> u.getType().equals(from));
    if (!held.isEmpty()) {
      change.add(ChangeFactory.addUnits(player, to.create(held.size(), player)));
      change.add(ChangeFactory.removeUnits(player, held));
      count += held.size();
    }
    if (!change.isEmpty()) {
      bridge.addChange(change);
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              String.format(
                  "%s's %d %s become %s", player.getName(), count, from.getName(), to.getName()));
    }
  }
}
