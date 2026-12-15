package games.strategy.triplea.attachments;

import com.google.common.annotations.VisibleForTesting;
import games.strategy.engine.data.Attachable;
import games.strategy.engine.data.DefaultAttachment;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.MutableProperty;
import games.strategy.engine.data.RelationshipType;
import games.strategy.engine.data.gameparser.GameParseException;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.delegate.Matches;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.triplea.java.collections.CollectionUtils;

/**
 * An attachment, attached to a player that will describe which political actions a player may take.
 * Note: Empty collection fields default to null to minimize memory use and serialization size.
 */
public class PoliticalActionAttachment extends AbstractUserActionAttachment {
  private static final long serialVersionUID = 4392770599777282477L;

  // list of relationship changes to be performed if this action is performed successfully
  private @Nullable List<String> relationshipChange = null;
  // not offered as a political action: a combat move of a land unit into a territory of one of the
  // players it starts a war with makes it (WarByMove)
  @Getter private boolean byCombatMove = false;
  // with byCombatMove: made only by moves into these territories (e.g. a sphere of influence)
  private @Nullable List<String> byCombatMoveInto = null;
  // false: not a declaration of war (not recorded in PlayerAttachment declaredWarOn)
  @Getter private boolean declaresWar = true;
  // with byCombatMove: a combat move of a land unit into one of these territories, still the
  // property of a player at peace with the mover, Annexes it instead: it becomes the mover's
  // without combat or war ("remove": the units there are removed; "replace": they become the
  // mover's); annexedThenControlledBy gains Control of the territory's former owner
  private @Nullable List<String> annexes = null;
  @Getter private String annexedUnits = "remove";
  @Getter private @Nullable String annexedThenControlledBy = null;
  // signs or ends a treaty (Treaties): not offered in the politics step, but at any time
  @Getter private boolean treaty = false;
  // offered to the player, with nobody else to accept, at the end of its combat in a turn in which
  // it captured this territory (Treaties)
  @Getter private @Nullable String offeredAfterCapturing = null;
  // offered to the player once a game, at the end of the Combat Phase of the first Major Power not
  // among these that declares war on one of them; the actionAccept players are asked (Treaties)
  private @Nullable List<String> offeredAfterWarOn = null;
  // made only in the player's own combat movement (Treaties)
  @Getter private boolean duringOwnCombatMove = false;
  // the AI's war plan for this war (ProWarPlans): round:earliest:latest:orFrom:strength
  @Getter private @Nullable String aiWarPlan = null;
  // with aiWarPlan: a condition (RulesAttachment) the plan waits for, until its orFrom round
  @Getter private @Nullable String aiWarPlanAfter = null;
  // with aiWarPlan: territories the AI values more while the war is on or due, joined by ":"
  @Getter private @Nullable String aiWarPlanTargets = null;

  public PoliticalActionAttachment(
      final String name, final Attachable attachable, final GameData gameData) {
    super(name, attachable, gameData);
  }

  public static Collection<PoliticalActionAttachment> getPoliticalActionAttachments(
      final GamePlayer player) {
    return player.getAttachments().values().stream()
        .filter(a -> a.getName().startsWith(Constants.POLITICALACTION_ATTACHMENT_PREFIX))
        .filter(PoliticalActionAttachment.class::isInstance)
        .map(PoliticalActionAttachment.class::cast)
        .collect(Collectors.toList());
  }

  public static PoliticalActionAttachment get(
      final GamePlayer player, final String nameOfAttachment) {
    return get(player, nameOfAttachment, null);
  }

