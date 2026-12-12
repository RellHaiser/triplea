package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Capitals that move (e.g. Global War 1936 rule 10.10.3: "Great Britain, France, Free France, USA
 * and USSR must relocate their Capital if it is captured. They may move it back to its original
 * location on their turn if it is no longer Enemy-possessed. If having a Home Country, while their
 * Capital is relocated, the new location is considered Home Country."), for players with
 * PlayerAttachment capitalMoves.
 *
 * <ul>
 *   <li>At the end of each Combat Phase (the user's reading), a player that no longer holds its
 *       Capital must move it: to a land zone it possesses of its capitalMoves, any of its Home
 *       Country ("homeCountry") or any at all ("possessed"), or to its original location once it
 *       possesses it again. With none it keeps the Capital it lost until one qualifies.
 *   <li>A land zone capitalMoves names may also be an ally's, even another's Capital (the user's
 *       reading, 2026-12-11: Great Britain may move its Capital to ANZAC's Sydney or FEC's
 *       Calcutta). The Capital is held while the ally possesses it: TerritoryAttachment
 *       capitalsAlso and holdsCapital.
 *   <li>At the start of its Purchase step it may move the Capital back to its original location
 *       once it possesses it again (my reading of "no longer Enemy-possessed": a land zone
 *       liberated by a Major Power's ally is returned to it, rule 10.10.1).
 *   <li>While the Capital is moved, its land zone is in the player's Home Country, if it has one.
 * </ul>
 *
 * <p>The IPP lost with a Capital (rule 10.10.2) are PlayerAttachment destroysPUs (BattleTracker).
 */
public final class Capitals {
  public static final String HOME_COUNTRY = "homeCountry";
  public static final String POSSESSED = "possessed";

  private Capitals() {}

  private static boolean moves(final @Nullable GamePlayer player) {
    final PlayerAttachment pa =
        player == null || player.isNull() ? null : PlayerAttachment.get(player);
    return pa != null && !pa.getCapitalMoves().isEmpty();
  }

  private static boolean isCapital(final Territory t) {
    return TerritoryAttachment.get(t).map(TerritoryAttachment::isCapital).orElse(false);
  }

  /** The land zones {@code player}'s Capital may move to now. */
  public static List<Territory> options(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final List<Territory> capitals = TerritoryAttachment.getAllCapitals(player, data.getMap());
    final Set<Territory> out = new LinkedHashSet<>();
    for (final String move : pa.getCapitalMoves()) {
      switch (move) {
        case HOME_COUNTRY -> out.addAll(pa.getHomeCountry());
        case POSSESSED -> out.addAll(data.getMap().getTerritories());
        default -> {
          // named: also an ally's land zone, and another's Capital
          final Territory t = data.getMap().getTerritoryOrThrow(move);
          if (!t.getOwner().isNull() && (t.isOwnedBy(player) || player.isAllied(t.getOwner()))) {
            out.add(t);
          }
        }
      }
    }
    original(data, player).ifPresent(out::add);
    return out.stream()
        .filter(t -> !t.isWater() && !capitals.contains(t))
        .filter(
            t ->
                (t.isOwnedBy(player) && !isCapital(t))
                    || pa.getCapitalMoves().contains(t.getName()))
        .sorted(
            Comparator.comparingInt((Territory t) -> -TerritoryAttachment.getProduction(t))
                .thenComparing(Territory::getName))
        .toList();
  }

  private static Optional<Territory> original(final GameState data, final GamePlayer player) {
    final String name = PlayerAttachment.get(player).getCapitalOriginally();
    return name == null ? Optional.empty() : Optional.of(data.getMap().getTerritoryOrThrow(name));
  }

  /** Each player that lost its Capital moves it, where it can. */
  public static void afterCombat(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    for (final GamePlayer player : data.getPlayerList().getPlayers()) {
      if (!moves(player)
          || Surrender.hasSurrendered(player)
          || Eliminations.isEliminated(data, player)) {
        continue;
      }
      final List<Territory> capitals = TerritoryAttachment.getAllCapitals(player, data.getMap());
      if (capitals.isEmpty()
          || capitals.stream().anyMatch(t -> TerritoryAttachment.holdsCapital(player, t))) {
        continue;
      }
      final List<Territory> options = options(data, player);
      if (options.isEmpty()) {
        continue;
      }
      final Territory to =
          ask(
              bridge,
              player,
              CivilWarChoice.CAPITAL,
              name(player)
                  + " has lost its Capital, "
                  + capitals.get(0).getName()
                  + ", and must move it. Which land zone becomes its Capital?",
              options);
      move(bridge, player, capitals, to, "moves its Capital to " + to.getName());
    }
  }

  /** At the start of {@code player}'s Purchase step: it may move its Capital back. */
  public static void moveBack(final IDelegateBridge bridge, final GamePlayer player) {
    if (!moves(player)) {
      return;
    }
    final GameData data = bridge.getData();
    final Territory home = original(data, player).orElse(null);
    final List<Territory> capitals = TerritoryAttachment.getAllCapitals(player, data.getMap());
    if (home == null || !home.isOwnedBy(player) || capitals.contains(home)) {
      return;
    }
    final List<Territory> options = new ArrayList<>(List.of(home));
    capitals.stream()
        .filter(t -> TerritoryAttachment.holdsCapital(player, t))
        .forEach(options::add);
    final Territory to =
        options.size() == 1
            ? home
            : ask(
                bridge,
                player,
                CivilWarChoice.CAPITAL_BACK,
                name(player)
                    + " possesses "
                    + home.getName()
                    + " again. Move its Capital back there, or keep it in "
                    + options.get(1).getName()
                    + "?",
                options);
    if (to.equals(home)) {
      move(bridge, player, capitals, home, "moves its Capital back to " + home.getName());
    }
  }

  private static void move(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final List<Territory> from,
      final Territory to,
      final String what) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    final CompositeChange change = new CompositeChange();
    for (final Territory t : from) {
      TerritoryAttachment.get(t).ifPresent(ta -> change.add(leave(ta, player)));
    }
    TerritoryAttachment.get(to).ifPresent(ta -> change.add(enter(ta, player)));
    final boolean back = to.getName().equals(pa.getCapitalOriginally());
    if (back) {
      change.add(ChangeFactory.attachmentPropertyReset(pa, "capitalOriginally"));
    } else if (pa.getCapitalOriginally() == null && !from.isEmpty()) {
      change.add(
          ChangeFactory.attachmentPropertyChange(pa, from.get(0).getName(), "capitalOriginally"));
    }
    // "while their Capital is relocated, the new location is considered Home Country"
    if (!pa.getHomeCountry().isEmpty()) {
      final Set<Territory> home = new LinkedHashSet<>(pa.getHomeCountry());
      final @Nullable String added = pa.getCapitalHomeAdded();
      if (added != null) {
        home.remove(bridge.getData().getMap().getTerritoryOrThrow(added));
        change.add(ChangeFactory.attachmentPropertyReset(pa, "capitalHomeAdded"));
      }
      if (!back && home.add(to)) {
        change.add(ChangeFactory.attachmentPropertyChange(pa, to.getName(), "capitalHomeAdded"));
      }
      change.add(ChangeFactory.attachmentPropertyChange(pa, home, "homeCountry"));
    }
    bridge.getHistoryWriter().startEvent(name(player) + " " + what);
    bridge.addChange(change);
  }

  /** The change that takes {@code player}'s Capital off {@code ta}'s land zone. */
  private static CompositeChange leave(final TerritoryAttachment ta, final GamePlayer player) {
    final CompositeChange change = new CompositeChange();
    if (ta.getCapitalsAlso().contains(player.getName())) {
      final List<String> others = new ArrayList<>(ta.getCapitalsAlso());
      others.remove(player.getName());
      change.add(ChangeFactory.attachmentPropertyReset(ta, "capitalsAlso"));
      if (!others.isEmpty()) {
        change.add(ChangeFactory.attachmentPropertyChange(ta, others, "capitalsAlso"));
      }
    } else if (ta.getCapital().filter(player.getName()::equals).isPresent()) {
      change.add(ChangeFactory.attachmentPropertyReset(ta, "capital"));
    }
    return change;
  }

  /** The change that puts {@code player}'s Capital in {@code ta}'s land zone. */
  private static CompositeChange enter(final TerritoryAttachment ta, final GamePlayer player) {
    final CompositeChange change = new CompositeChange();
    if (ta.isCapital()) {
      final List<String> others = new ArrayList<>(ta.getCapitalsAlso());
      others.add(player.getName());
      change.add(ChangeFactory.attachmentPropertyReset(ta, "capitalsAlso"));
      change.add(ChangeFactory.attachmentPropertyChange(ta, others, "capitalsAlso"));
    } else {
      change.add(ChangeFactory.attachmentPropertyChange(ta, player.getName(), "capital"));
    }
    return change;
  }

  private static String name(final GamePlayer player) {
    return player.getName().replace('_', ' ');
  }

  private static Territory ask(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final CivilWarChoice choice,
      final String question,
      final List<Territory> options) {
    if (options.size() == 1) {
      return options.get(0);
    }
    final Player remote = bridge.getRemotePlayer(player);
    final Territory answer =
        remote == null ? null : remote.chooseCivilWarZone(player, choice, question, options);
    return answer != null && options.contains(answer) ? answer : options.get(0);
  }
}
