package games.strategy.triplea.delegate.battle;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.RelationshipTracker.RelatedPlayers;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.RelationshipTypeAttachment;
import games.strategy.triplea.delegate.Campaign;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.MonroeDoctrine;
import games.strategy.triplea.delegate.Surrender;
import games.strategy.triplea.delegate.TerritoryEffectHelper;
import games.strategy.triplea.formatter.MyFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import org.triplea.java.collections.IntegerMap;

/**
 * Attacks made at peace, at the end of the step player's combat movement: border clashes (Global
 * War 1936 rule 10.5.2), the Monroe Doctrine's attacks (rule 5.5, {@link MonroeDoctrine}) and those
 * after a campaign (rule 14.2, {@link Campaign}). The players stay at peace: they are at war only
 * for the battle.
 *
 * <ul>
 *   <li>A player with PlayerAttachment borderClash "Nation:Zone+Zone[:Declarer:Nation]" may attack
 *       the nation's units in those land zones, while at peace with it, from land zones it
 *       possesses beside them, once the declarer is at war with that nation; not while a treaty
 *       between them (RelationshipTypeAttachment noBorderClashes) is in force. "In 1 round of
 *       combat. All units must start and end in the bordering land zones (aircraft may not be
 *       brought in from different zones). Militia may not be used by the Attacker." Units that have
 *       moved, and those that may not combat move (Militia), stay out. The survivors go back and
 *       may not move again this turn; nothing is conquered. Fortifications guard the border
 *       attacked across.
 *   <li>The holder of the Monroe Doctrine may attack units of its monroeAgainst nations, while at
 *       peace with them, in a zone that is a land zone of the Americas or beside one, with units
 *       beside it that may move into it; a whole battle, which may conquer the land zone. Aircraft
 *       go back to where they came from.
 *   <li>After a campaign has been won, its Major Power and the campaignPeaceAttacksBy players may
 *       attack each other's units in the campaignPeaceAttacksIn land zones, as the Monroe
 *       Doctrine's attacks (the user's reading).
 * </ul>
 *
 * <p>A human player is asked, for each zone, which units attack (none for no attack); the AI
 * attacks where its units should make hits worth more than those they take.
 */
public final class PeaceAttacks {
  private PeaceAttacks() {}

  /** An attack that may be made: where, on whom, and with which units from where. */
  record Option(
      Territory site,
      List<Unit> defenders,
      Map<Unit, Territory> attackers,
      boolean clash,
      String what,
      String question) {}

  /** At the end of the step player's combat movement: its attacks at peace. */
  public static void afterCombatMove(final IDelegateBridge bridge) {
    final GameData data = bridge.getData();
    final GamePlayer player = bridge.getGamePlayer();
    if (player == null || player.isNull() || Surrender.hasSurrendered(player)) {
      return;
    }
    final Set<Territory> attacked = new LinkedHashSet<>();
    while (true) {
      final List<Option> options = new ArrayList<>(clashes(data, player));
      options.addAll(monroeAttacks(data, player));
      options.addAll(campaignAttacks(data, player));
      options.removeIf(o -> attacked.contains(o.site()));
      if (options.isEmpty()) {
        return;
      }
      final Option option = options.get(0);
      attacked.add(option.site());
      final List<Unit> chosen = choose(bridge, player, option);
      if (!chosen.isEmpty()) {
        fight(bridge, player, option, chosen);
      }
    }
  }

  // --- the options -------------------------------------------------------------------------------

  /** Whether the players may clash: not while a treaty against border clashes is in force. */
  private static boolean mayClash(
      final GameState data, final GamePlayer player, final GamePlayer nation) {
    if (player.equals(nation)
        || player.isAtWar(nation)
        || player.isAllied(nation)
        || Surrender.hasSurrendered(nation)) {
      return false;
    }
    final RelationshipType type = data.getRelationshipTracker().getRelationshipType(player, nation);
    final RelationshipTypeAttachment rta = RelationshipTypeAttachment.get(type);
    return rta == null || !rta.isNoBorderClashes();
  }