  static PoliticalActionAttachment get(
      final GamePlayer player,
      final String nameOfAttachment,
      final Collection<GamePlayer> playersToSearch) {
    PoliticalActionAttachment paa =
        (PoliticalActionAttachment) player.getAttachment(nameOfAttachment);
    if (paa == null) {
      if (playersToSearch == null) {
        throw new IllegalStateException(
            "PoliticalActionAttachment: No attachment for:"
                + player.getName()
                + " with name: "
                + nameOfAttachment);
      }

      for (final GamePlayer otherPlayer : playersToSearch) {
        if (otherPlayer.equals(player)) {
          continue;
        }
        paa = (PoliticalActionAttachment) otherPlayer.getAttachment(nameOfAttachment);
        if (paa != null) {
          return paa;
        }
      }
      throw new IllegalStateException(
          "PoliticalActionAttachment: No attachment for:"
              + player.getName()
              + " with name: "
              + nameOfAttachment);
    }
    return paa;
  }

  @VisibleForTesting
  void setRelationshipChange(final String relChange) throws GameParseException {
    final String[] s = splitOnColon(relChange);
    if (s.length != 3) {
      throw new GameParseException(
          MessageFormat.format(
              "Invalid relationshipChange declaration: {0} \n Use: player1:player2:newRelation\n{1}",
              relChange, thisErrorMsg()));
    }
    getPlayerByName(s[0])
        .orElseThrow(
            () ->
                new GameParseException(
                    MessageFormat.format(
                        "Invalid relationshipChange declaration: {0} \n player: {1} unknown in: {2}{3}",
                        relChange, s[0], getName(), thisErrorMsg())));
    getPlayerByName(s[1])
        .orElseThrow(
            () ->
                new GameParseException(
                    "Invalid relationshipChange declaration: "
                        + relChange
                        + " \n player: "
                        + s[1]
                        + " unknown in: "
                        + getName()
                        + thisErrorMsg()));
    if (!Matches.isValidRelationshipName(getData().getRelationshipTypeList()).test(s[2])) {
      throw new GameParseException(
          "Invalid relationshipChange declaration: "
              + relChange
              + " \n relationshipType: "
              + s[2]
              + " unknown in: "
              + getName()
              + thisErrorMsg());
    }
    if (relationshipChange == null) {
      relationshipChange = new ArrayList<>();
    }
    relationshipChange.add(relChange.intern());
  }

  private void setByCombatMoveInto(final String value) throws GameParseException {
    if (byCombatMoveInto == null) {
      byCombatMoveInto = new ArrayList<>();
    }
    byCombatMoveInto.add(value.intern());
  }

  private void setByCombatMoveInto(final List<String> value) {
    byCombatMoveInto = value;
  }

  public List<String> getByCombatMoveInto() {
    return getListProperty(byCombatMoveInto);
  }

  private void resetByCombatMoveInto() {
    byCombatMoveInto = null;
  }

  private void setDeclaresWar(final Boolean value) {
    declaresWar = value;
  }

  private void setAnnexes(final String value) throws GameParseException {
    if (annexes == null) {
      annexes = new ArrayList<>();
    }
    annexes.add(value.intern());
  }

  private void setAnnexes(final List<String> value) {
    annexes = value;
  }

  public List<String> getAnnexes() {
    return getListProperty(annexes);
  }

  private void resetAnnexes() {
    annexes = null;
  }

  private void setAnnexedUnits(final String value) {
    annexedUnits = value.intern();
  }

  private void resetAnnexedUnits() {
    annexedUnits = "remove";
  }

  private void setAnnexedThenControlledBy(final String value) {
    annexedThenControlledBy = value.intern();
  }

  private void resetAnnexedThenControlledBy() {
    annexedThenControlledBy = null;
  }

  private void setTreaty(final Boolean value) {
    treaty = value;
  }

  private void setOfferedAfterCapturing(final String value) {
    offeredAfterCapturing = value.intern();
  }

  private void resetOfferedAfterCapturing() {
    offeredAfterCapturing = null;
  }

  private void setOfferedAfterWarOn(final String value) {
    offeredAfterWarOn = new ArrayList<>();
    for (final String s : splitOnColon(value)) {
      offeredAfterWarOn.add(s.intern());
    }
  }

  private void setOfferedAfterWarOn(final List<String> value) {
    offeredAfterWarOn = value;
  }

