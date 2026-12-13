package games.strategy.triplea.delegate;

import games.strategy.engine.data.CompositeChange;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.changefactory.ChangeFactory;
import games.strategy.engine.delegate.IDelegateBridge;
import games.strategy.engine.player.Player;
import games.strategy.triplea.attachments.TerritoryAttachment;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Strategic bombing of cities (e.g. Global War 1936 rule 10.6.2). A city is a unit (UnitAttachment
 * {@code isCity}) in its land zone that bombers may target like a facility, with its own maximum
 * damage and inherent anti-aircraft fire when it is the target:
 *
 * <ul>
 *   <li>"For every 20 damage that is inflicted to a city, reduce the IPP value of the city by 1":
 *       the damage it has taken in all is TerritoryAttachment {@code cityDamage}, repairs not
 *       subtracted (the lost IPP is permanent; a repair only takes the city further from its
 *       maximum damage), and every 20 of it lowers the land zone's {@code production} by 1, not
 *       below 0.
 *   <li>"Once the maximum damage has been inflicted, the Attacking player places a destroyed city
 *       marker": the city becomes its {@code destroyedAs} type, which cannot be damaged or
 *       repaired; a victory city's {@code victoryCity} becomes 0 ("A destroyed victory city is
 *       worth 0 victory points"); the zone stays a city for terrain and strategic objectives.
 *   <li>"... and moves a technology being researched by the player possessing the city on stage 1-3
 *       one stage down": the attacker chooses ({@link Player#chooseObjectiveTechnology}, asked
 *       about the possessor) among the possessor's technologies with 1 to 3 stages and not
 *       complete; the possessor loses its last stage of it (the nations it shares technology with
 *       keep theirs).
 *   <li>Improved Construction ("Cities reduce damage from strategic bombing by 5 per Player Turn",
 *       and factories by 1, 3 or 5): TechAbilityAttachment {@code bombingDamageReduction}, taken
 *       off each raid's damage to the unit ({@link #reduce}); TripleA fights all of a Player Turn's
 *       bombing of a land zone as one raid.
 * </ul>
 */
public final class CityBombing {
  /** The damage that lowers a city's IPP value by 1. */
  public static final int DAMAGE_PER_IPP = 20;

  private CityBombing() {}

  public static boolean isCity(final Unit unit) {
    return unit.getUnitAttachment().isCity();
  }

  /** A city that may still be bombed (not destroyed). */
  public static boolean isIntactCity(final Unit unit) {
    return isCity(unit) && Matches.unitCanBeDamaged().test(unit);
  }

  /**
   * {@code damage} to {@code target} less its owner's technology reduction (Improved Construction).
   */
  public static int reduce(final Unit target, final int damage) {
    final int reduction =
        target
            .getData()
            .getTechTracker()
            .getBombingDamageReduction(target.getOwner(), target.getType());
    return Math.max(0, damage - reduction);
  }

  /** After {@code dealt} damage to {@code unit} in {@code site} by {@code attacker}'s bombing. */
  public static void afterDamage(
      final IDelegateBridge bridge,
      final Territory site,
      final Unit unit,
      final int dealt,
      final GamePlayer attacker) {
    if (!isCity(unit) || dealt <= 0) {
      return;
    }
    final TerritoryAttachment ta = TerritoryAttachment.get(site).orElse(null);
    if (ta == null) {
      return;
    }
    final int before = ta.getCityDamage();
    final int after = before + dealt;
    final CompositeChange change = new CompositeChange();
    change.add(ChangeFactory.attachmentPropertyChange(ta, after, "cityDamage"));
    final int lost = after / DAMAGE_PER_IPP - before / DAMAGE_PER_IPP;
    final int production = ta.getProduction();
    final int now = Math.max(0, production - lost);
    if (now != production) {
      change.add(ChangeFactory.attachmentPropertyChange(ta, now, "production"));
    }
    bridge.addChange(change);
    if (now != production) {
      bridge
          .getHistoryWriter()
          .addChildToEvent(
              site.getName()
                  + " loses "
                  + (production - now)
                  + " IPP of its value to strategic bombing ("
                  + after
                  + " damage in all): now "
                  + now);
    }
    if (unit.getUnitDamage() >= unit.getUnitAttachment().getMaxDamage()) {
      destroy(bridge, site, unit, attacker);
    }
  }

  private static void destroy(
      final IDelegateBridge bridge,
      final Territory site,
      final Unit city,
      final GamePlayer attacker) {
    final GamePlayer possessor = city.getOwner();
    final String destroyedAs = city.getUnitAttachment().getDestroyedAs();
    final UnitType type =
        destroyedAs == null
            ? null
            : bridge.getData().getUnitTypeList().getUnitType(destroyedAs).orElse(null);
    final CompositeChange change = new CompositeChange();
    if (type != null) {
      change.add(ChangeFactory.removeUnits(site, List.of(city)));
      change.add(ChangeFactory.addUnits(site, type.create(1, possessor)));
    }
    final TerritoryAttachment ta = TerritoryAttachment.get(site).orElse(null);
    final boolean victoryCity = ta != null && ta.getVictoryCity() != 0;
    if (victoryCity) {
      change.add(ChangeFactory.attachmentPropertyChange(ta, 0, "victoryCity"));
    }
    bridge.addChange(change);
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            attacker.getName()
                + " destroys the city of "
                + site.getName()
                + (victoryCity ? ": it is worth no victory points" : ""));
    setBack(bridge, possessor, attacker);
  }

  /** Rule 10.6.2: one of {@code possessor}'s technologies on stage 1-3, chosen by the attacker. */
  private static void setBack(
      final IDelegateBridge bridge, final GamePlayer possessor, final GamePlayer attacker) {
    if (!StagedTechnology.inUse(bridge.getData())) {
      return;
    }
    final List<StagedTechnology.Option> options = setBackOptions(possessor);
    if (options.isEmpty()) {
      return;
    }
    final List<String> names = options.stream().map(StagedTechnology.Option::getName).toList();
    final Player remote = bridge.getRemotePlayer(attacker);
    int pick =
        options.size() == 1 || remote == null
            ? 0
            : remote.chooseObjectiveTechnology(
                possessor,
                attacker.getName()
                    + " destroys a city of "
                    + possessor.getName()
                    + ": which of its technologies goes one stage down?",
                names);
    if (pick < 0 || pick >= options.size()) {
      pick = 0;
    }
    final StagedTechnology.Option chosen = options.get(pick);
    final TechAdvance last = chosen.technology().getTechs().get(chosen.stage() - 1);
    TechTracker.removeAdvance(possessor, bridge, last);
    bridge.getData().getTechTracker().clearCache();
    bridge
        .getHistoryWriter()
        .addChildToEvent(
            possessor.getName()
                + "'s "
                + chosen.getName()
                + " goes one stage down: it loses "
                + last.getName());
  }

  /** The possessor's technologies on stage 1 to 3 (researched in part). */
  static List<StagedTechnology.Option> setBackOptions(final @Nullable GamePlayer possessor) {
    if (possessor == null || possessor.isNull()) {
      return List.of();
    }
    return StagedTechnology.options(possessor.getData(), possessor).stream()
        .filter(o -> !o.isComplete() && o.stage() >= 1 && o.stage() <= 3)
        .toList();
  }
}