  static List<Option> clashes(final GameState data, final GamePlayer player) {
    final PlayerAttachment pa = PlayerAttachment.get(player);
    if (pa == null) {
      return List.of();
    }
    final List<Option> out = new ArrayList<>();
    for (final String entry : pa.getBorderClash()) {
      final String[] parts = entry.split(":");
      final GamePlayer nation = data.getPlayerList().getPlayerId(parts[0]);
      if (nation == null || !mayClash(data, player, nation)) {
        continue;
      }
      if (parts.length >= 4) {
        final GamePlayer declarer = data.getPlayerList().getPlayerId(parts[2]);
        final GamePlayer on = data.getPlayerList().getPlayerId(parts[3]);
        if (declarer == null || on == null || !declarer.isAtWar(on)) {
          continue;
        }
      }
      for (final String name : parts[1].split("\\+")) {
        final Territory site = data.getMap().getTerritoryOrNull(name);
        if (site == null || !site.isOwnedBy(nation)) {
          continue;
        }
        final List<Unit> defenders =
            site.getMatches(Matches.unitIsOwnedBy(nation).and(Matches.unitIsNotInfrastructure()));
        if (defenders.isEmpty()) {
          continue;
        }
        final Map<Unit, Territory> attackers = new LinkedHashMap<>();
        for (final Territory from : data.getMap().getNeighbors(site, Matches.territoryIsLand())) {
          if (!from.isOwnedBy(player)) {
            continue;
          }
          from.getMatches(
                  Matches.unitIsOwnedBy(player)
                      .and(Matches.unitIsNotInfrastructure())
                      .and(Matches.unitIsLand().or(Matches.unitIsAir()))
                      .and(Matches.unitHasNotMoved())
                      .and(Matches.unitCanNotMoveDuringCombatMove().negate())
                      .and(Matches.unitIsNotDisabled()))
              .forEach(u -> attackers.put(u, from));
        }
        if (!attackers.isEmpty()) {
          out.add(
              new Option(
                  site,
                  defenders,
                  attackers,
                  true,
                  "clashes at the border with %s",
                  "Border clash (one round, nothing is conquered): attack the units of "
                      + nation.getName()
                      + " in "
                      + site.getName()
                      + " from your land zones beside it? Choose the units that attack, or none."));
        }
      }
    }
    return out;
  }

  static List<Option> monroeAttacks(final GameState data, final GamePlayer player) {
    final Predicate<GamePlayer> target = MonroeDoctrine.isTarget(player);
    if (MonroeDoctrine.guardian(data).filter(player::equals).isEmpty()) {
      return List.of();
    }
    final Predicate<Unit> enemy =
        u -> target.test(u.getOwner()) && mayClashMonroe(player, u.getOwner());
    final List<Option> out = new ArrayList<>();
    for (final Territory site : data.getMap().getTerritories()) {
      final boolean americas = MonroeDoctrine.isAmericas(site);
      if (!americas
          && data.getMap().getNeighbors(site).stream().noneMatch(MonroeDoctrine::isAmericas)) {
        continue;
      }
      final List<Unit> defenders = site.getMatches(enemy.and(Matches.unitIsNotInfrastructure()));
      if (defenders.isEmpty()) {
        continue;
      }
      final Map<Unit, Territory> attackers = beside(data, player, site);
      if (!attackers.isEmpty()) {
        out.add(
            new Option(
                site,
                defenders,
                attackers,
                false,
                "attacks %s under the Monroe Doctrine",
                "Monroe Doctrine (at peace): attack the units of "
                    + defenders.get(0).getOwner().getName()
                    + " in "
                    + site.getName()
                    + "? Choose the units that attack, or none."));
      }
    }
    return out;
  }