  public List<String> getOfferedAfterWarOn() {
    return getListProperty(offeredAfterWarOn);
  }

  private void resetOfferedAfterWarOn() {
    offeredAfterWarOn = null;
  }

  private void setAiWarPlan(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length != 5
        || !s[4].matches("true|false")
        || !java.util.Arrays.stream(s, 0, 4).allMatch(x -> x.matches("\\d+"))) {
      throw new GameParseException(
          "aiWarPlan must be round:earliest:latest:orFrom:strength, not " + value + thisErrorMsg());
    }
    aiWarPlan = value.intern();
  }

  private void resetAiWarPlan() {
    aiWarPlan = null;
  }

  private void setAiWarPlanAfter(final String value) {
    aiWarPlanAfter = value.intern();
  }

  private void resetAiWarPlanAfter() {
    aiWarPlanAfter = null;
  }

  private void setAiWarPlanTargets(final String value) throws GameParseException {
    for (final String name : splitOnColon(value)) {
      if (getData().getMap().getTerritoryOrNull(name) == null) {
        throw new GameParseException(
            "aiWarPlanTargets: no territory called " + name + thisErrorMsg());
      }
    }
    aiWarPlanTargets = value.intern();
  }

  private void resetAiWarPlanTargets() {
    aiWarPlanTargets = null;
  }

  private void setDuringOwnCombatMove(final Boolean value) {
    duringOwnCombatMove = value;
  }

  private void setByCombatMove(final Boolean value) {
    byCombatMove = value;
  }

  private void setRelationshipChange(final List<String> value) {
    relationshipChange = value;
  }

  private List<String> getRelationshipChange() {
    return getListProperty(relationshipChange);
  }

  private void resetRelationshipChange() {
    relationshipChange = null;
  }

  public List<RelationshipChange> getRelationshipChanges() {
    return getRelationshipChange().stream()
        .map(this::parseRelationshipChange)
        .collect(Collectors.toList());
  }

  private RelationshipChange parseRelationshipChange(final String encodedRelationshipChange) {
    final String[] tokens = splitOnColon(encodedRelationshipChange);
    assert tokens.length == 3;
    return new RelationshipChange(
        getPlayerByName(tokens[0])
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        MessageFormat.format(
                            "Invalid relationshipChange declaration: {0} \n first player: {1} unknown{2}",
                            encodedRelationshipChange, tokens[0], thisErrorMsg()))),
        getPlayerByName(tokens[1])
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        MessageFormat.format(
                            "Invalid relationshipChange declaration: {0} \n second player: {1} unknown{2}",
                            encodedRelationshipChange, tokens[1], thisErrorMsg()))),
        getData().getRelationshipTypeList().getRelationshipType(tokens[2]));
  }

  /** Returns a set of all other players involved in this PoliticalAction. */
  public Set<GamePlayer> getOtherPlayers() {
    final Set<GamePlayer> otherPlayers = new LinkedHashSet<>();
    for (final String currentRelationshipChange : getRelationshipChange()) {
      final String[] s = splitOnColon(currentRelationshipChange);
      try {
        otherPlayers.add(
            getPlayerByName(s[0])
                .orElseThrow(
                    () ->
                        new GameParseException(
                            MessageFormat.format(
                                "Invalid otherPlayers for relationshipChange: {0} \n first player: {1} unknown{2}",
                                currentRelationshipChange, s[0], thisErrorMsg()))));
        otherPlayers.add(
            getPlayerByName(s[1])
                .orElseThrow(
                    () ->
                        new GameParseException(
                            MessageFormat.format(
                                "Invalid otherPlayers for relationshipChange: {0} \n second player: {1} unknown{2}",
                                currentRelationshipChange, s[1], thisErrorMsg()))));
      } catch (GameParseException gameParseException) {
        // @TODO: relationshipChange should not be a string that has to be parsed all the time;
        // once separate object re-parsing here is not needed anymore
        throw new IllegalStateException(gameParseException);
      }
    }
    otherPlayers.remove(getAttachedTo());
    return otherPlayers;
  }

  /** Returns the valid actions for this player. */
  public static Collection<PoliticalActionAttachment> getValidActions(
      final GamePlayer player,
      final Map<ICondition, Boolean> testedConditions,
      final GameState data) {
    if (!Properties.getUsePolitics(data.getProperties()) || !player.amNotDeadYet()) {
      return new ArrayList<>();
    }
    return CollectionUtils.getMatches(
        getPoliticalActionAttachments(player),
        Matches.politicalActionAffectsAtLeastOneAlivePlayer(player)
            .and(action -> !action.isByCombatMove() && !action.isTreaty())
            .and(Matches.abstractUserActionAttachmentCanBeAttempted(testedConditions)));
  }

  @Override
  public void validate(final GameState data) throws GameParseException {
    super.validate(data);
    if (relationshipChange == null) {
      throw new GameParseException("value: relationshipChange can't be empty" + thisErrorMsg());
    }
  }

  @Override
  public Optional<MutableProperty<?>> getPropertyOrEmpty(String propertyName) {
    return switch (propertyName) {
      case "relationshipChange" ->
          Optional.of(
              MutableProperty.of(
                  this::setRelationshipChange,
                  this::setRelationshipChange,
                  this::getRelationshipChange,
                  this::resetRelationshipChange));
      case "byCombatMoveInto" ->
          Optional.of(
              MutableProperty.of(
                  this::setByCombatMoveInto,
                  this::setByCombatMoveInto,
                  this::getByCombatMoveInto,
                  this::resetByCombatMoveInto));
      case "declaresWar" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setDeclaresWar,
                  this::isDeclaresWar,
                  () -> true));
      case "annexes" ->
          Optional.of(
              MutableProperty.of(
                  this::setAnnexes, this::setAnnexes, this::getAnnexes, this::resetAnnexes));
      case "annexedUnits" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAnnexedUnits, this::getAnnexedUnits, this::resetAnnexedUnits));
      case "annexedThenControlledBy" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAnnexedThenControlledBy,
                  this::getAnnexedThenControlledBy,
                  this::resetAnnexedThenControlledBy));
      case "treaty" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool, this::setTreaty, this::isTreaty, () -> false));
      case "aiWarPlan" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAiWarPlan, this::getAiWarPlan, this::resetAiWarPlan));
      case "aiWarPlanAfter" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAiWarPlanAfter, this::getAiWarPlanAfter, this::resetAiWarPlanAfter));
      case "aiWarPlanTargets" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setAiWarPlanTargets,
                  this::getAiWarPlanTargets,
                  this::resetAiWarPlanTargets));
      case "offeredAfterCapturing" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setOfferedAfterCapturing,
                  this::getOfferedAfterCapturing,
                  this::resetOfferedAfterCapturing));
      case "offeredAfterWarOn" ->
          Optional.of(
              MutableProperty.of(
                  this::setOfferedAfterWarOn,
                  this::setOfferedAfterWarOn,
                  this::getOfferedAfterWarOn,
                  this::resetOfferedAfterWarOn));
      case "duringOwnCombatMove" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setDuringOwnCombatMove,
                  this::isDuringOwnCombatMove,
                  () -> false));
      case "byCombatMove" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setByCombatMove,
                  this::isByCombatMove,
                  () -> false));
      default -> super.getPropertyOrEmpty(propertyName);
    };
  }

  /**
   * A relationship change specified in a political action attachment. Specifies the relationship
   * type that will exist between two players after the action is successful.
   */
  @AllArgsConstructor(access = AccessLevel.PACKAGE)
  @EqualsAndHashCode
  @ToString
  public static final class RelationshipChange {
    public final GamePlayer player1;
    public final GamePlayer player2;
    public final RelationshipType relationshipType;
  }
}
