package games.strategy.triplea.ai.pro.util;

import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.TechnologyFrontier;
import games.strategy.triplea.attachments.TechAbilityAttachment;
import games.strategy.triplea.attachments.TriggerAttachment;
import games.strategy.triplea.delegate.StagedTechnology;
import games.strategy.triplea.delegate.TechAdvance;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Staged technology (e.g. Global War 1936 rule 8.2) for the AI. Its rolls are free and a technology
 * can be rolled for once a turn, so it rolls for as many technologies as it can: those its purchase
 * profile lists first (ProPurchaseProfile.research), in that order, then technologies that give it
 * something when complete (units it may then buy, more production or repair slots, movement, better
 * units) first, those nearest completion and easiest to roll first.
 */
public final class ProStagedTechUtils {
  private ProStagedTechUtils() {}

  /** The technologies to roll for, having rolled for {@code rolled} already this turn. */
  public static List<TechnologyFrontier> choose(
      final GameData data, final GamePlayer player, final Collection<String> rolled) {
    final int rolls = StagedTechnology.rolls(data, player) - rolled.size();
    if (rolls <= 0) {
      return List.of();
    }
    final List<String> first = ProPurchaseProfile.research(player);
    return StagedTechnology.options(data, player).stream()
        .filter(o -> o.available() && !rolled.contains(o.getName()))
        .sorted(
            Comparator.comparingInt((StagedTechnology.Option o) -> listed(first, o))
                .thenComparing(o -> value(player, o) > 0 ? 0 : 1)
                .thenComparing(StagedTechnology.Option::stage, Comparator.reverseOrder())
                .thenComparingInt(StagedTechnology.Option::roll)
                .thenComparing(o -> value(player, o), Comparator.reverseOrder())
                .thenComparing(StagedTechnology.Option::getName))
        .limit(rolls)
        .map(StagedTechnology.Option::technology)
        .toList();
  }

  /**
   * Where {@code o} comes in {@code first}, the technologies a purchase profile rolls for first
   * (ProPurchaseProfile.research); after all of them if it is not listed.
   */
  private static int listed(final List<String> first, final StagedTechnology.Option o) {
    final int i = first.indexOf(o.getName());
    return i < 0 ? first.size() : i;
  }

  /**
   * A free stage (e.g. Global War 1936 rule 3.3's Winter War): the index in {@code names} of the
   * technology to move up, in the order it would roll for them.
   */
  public static int pickFreeStage(
      final GameData data, final GamePlayer player, final List<String> names) {
    final List<String> first = ProPurchaseProfile.research(player);
    return StagedTechnology.options(data, player).stream()
        .filter(o -> names.contains(o.getName()))
        .sorted(
            Comparator.comparingInt((StagedTechnology.Option o) -> listed(first, o))
                .thenComparing(o -> value(player, o) > 0 ? 0 : 1)
                .thenComparing(StagedTechnology.Option::stage, Comparator.reverseOrder())
                .thenComparing(StagedTechnology.Option::roll, Comparator.reverseOrder())
                .thenComparing(StagedTechnology.Option::getName))
        .map(o -> names.indexOf(o.getName()))
        .findFirst()
        .orElse(-1);
  }

  /** What completing the technology gives the player: units it may then buy and the effects. */
  static int value(final GamePlayer player, final StagedTechnology.Option option) {
    final List<TechAdvance> stages = option.technology().getTechs();
    if (stages.isEmpty()) {
      return 0;
    }
    final TechAdvance complete = stages.get(stages.size() - 1);
    int value = TriggerAttachment.productionRulesUnlockedBy(player, complete);
    final TechAbilityAttachment taa = TechAbilityAttachment.get(complete);
    if (taa != null) {
      value += taa.getProductionBonus().size() * 2;
      value += taa.getRepairSlotsBonus().size();
      value += Math.min(2, taa.getScrambleCount().size());
      value += taa.getMovementBonus().size();
      value += taa.getUnitsBecome().size();
    }
    return value;
  }
}