  /** {@code player}'s units beside {@code site} that may move into it to attack. */
  private static Map<Unit, Territory> beside(
      final GameState data, final GamePlayer player, final Territory site) {
    final Map<Unit, Territory> attackers = new LinkedHashMap<>();
    for (final Territory from : data.getMap().getNeighbors(site)) {
      from.getMatches(
              Matches.unitIsOwnedBy(player)
                  .and(Matches.unitIsNotInfrastructure())
                  .and(Matches.unitHasMovementLeft())
                  .and(Matches.unitIsNotDisabled())
                  .and(Matches.unitCanNotMoveDuringCombatMove().negate())
                  .and(u -> !InPort.isInPort(u))
                  .and(
                      u ->
                          Matches.unitIsAir().test(u)
                              || (u.getUnitAttachment().isSea() && site.isWater() && from.isWater())
                              || (Matches.unitIsLand().test(u)
                                  && !site.isWater()
                                  && !from.isWater())))
          .forEach(u -> attackers.put(u, from));
    }
    return attackers;
  }

  static List<Option> campaignAttacks(final GameState data, final GamePlayer player) {
    final List<Option> out = new ArrayList<>();
    for (final Campaign.Targets targets : Campaign.peaceTargets(data, player)) {
      final Predicate<Unit> enemy =
          u -> targets.players().contains(u.getOwner()) && mayClashMonroe(player, u.getOwner());
      for (final Territory site : targets.zones()) {
        // not where its own units are (a battle of its combat movement)
        if (site.anyUnitsMatch(Matches.unitIsOwnedBy(player))) {
          continue;
        }
        final List<Unit> defenders = site.getMatches(enemy.and(Matches.unitIsNotInfrastructure()));
        if (defenders.isEmpty()) {
          continue;
        }
        final Map<Unit, Territory> attackers = beside(data, player, site);
        if (!attackers.isEmpty()) {
          out.add(
              new Option(
                  site,
                  defenders,
                  attackers,
                  false,
                  "attacks %s after the campaign of " + targets.nation().getName(),
                  "After the campaign of "
                      + targets.nation().getName()
                      + " (at peace): attack the units of "
                      + defenders.get(0).getOwner().getName()
                      + " in "
                      + site.getName()
                      + "? Choose the units that attack, or none."));
        }
      }
    }
    return out;
  }

  private static boolean mayClashMonroe(final GamePlayer player, final GamePlayer nation) {
    return !player.equals(nation)
        && !player.isAtWar(nation)
        && !player.isAllied(nation)
        && !Surrender.hasSurrendered(nation);
  }

  // --- the choice --------------------------------------------------------------------------------

  private static List<Unit> choose(
      final IDelegateBridge bridge, final GamePlayer player, final Option option) {
    final List<Unit> possible = new ArrayList<>(option.attackers().keySet());
    if (player.isAi()) {
      return isWorthIt(bridge, option, possible) ? possible : List.of();
    }
    final Collection<Unit> chosen =
        bridge.getRemotePlayer(player).selectUnitsQuery(option.site(), possible, option.question());
    return chosen == null ? List.of() : possible.stream().filter(chosen::contains).toList();
  }

  /** Whether {@code units} should make hits worth clearly more than those they should take. */
  private static boolean isWorthIt(
      final IDelegateBridge bridge, final Option option, final List<Unit> units) {
    final List<Unit> defenders = option.defenders();
    final double made =
        expectedLoss(bridge, units, defenders, u -> u.getUnitAttachment().getAttack(u.getOwner()));
    final double taken =
        expectedLoss(bridge, defenders, units, u -> u.getUnitAttachment().getDefense(u.getOwner()));
    if (option.clash()) {
      return made > 0 && made > 1.5 * taken;
    }
    // a whole battle: clearly the stronger side
    final int attack =
        units.stream().mapToInt(u -> u.getUnitAttachment().getAttack(u.getOwner())).sum();
    final int defense =
        defenders.stream().mapToInt(u -> u.getUnitAttachment().getDefense(u.getOwner())).sum();
    return attack > 0 && attack >= 2 * defense && units.size() >= defenders.size();
  }

  /** The PUs that {@code firing} should cost the owner of {@code targets} in one round. */
  private static double expectedLoss(
      final IDelegateBridge bridge,
      final List<Unit> firing,
      final List<Unit> targets,
      final ToIntFunction<Unit> strength) {
    if (targets.isEmpty()) {
      return 0;
    }
    final double hits =
        firing.stream().mapToInt(strength).sum() / (double) bridge.getData().getDiceSides();
    final IntegerMap<games.strategy.engine.data.UnitType> costs =
        bridge.getCostsForTuv(targets.get(0).getOwner());
    final double value =
        targets.stream()
            .mapToDouble(
                t ->
                    (double) costs.getInt(t.getType())
                        / Math.max(1, t.getUnitAttachment().getHitPoints() - t.getHits()))
            .min()
            .orElse(0);
    return Math.min(hits, targets.size()) * value;
  }

  // --- the battle --------------------------------------------------------------------------------

  private static void fight(
      final IDelegateBridge bridge,
      final GamePlayer player,
      final Option option,
      final List<Unit> chosen) {
    final GameData data = bridge.getData();
    final Territory site = option.site();
    final List<Unit> defenders =
        option.defenders().stream().filter(u -> site.getUnitCollection().contains(u)).toList();
    if (defenders.isEmpty()) {
      return;
    }
    final GamePlayer defender = defenders.get(0).getOwner();
    final Map<Territory, Collection<Unit>> from = new LinkedHashMap<>();
    chosen.forEach(
        u -> from.computeIfAbsent(option.attackers().get(u), k -> new ArrayList<>()).add(u));
    bridge
        .getHistoryWriter()
        .startEvent(
            player.getName()
                + " "
                + String.format(option.what(), defender.getName())
                + " in "
                + site.getName()
                + " with "
                + MyFormatter.unitsToTextNoOwner(chosen),
            chosen);
    final CompositeChange there = new CompositeChange();
    from.forEach((t, units) -> there.add(ChangeFactory.moveUnits(t, site, units)));
    bridge.addChange(there);

    // at war only for the battle
    final RelationshipType war = data.getRelationshipTypeList().getDefaultWarRelationship();
    final Map<RelatedPlayers, RelationshipType> wars = new HashMap<>();
    defenders.stream()
        .map(Unit::getOwner)
        .distinct()
        .forEach(d -> wars.put(new RelatedPlayers(player, d), war));
    final BattleTracker tracker = new BattleTracker();
    final MustFightBattle battle = new MustFightBattle(site, player, data, tracker);
    data.getRelationshipTracker()
        .supposing(
            wars,
            () -> {
              battle.setUnits(
                  defenders, chosen, List.of(), defender, TerritoryEffectHelper.getEffects(site));
              battle.setAttackingFromMap(from);
              if (option.clash()) {
                battle.setClash();
              }
              tracker
                  .getBattleRecords()
                  .addBattle(player, battle.getBattleId(), site, battle.getBattleType());
              battle.fight(bridge);
              return null;
            });

    // the survivors that go back: all after a border clash, aircraft after a Monroe attack
    final CompositeChange back = new CompositeChange();
    final List<Unit> returned = new ArrayList<>();
    from.forEach(
        (t, units) -> {
          final List<Unit> left = new ArrayList<>();
          for (final Unit u : units) {
            final Unit now = battle.getTransformed(u);
            if (site.getUnitCollection().contains(now)
                && (option.clash() || Matches.unitIsAir().test(now))) {
              left.add(now);
            }
          }
          if (!left.isEmpty()) {
            back.add(ChangeFactory.moveUnits(site, t, left));
            returned.addAll(left);
          }
        });
    back.add(ChangeFactory.markNoMovementChange(returned));
    if (!back.isEmpty()) {
      bridge.addChange(back);
    }
  }
}
