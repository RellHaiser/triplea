package games.strategy.triplea;

import games.strategy.engine.GameOverException;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameStep;
import games.strategy.engine.data.MoveDescription;
import games.strategy.engine.data.ProductionRule;
import games.strategy.engine.data.RepairRule;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.Route;
import games.strategy.engine.data.TechnologyFrontier;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.Unit;
import games.strategy.engine.data.UnitType;
import games.strategy.triplea.attachments.PlayerAttachment;
import games.strategy.triplea.attachments.PoliticalActionAttachment;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UserActionAttachment;
import games.strategy.triplea.delegate.Control;
import games.strategy.triplea.delegate.DiceRoll;
import games.strategy.triplea.delegate.Diplomacy;
import games.strategy.triplea.delegate.GameStepPropertiesHelper;
import games.strategy.triplea.delegate.InPort;
import games.strategy.triplea.delegate.LendLease;
import games.strategy.triplea.delegate.Matches;
import games.strategy.triplea.delegate.StagedTechnology;
import games.strategy.triplea.delegate.data.BattleListing;
import games.strategy.triplea.delegate.data.CasualtyDetails;
import games.strategy.triplea.delegate.data.CasualtyList;
import games.strategy.triplea.delegate.data.CivilWarChoice;
import games.strategy.triplea.delegate.data.DakChoice;
import games.strategy.triplea.delegate.data.FactoryMoveOption;
import games.strategy.triplea.delegate.data.FightBattleDetails;
import games.strategy.triplea.delegate.data.InfluenceOption;
import games.strategy.triplea.delegate.data.RecruitmentOption;
import games.strategy.triplea.delegate.data.TechResults;
import games.strategy.triplea.delegate.data.TechRoll;
import games.strategy.triplea.delegate.remote.IAbstractForumPosterDelegate;
import games.strategy.triplea.delegate.remote.IAbstractPlaceDelegate;
import games.strategy.triplea.delegate.remote.IBattleDelegate;
import games.strategy.triplea.delegate.remote.IEditDelegate;
import games.strategy.triplea.delegate.remote.IMoveDelegate;
import games.strategy.triplea.delegate.remote.IPoliticsDelegate;
import games.strategy.triplea.delegate.remote.IPurchaseDelegate;
import games.strategy.triplea.delegate.remote.ITechDelegate;
import games.strategy.triplea.delegate.remote.IUserActionDelegate;
import games.strategy.triplea.formatter.MyFormatter;
import games.strategy.triplea.player.AbstractBasePlayer;
import games.strategy.triplea.settings.ClientSetting;
import games.strategy.triplea.ui.DiplomacyDialog;
import games.strategy.triplea.ui.InPortDialog;
import games.strategy.triplea.ui.LendLeaseDialog;
import games.strategy.triplea.ui.PlaceData;
import games.strategy.triplea.ui.StagedTechDialog;
import games.strategy.triplea.ui.TripleAFrame;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import javax.swing.ButtonModel;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.triplea.java.Interruptibles;
import org.triplea.java.collections.CollectionUtils;
import org.triplea.java.collections.IntegerMap;
import org.triplea.java.concurrency.AsyncRunner;
import org.triplea.sound.SoundPath;
import org.triplea.swing.SwingAction;
import org.triplea.swing.jpanel.JPanelBuilder;
import org.triplea.util.Tuple;

/**
 * As a rule, nothing that changes GameData should be in here. It should be using a Change done in a
 * delegate, and done through an IDelegate, which we get through getPlayerBridge().getRemote()
 */
@Slf4j
public class TripleAPlayer extends AbstractBasePlayer {
  @Getter private final boolean isClient;
  private TripleAFrame ui;
  private boolean soundPlayedAlreadyCombatMove = false;
  private boolean soundPlayedAlreadyNonCombatMove = false;
  private boolean soundPlayedAlreadyPurchase = false;
  private boolean soundPlayedAlreadyTechnology = false;
  private boolean soundPlayedAlreadyBattle = false;
  private boolean soundPlayedAlreadyEndTurn = false;
  private boolean soundPlayedAlreadyPlacement = false;
  private final ActionListener editModeAction =
      e -> {
        final boolean editMode = ((ButtonModel) e.getSource()).isSelected();
        try {
          // Set edit mode
          // All GameDataChangeListeners will be notified upon success
          final IEditDelegate editDelegate =
              (IEditDelegate) getPlayerBridge().getRemotePersistentDelegate("edit");
          AsyncRunner.runAsync(() -> editDelegate.setEditMode(editMode))
              .exceptionally(throwable -> log.error("Failed to toggle edit mode", throwable));
        } catch (final Exception exception) {
          log.error("Failed to set edit mode to " + editMode, exception);
          // toggle back to previous state since setEditMode failed
          ui.getEditModeButtonModel().setSelected(!ui.getEditModeButtonModel().isSelected());
        }
      };

  // the players of the nations this player Controls (Control)
  private final Map<GamePlayer, TripleAPlayer> controlled = new HashMap<>();

  public TripleAPlayer(final String name, final String playerLabel, final boolean isClient) {
    super(name, playerLabel);
    this.isClient = isClient;
  }

  private TripleAPlayer playerFor(final GamePlayer nation) {
    final TripleAPlayer player = new TripleAPlayer(nation.getName(), getPlayerLabel(), isClient);
    player.initialize(getPlayerBridge(), nation);
    player.setFrame(ui);
    return player;
  }

  private void politics(final boolean firstRun) {
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    final IPoliticsDelegate politicsDelegate;
    try {
      politicsDelegate = (IPoliticsDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }

    final PoliticalActionAttachment actionChoice =
        ui.getPoliticalActionChoice(this.getGamePlayer(), firstRun, politicsDelegate);
    if (actionChoice != null) {
      politicsDelegate.attemptAction(actionChoice);
      politics(false);
    }
  }

  private void userActions(final boolean firstRun) {
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    final IUserActionDelegate userActionDelegate;
    try {
      userActionDelegate = (IUserActionDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }
    final UserActionAttachment actionChoice =
        ui.getUserActionChoice(this.getGamePlayer(), firstRun, userActionDelegate);
    if (actionChoice != null) {
      userActionDelegate.attemptAction(actionChoice);
      userActions(false);
    }
  }

  @Override
  public boolean isAi() {
    return false;
  }

  @Override
  public void start(final String name) {
    // must call super.start
    super.start(name);
    // the step of a nation this player Controls
    final GamePlayer stepPlayer = getGameData().getSequence().getStep().getPlayerId();
    if (stepPlayer != null
        && !stepPlayer.equals(getGamePlayer())
        && Control.controls(getGameData(), getGamePlayer(), stepPlayer)) {
      controlled.computeIfAbsent(stepPlayer, this::playerFor).start(name);
      return;
    }
    try {
      startImpl(name);
    } catch (GameOverException e) {
      // Return cleanly.
    }
  }

  private void playSound(final String soundPath) {
    if (ui == null) {
      log.error("UI not set when trying to play sound '" + soundPath + "'");
      return;
    }
    ui.getUiContext().getClipPlayer().play(soundPath, getGamePlayer());
  }

  private void startImpl(final String name) {
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    if (ui == null) {
      // We will get here if we are loading a save game of a map that we do not have. Caller code
      // should be doing the error handling, so just return.
      return;
    }

    // Perform start-player-turn actions if it's the first unskipped phase of this player's turn
    // that is not End Turn
    if (!GameStep.isEndTurnStepName(name)) {
      ui.performStartPlayerTurnActionsIfNeeded(this.getGamePlayer());
    }

    // TODO: parsing which UI thing we should run based on the string name of a possibly extended
    // delegate
    // class seems like a bad way of doing this whole method. however i can't think of anything
    // better right now.
    // This is how we find out our game step: getGameData().getSequence().getStep()
    // The game step contains information, like the exact delegate and the delegate's class,
    // that we can further use if needed. This is how we get our communication bridge for affecting
    // the game data:
    // (ISomeDelegate) getPlayerBridge().getRemote()
    // We should never touch the game data directly. All changes to game data are done through the
    // remote, which then changes the game using the DelegateBridge -> change factory

    enableEditModeMenu();
    boolean badStep = false;
    if (GameStep.isTechStepName(name)) {
      tech();
    } else if (GameStep.isPurchaseOrBidStepName(name)) {
      purchase(GameStepPropertiesHelper.isBid(getGameData()), false);
      if (!GameStepPropertiesHelper.isBid(getGameData())) {
        ui.waitForMoveForumPosterOffEdt(this.getGamePlayer(), getPlayerBridge());
        // TODO only do forum post if there is a combat
      }
    } else if (GameStep.isMoveStepName(name)) {
      final boolean nonCombat = GameStepPropertiesHelper.isNonCombatMove(getGameData(), false);
      move(nonCombat, name);
      if (!nonCombat) {
        ui.waitForMoveForumPosterOffEdt(this.getGamePlayer(), getPlayerBridge());
        // TODO only do forum post if there is a combat
      }
    } else if (GameStep.isBattleStepName(name)) {
      battle();
    } else if (GameStep.isPlaceStepName(name)) {
      place();
    } else if (GameStep.isPoliticsStepName(name)) {
      politics(true);
    } else if (GameStep.isUserActionsStepName(name)) {
      userActions(true);
    } else if (GameStep.isEndTurnStepName(name)) {
      endTurn();
      // reset our sounds
      soundPlayedAlreadyCombatMove = false;
      soundPlayedAlreadyNonCombatMove = false;
      soundPlayedAlreadyPurchase = false;
      soundPlayedAlreadyTechnology = false;
      soundPlayedAlreadyBattle = false;
      soundPlayedAlreadyEndTurn = false;
      soundPlayedAlreadyPlacement = false;
    } else {
      badStep = !GameStep.isTechActivationStepName(name);
    }
    disableEditModeMenuOffEdt();
    if (badStep) {
      throw new IllegalArgumentException("Unrecognized step name: " + name);
    }
  }

  private void enableEditModeMenu() {
    try {
      ui.setEditDelegateOffEdt(
          (IEditDelegate) getPlayerBridge().getRemotePersistentDelegate("edit"));
    } catch (final GameOverException e) {
      return;
    } catch (final Exception e) {
      log.error("Failed to set edit delegate", e);
    }
    SwingUtilities.invokeLater(
        () -> {
          ui.getEditModeButtonModel().addActionListener(editModeAction);
          ui.getEditModeButtonModel().setEnabled(true);
        });
  }

  private void disableEditModeMenuOffEdt() {
    ui.setEditDelegateOffEdt(null);
    SwingUtilities.invokeLater(
        () -> {
          ui.getEditModeButtonModel().setEnabled(false);
          ui.getEditModeButtonModel().removeActionListener(editModeAction);
        });
  }

  private void tech() {
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    final ITechDelegate techDelegate;
    try {
      techDelegate = (ITechDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      // for some reason the client is not seeing or getting these errors, so print to err too
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }

    final GamePlayer gamePlayer = this.getGamePlayer();
    if (!soundPlayedAlreadyTechnology) {
      playSound(SoundPath.CLIP_PHASE_TECHNOLOGY);
      soundPlayedAlreadyTechnology = true;
    }
    if (StagedTechnology.inUse(getGameData())) {
      stagedTech(techDelegate, gamePlayer);
      return;
    }
    final TechRoll techRoll = ui.getTechRolls(gamePlayer);
    if (techRoll != null) {
      final TechResults techResults =
          techDelegate.rollTech(
              techRoll.getRolls(),
              techRoll.getTech(),
              techRoll.getNewTokens(),
              techRoll.getWhoPaysHowMuch());
      if (techResults.isError()) {
        ui.notifyErrorOffEdt(techResults.getErrorString());
        tech();
      } else {
        ui.notifyTechResultsOffEdt(techResults);
      }
    }
  }

  /** Staged technology: the player picks the technologies to roll for, then rolls. */
  private void stagedTech(final ITechDelegate techDelegate, final GamePlayer gamePlayer) {
    final GameData data = getGameData();
    final List<StagedTechnology.Option> options;
    final int rolls;
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      options = StagedTechnology.options(data, gamePlayer);
      rolls = StagedTechnology.rolls(data, gamePlayer);
    }
    if (rolls <= 0 || options.stream().noneMatch(StagedTechnology.Option::available)) {
      return;
    }
    final Optional<List<TechnologyFrontier>> chosen =
        Interruptibles.awaitResult(
                () ->
                    SwingAction.invokeAndWaitResult(
                        () -> StagedTechDialog.choose(ui, options, rolls)))
            .result
            .flatMap(c -> c);
    if (chosen.isEmpty() || chosen.get().isEmpty()) {
      return;
    }
    final TechResults results = techDelegate.rollStagedTech(chosen.get());
    if (results.isError()) {
      ui.notifyErrorOffEdt(results.getErrorString());
      stagedTech(techDelegate, gamePlayer);
      return;
    }
    final StringBuilder text = new StringBuilder("<html>");
    for (int i = 0; i < chosen.get().size(); i++) {
      final String name = chosen.get().get(i).getName();
      final StagedTechnology.Option o =
          options.stream().filter(x -> x.getName().equals(name)).findFirst().orElseThrow();
      final int value = results.getRolls()[i] + 1;
      text.append(name)
          .append(": rolled ")
          .append(value)
          .append(", needs ")
          .append(o.roll())
          .append("+: ")
          .append(value >= o.roll() ? "gains " + o.next().getName() : "no progress")
          .append("<br>");
    }
    ui.notifyMessageOffEdt(text.append("</html>").toString(), "Technology rolls");
  }

  /**
   * After non-combat movement the player may send ships in port; returns false to go back to
   * movement instead.
   */
  private boolean goInPort(final IMoveDelegate moveDel, final GamePlayer gamePlayer) {
    final GameData data = getGameData();
    final List<InPortDialog.Option> options = new ArrayList<>();
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      if (!InPort.inUse(data)) {
        return true;
      }
      for (final Territory sea : data.getMap().getTerritories()) {
        // like ships, by type, damage and cargo, for each port
        final Map<List<Object>, List<Unit>> groups = new LinkedHashMap<>();
        for (final Unit ship : sea.getMatches(Matches.unitIsOwnedBy(gamePlayer))) {
          for (final Territory land : InPort.ports(data, gamePlayer, ship, sea)) {
            final String name =
                ship.getType().getName()
                    + (ship.getHits() > 0 ? " (damaged)" : "")
                    + (ship.getTransporting(sea).isEmpty() ? "" : " (loaded)");
            groups.computeIfAbsent(List.of(name, land), k -> new ArrayList<>()).add(ship);
          }
        }
        groups.forEach(
            (key, ships) ->
                options.add(
                    new InPortDialog.Option(
                        sea, (Territory) key.get(1), (String) key.get(0), ships)));
      }
    }
    if (options.isEmpty()) {
      return true;
    }
    final Optional<Map<InPortDialog.Entry, Set<Unit>>> chosen =
        Interruptibles.awaitResult(
                () -> SwingAction.invokeAndWaitResult(() -> InPortDialog.choose(ui, options)))
            .result
            .flatMap(c -> c);
    if (chosen.isEmpty()) {
      return false;
    }
    for (final Map.Entry<InPortDialog.Entry, Set<Unit>> e : chosen.get().entrySet()) {
      final InPortDialog.Entry entry = e.getKey();
      final List<Unit> units;
      try (GameData.Unlocker ignored = data.acquireReadLock()) {
        units = InPort.withCargo(e.getValue(), entry.sea());
      }
      final Optional<String> error =
          moveDel.performMove(new MoveDescription(units, new Route(entry.sea(), entry.land())));
      if (error.isPresent()) {
        ui.notifyErrorOffEdt(error.get());
        return goInPort(moveDel, gamePlayer);
      }
    }
    return true;
  }

  private void move(final boolean nonCombat, final String stepName) {
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    final IMoveDelegate moveDel;
    try {
      moveDel = (IMoveDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      // for some reason the client is not seeing or getting these errors, so print to err too
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }

    final GamePlayer gamePlayer = this.getGamePlayer();

    if (nonCombat && !soundPlayedAlreadyNonCombatMove) {
      playSound(SoundPath.CLIP_PHASE_MOVE_NONCOMBAT);
      soundPlayedAlreadyNonCombatMove = true;
    }

    if (!nonCombat && !soundPlayedAlreadyCombatMove) {
      playSound(SoundPath.CLIP_PHASE_MOVE_COMBAT);
      soundPlayedAlreadyCombatMove = true;
    }
    // getMove will block until all moves are done. We recursively call this same method until
    // getMove stops blocking.
    final MoveDescription moveDescription =
        ui.getMoveOffEdt(gamePlayer, getPlayerBridge(), nonCombat, stepName);
    if (moveDescription == null) {
      if (GameStepPropertiesHelper.isRemoveAirThatCanNotLand(getGameData())
          && !canAirLand(true, gamePlayer)) {
        // continue with the move loop
        move(nonCombat, stepName);
      } else if (nonCombat && !goInPort(moveDel, gamePlayer)) {
        move(true, stepName);
      }
      if (!nonCombat && canUnitsFight()) {
        move(false, stepName);
      }
      return;
    }
    moveDel.performMove(moveDescription).ifPresent(error -> ui.notifyErrorOffEdt(error));
    move(nonCombat, stepName);
  }

  private boolean canAirLand(final boolean movePhase, final GamePlayer player) {
    final Collection<Territory> airCantLand;
    try {
      if (movePhase) {
        airCantLand =
            ((IMoveDelegate) getPlayerBridge().getRemoteDelegate())
                .getTerritoriesWhereAirCantLand(player);
      } else {
        airCantLand =
            ((IAbstractPlaceDelegate) getPlayerBridge().getRemoteDelegate())
                .getTerritoriesWhereAirCantLand();
      }
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }
    return airCantLand.isEmpty()
        || ui.getOkToLetAirDieOffEdt(this.getGamePlayer(), airCantLand, movePhase);
  }

  private boolean canUnitsFight() {
    final Collection<Territory> unitsCantFight;
    try {
      unitsCantFight =
          ((IMoveDelegate) getPlayerBridge().getRemoteDelegate())
              .getTerritoriesWhereUnitsCantFight();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }
    return !(unitsCantFight.isEmpty() || ui.getOkToLetUnitsDieOffEdt(unitsCantFight));
  }

  private void purchase(final boolean bid, final boolean keepCurrentPurchase) {
    if (getPlayerBridge().isGameOver()) {
      return;
    }

    final GamePlayer gamePlayer = this.getGamePlayer();
    // play a sound for this phase
    if (!bid && !soundPlayedAlreadyPurchase) {
      playSound(SoundPath.CLIP_PHASE_PURCHASE);
      soundPlayedAlreadyPurchase = true;
    }
    // Check if any factories need to be repaired
    final GameData data = getGameData();
    final boolean isOnlyRepairIfDisabled = GameStepPropertiesHelper.isOnlyRepairIfDisabled(data);
    if (gamePlayer.getRepairFrontier() != null
        && gamePlayer.getRepairFrontier().getRules() != null
        && !gamePlayer.getRepairFrontier().getRules().isEmpty()
        && Properties.getDamageFromBombingDoneToUnitsInsteadOfTerritories(data.getProperties())) {
      Predicate<Unit> myDamaged =
          Matches.unitIsOwnedBy(gamePlayer).and(Matches.unitHasTakenSomeBombingUnitDamage());
      if (isOnlyRepairIfDisabled) {
        myDamaged = myDamaged.and(Matches.unitIsDisabled());
      }
      final Collection<Unit> damagedUnits = new ArrayList<>();
      for (final Territory t : data.getMap().getTerritories()) {
        damagedUnits.addAll(CollectionUtils.getMatches(t.getUnits(), myDamaged));
      }
      if (!damagedUnits.isEmpty()) {
        final Map<Unit, IntegerMap<RepairRule>> repair =
            ui.getRepair(
                gamePlayer, bid, GameStepPropertiesHelper.getRepairPlayers(data, gamePlayer));
        if (repair != null) {
          final IPurchaseDelegate purchaseDel;
          try {
            purchaseDel = (IPurchaseDelegate) getPlayerBridge().getRemoteDelegate();
          } catch (final ClassCastException e) {
            final String errorContext =
                "PlayerBridge step name: "
                    + getPlayerBridge().getStepName()
                    + ", Remote class name: "
                    + getPlayerBridge().getRemoteDelegate().getClass();
            // for some reason the client is not seeing or getting these errors, so print to err
            // too
            log.error(errorContext, e);
            throw new IllegalStateException(errorContext, e);
          }
          final String error = purchaseDel.purchaseRepair(repair);
          if (error != null) {
            ui.notifyErrorOffEdt(error);
            // don't give up, keep going
            purchase(bid, true);
          }
        }
      }
    }
    if (isOnlyRepairIfDisabled) {
      return;
    }
    final IntegerMap<ProductionRule> prod = ui.getProduction(gamePlayer, bid, keepCurrentPurchase);
    if (prod == null) {
      return;
    }
    final IPurchaseDelegate purchaseDel;
    try {
      purchaseDel = (IPurchaseDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }
    final String purchaseError = purchaseDel.purchase(prod);
    if (purchaseError != null) {
      ui.notifyErrorOffEdt(purchaseError);
      // don't give up, keep going
      purchase(bid, true);
      return;
    }
    if (!bid) {
      lendLease(purchaseDel, gamePlayer);
      diplomacy(purchaseDel, gamePlayer);
    }
  }

  /** Diplomacy (e.g. Global War 1936 rule 8.8): made after Lend-lease. */
  private void diplomacy(final IPurchaseDelegate purchaseDel, final GamePlayer gamePlayer) {
    final GameData data = getGameData();
    final DiplomacyDialog.State state;
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      if (!Diplomacy.inUse(data)) {
        return;
      }
      final Map<GamePlayer, Integer> targets = new LinkedHashMap<>();
      for (final GamePlayer n : Diplomacy.targets(data, gamePlayer)) {
        targets.put(n, Diplomacy.stage(data, gamePlayer, n));
      }
      state =
          new DiplomacyDialog.State(
              Diplomacy.relationships(data, gamePlayer),
              Diplomacy.capacity(data, gamePlayer),
              Diplomacy.rolls(data, gamePlayer),
              Properties.getDiplomacyHit(data.getProperties()),
              targets,
              Diplomacy.antiTargets(data, gamePlayer));
    }
    final boolean mustRecall = state.relationships().size() > state.capacity();
    if ((state.targets().isEmpty() || state.rolls() == 0)
        && state.anti().isEmpty()
        && !mustRecall) {
      return;
    }
    final Optional<Diplomacy.Orders> chosen =
        Interruptibles.awaitResult(
                () -> SwingAction.invokeAndWaitResult(() -> DiplomacyDialog.choose(ui, state)))
            .result
            .flatMap(c -> c);
    if (chosen.isEmpty() || chosen.get().isEmpty()) {
      return;
    }
    final String error = purchaseDel.rollDiplomacy(chosen.get());
    if (error != null) {
      ui.notifyErrorOffEdt(error);
      diplomacy(purchaseDel, gamePlayer);
    }
  }

  /** Lend-lease (e.g. Global War 1936 rule 8.7): declared after purchasing. */
  private void lendLease(final IPurchaseDelegate purchaseDel, final GamePlayer gamePlayer) {
    final GameData data = getGameData();
    final Map<GamePlayer, List<LendLease.Choice>> choices = new LinkedHashMap<>();
    final int ipp;
    try (GameData.Unlocker ignored = data.acquireReadLock()) {
      if (!LendLease.inUse(data)) {
        return;
      }
      for (final GamePlayer recipient : LendLease.recipients(data, gamePlayer)) {
        choices.put(recipient, LendLease.choices(data, gamePlayer, recipient));
      }
      ipp =
          gamePlayer
              .getResources()
              .getQuantity(data.getResourceList().getResourceOrThrow(Constants.PUS));
    }
    if (choices.isEmpty()) {
      return;
    }
    final Optional<List<LendLease.Order>> chosen =
        Interruptibles.awaitResult(
                () ->
                    SwingAction.invokeAndWaitResult(() -> LendLeaseDialog.choose(ui, choices, ipp)))
            .result
            .flatMap(c -> c);
    if (chosen.isEmpty() || chosen.get().isEmpty()) {
      return;
    }
    final String error = purchaseDel.declareLendLease(chosen.get());
    if (error != null) {
      ui.notifyErrorOffEdt(error);
      lendLease(purchaseDel, gamePlayer);
    }
  }

  @Override
  public CasualtyDetails selectCasualties(
      final Collection<Unit> selectFrom,
      final Map<Unit, Collection<Unit>> dependents,
      final int count,
      final String message,
      final DiceRoll dice,
      final GamePlayer hit,
      final Collection<Unit> friendlyUnits,
      final Collection<Unit> enemyUnits,
      final boolean amphibious,
      final Collection<Unit> amphibiousLandAttackers,
      final CasualtyList defaultCasualties,
      final UUID battleId,
      final Territory battleTerritory,
      final boolean allowMultipleHitsPerUnit) {
    return ui.getBattlePanel()
        .getCasualties(
            selectFrom,
            dependents,
            count,
            message,
            dice,
            hit,
            defaultCasualties,
            battleId,
            allowMultipleHitsPerUnit);
  }

  @Override
  public int[] selectFixedDice(
      final int numDice, final int hitAt, final String title, final int diceSides) {
    return ui.selectFixedDice(numDice, hitAt, title, diceSides);
  }

  @Override
  public Territory selectBombardingTerritory(
      final Unit unit,
      final Territory unitTerritory,
      final Collection<Territory> territories,
      final boolean noneAvailable) {
    return ui.getBattlePanel().getBombardment(unit, unitTerritory, territories);
  }

  @Override
  public boolean selectAttackSubs(final Territory unitTerritory) {
    return ui.getBattlePanel().getAttackSubs(unitTerritory);
  }

  @Override
  public boolean selectAttackTransports(final Territory unitTerritory) {
    return ui.getBattlePanel().getAttackTransports(unitTerritory);
  }

  @Override
  public boolean selectAttackUnits(final Territory unitTerritory) {
    return ui.getBattlePanel().getAttackUnits(unitTerritory);
  }

  @Override
  public boolean selectShoreBombard(final Territory unitTerritory) {
    return ui.getBattlePanel().getShoreBombard(unitTerritory);
  }

  @Override
  public void reportError(final String error) {
    ui.notifyErrorOffEdt(error);
  }

  @Override
  public void reportMessage(final String message, final String title) {
    if (ui != null) {
      ui.notifyMessageOffEdt(message, title);
    }
  }

  @Override
  public boolean shouldBomberBomb(final Territory territory) {
    return ui.getStrategicBombingRaid(territory);
  }

  @Override
  public Unit whatShouldBomberBomb(
      final Territory territory,
      final Collection<Unit> potentialTargets,
      final Collection<Unit> bombers) {
    return ui.getStrategicBombingRaidTarget(territory, potentialTargets, bombers);
  }

  @Override
  public Territory whereShouldRocketsAttack(
      final Collection<Territory> candidates, final Territory from) {
    return ui.getRocketAttack(candidates, from);
  }

  @Override
  public Territory selectBorderFacing(
      final Unit unit, final Territory zone, final Collection<Territory> candidates) {
    return ui.selectBorderFacing(unit, zone, candidates);
  }

  @Override
  public int chooseAlignment(final String question, final List<String> nations) {
    if (nations.isEmpty() || getPlayerBridge().isGameOver()) {
      return -1;
    }
    final String title = "Alignment: " + getGamePlayer().getName();
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final String none = "No Alignment";
                      final List<String> choices = new ArrayList<>(nations);
                      choices.add(none);
                      final Object chosen =
                          JOptionPane.showInputDialog(
                              ui,
                              question,
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              choices.toArray(),
                              none);
                      return chosen == null ? -1 : nations.indexOf(chosen);
                    }))
        .result
        .orElse(-1);
  }

  @Override
  public int chooseGift(final String question, final List<String> nations) {
    if (nations.isEmpty() || getPlayerBridge().isGameOver()) {
      return -1;
    }
    final String title = "Conquest: " + getGamePlayer().getName();
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final String keep = "Keep it";
                      final List<String> choices = new ArrayList<>();
                      choices.add(keep);
                      nations.forEach(n -> choices.add("Give it to " + n.replace('_', ' ')));
                      final Object chosen =
                          JOptionPane.showInputDialog(
                              ui,
                              question,
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              choices.toArray(),
                              keep);
                      return chosen == null ? -1 : choices.indexOf(chosen) - 1;
                    }))
        .result
        .orElse(-1);
  }

  @Override
  public @Nullable Territory chooseCivilWarZone(
      final GamePlayer player,
      final CivilWarChoice choice,
      final String question,
      final List<Territory> options) {
    if (options.isEmpty() || getPlayerBridge().isGameOver()) {
      return null;
    }
    final List<String> names = options.stream().map(Territory::getName).toList();
    final String title =
        switch (choice) {
          case VOLUNTEERS -> "Volunteers";
          case CONDOR_LEGION, CONDOR_LEGION_TRANSFER, CONDOR_LEGION_RECALL -> "Condor Legion";
          case CAPITAL, CAPITAL_BACK -> "Capital";
          case PUPPET_FLEET, ACQUIRED_SHIP -> "Ships";
          case EVACUATION -> "Units Must Leave";
          case SURPRISE_ATTACK, SURPRISE_LANDING -> "Surprise Attack";
          case DAK, DAK_RECALL -> "Deutsches Afrika Korps";
        };
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final Object chosen =
                          JOptionPane.showInputDialog(
                              ui,
                              question,
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              names.toArray(),
                              names.get(0));
                      final int index = chosen == null ? -1 : names.indexOf(chosen);
                      return index >= 0 ? options.get(index) : null;
                    }))
        .result
        .orElse(null);
  }

  @Override
  public boolean takeControlledIncome(
      final GamePlayer nation, final int income, final String question) {
    if (getPlayerBridge().isGameOver()) {
      return false;
    }
    final String[] options = {
      "To " + getGamePlayer().getName().replace('_', ' '),
      nation.getName().replace('_', ' ') + " keeps it"
    };
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () ->
                        JOptionPane.showOptionDialog(
                                ui,
                                question,
                                "Income",
                                JOptionPane.DEFAULT_OPTION,
                                JOptionPane.QUESTION_MESSAGE,
                                null,
                                options,
                                options[0])
                            != 1))
        .result
        .orElse(true);
  }

  @Override
  public @Nullable InfluenceOption chooseInfluence(
      final GamePlayer player, final String question, final List<InfluenceOption> options) {
    if (options.isEmpty() || getPlayerBridge().isGameOver()) {
      return null;
    }
    final String title = "Influence roll: " + player.getName().replace('_', ' ');
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final Object chosen =
                          JOptionPane.showInputDialog(
                              ui,
                              question + " (Cancel: no roll)",
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              options.toArray(),
                              options.get(0));
                      if (!(chosen instanceof InfluenceOption option)) {
                        return null;
                      }
                      if (option.getMaxSpend() <= 0) {
                        return option;
                      }
                      // "Each IPP spent subtracts 1 from the influence roll"
                      final Integer[] amounts = new Integer[option.getMaxSpend() + 1];
                      for (int i = 0; i < amounts.length; i++) {
                        amounts[i] = i;
                      }
                      final Object spend =
                          JOptionPane.showInputDialog(
                              ui,
                              "How many IPP does it spend? Each lowers the roll by 1; a "
                                  + player.getData().getDiceSides()
                                  + " still backfires.",
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              amounts,
                              amounts[0]);
                      return spend instanceof Integer ipp ? option.withSpend(ipp) : null;
                    }))
        .result
        .orElse(null);
  }

  @Override
  public @Nullable RecruitmentOption chooseRecruitment(
      final GamePlayer nation, final String question, final List<RecruitmentOption> options) {
    return chooseUnitsOption(
        "Recruitment: " + nation.getName().replace('_', ' '), question, options);
  }

  @Override
  public @Nullable RecruitmentOption chooseObjectivePlacement(
      final GamePlayer nation, final String question, final List<RecruitmentOption> options) {
    return chooseUnitsOption(
        "Strategic objective: " + nation.getName().replace('_', ' '), question, options);
  }

  @Override
  public int chooseObjectiveTechnology(
      final GamePlayer nation, final String question, final List<String> technologies) {
    if (technologies.isEmpty() || getPlayerBridge().isGameOver()) {
      return -1;
    }
    final String title = "Technology: " + nation.getName().replace('_', ' ');
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final Object chosen =
                          JOptionPane.showInputDialog(
                              ui,
                              question,
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              technologies.toArray(),
                              technologies.get(0));
                      return chosen == null ? -1 : technologies.indexOf(chosen);
                    }))
        .result
        .orElse(-1);
  }

  @Override
  public boolean useAbility(final GamePlayer nation, final String kind, final String question) {
    if (getPlayerBridge().isGameOver()) {
      return false;
    }
    final String title = "Special ability: " + nation.getName().replace('_', ' ');
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () ->
                        JOptionPane.showConfirmDialog(
                                ui,
                                question,
                                title,
                                JOptionPane.YES_NO_OPTION,
                                JOptionPane.QUESTION_MESSAGE)
                            == JOptionPane.YES_OPTION))
        .result
        .orElse(false);
  }

  @Override
  public @Nullable FactoryMoveOption chooseFactoryMove(
      final GamePlayer nation, final String question, final List<FactoryMoveOption> options) {
    if (options.isEmpty() || getPlayerBridge().isGameOver()) {
      return null;
    }
    final String title = "Special ability: " + nation.getName().replace('_', ' ');
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      // first the factory, then where it goes
                      final Map<String, List<FactoryMoveOption>> byFactory = new LinkedHashMap<>();
                      for (final FactoryMoveOption o : options) {
                        byFactory.computeIfAbsent(o.factoryLabel(), k -> new ArrayList<>()).add(o);
                      }
                      final String[] factories = byFactory.keySet().toArray(new String[0]);
                      final Object factory =
                          JOptionPane.showInputDialog(
                              ui,
                              question + " (Cancel: move none)",
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              factories,
                              factories[0]);
                      if (!(factory instanceof String key)) {
                        return null;
                      }
                      final List<FactoryMoveOption> to = byFactory.get(key);
                      final String[] labels =
                          to.stream()
                              .map(FactoryMoveOption::destinationLabel)
                              .toArray(String[]::new);
                      final Object where =
                          JOptionPane.showInputDialog(
                              ui,
                              "Where does the " + key + " go? (Cancel: move none)",
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              labels,
                              labels[0]);
                      if (where == null) {
                        return null;
                      }
                      final int i = List.of(labels).indexOf(where);
                      return i < 0 ? null : to.get(i);
                    }))
        .result
        .orElse(null);
  }

  @Override
  public Collection<Unit> chooseFacilitiesToDestroy(
      final GamePlayer nation, final String question, final Map<Territory, List<Unit>> facilities) {
    return chooseUnitsInZones(
        "Special ability: " + nation.getName().replace('_', ' '), question, facilities);
  }

  @Override
  public Collection<Unit> chooseDakUnits(
      final GamePlayer player,
      final DakChoice choice,
      final String question,
      final Map<Territory, List<Unit>> units) {
    return chooseUnitsInZones("Deutsches Afrika Korps", question, units);
  }

  @Override
  public IntegerMap<UnitType> chooseDakReplacements(
      final GamePlayer player, final String question, final IntegerMap<UnitType> missing) {
    if (missing.isEmpty() || getPlayerBridge().isGameOver()) {
      return new IntegerMap<>();
    }
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final JPanel panel = new JPanel();
                      panel.setLayout(
                          new javax.swing.BoxLayout(panel, javax.swing.BoxLayout.Y_AXIS));
                      panel.add(new JLabel(question));
                      final Map<JCheckBox, UnitType> boxes = new LinkedHashMap<>();
                      for (final UnitType type : missing.keySet()) {
                        for (int i = 0; i < missing.getInt(type); i++) {
                          final JCheckBox box = new JCheckBox(type.getName().replace('_', ' '));
                          boxes.put(box, type);
                          panel.add(box);
                        }
                      }
                      final int answer =
                          JOptionPane.showConfirmDialog(
                              ui,
                              new javax.swing.JScrollPane(panel),
                              "Deutsches Afrika Korps",
                              JOptionPane.OK_CANCEL_OPTION,
                              JOptionPane.QUESTION_MESSAGE);
                      final IntegerMap<UnitType> out = new IntegerMap<>();
                      if (answer == JOptionPane.OK_OPTION) {
                        boxes.forEach(
                            (box, type) -> {
                              if (box.isSelected()) {
                                out.add(type, 1);
                              }
                            });
                      }
                      return out;
                    }))
        .result
        .orElse(new IntegerMap<>());
  }

  /** A checkbox for each of {@code units}, by land zone; the ones ticked, in order. */
  private Collection<Unit> chooseUnitsInZones(
      final String title, final String question, final Map<Territory, List<Unit>> facilities) {
    if (facilities.isEmpty() || getPlayerBridge().isGameOver()) {
      return List.of();
    }
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final JPanel panel = new JPanel();
                      panel.setLayout(
                          new javax.swing.BoxLayout(panel, javax.swing.BoxLayout.Y_AXIS));
                      panel.add(new JLabel(question));
                      final Map<JCheckBox, Unit> boxes = new LinkedHashMap<>();
                      for (final Map.Entry<Territory, List<Unit>> e : facilities.entrySet()) {
                        for (final Unit u : e.getValue()) {
                          final JCheckBox box =
                              new JCheckBox(
                                  u.getType().getName().replace('_', ' ')
                                      + " in "
                                      + e.getKey().getName());
                          boxes.put(box, u);
                          panel.add(box);
                        }
                      }
                      final int answer =
                          JOptionPane.showConfirmDialog(
                              ui,
                              new javax.swing.JScrollPane(panel),
                              title,
                              JOptionPane.OK_CANCEL_OPTION,
                              JOptionPane.QUESTION_MESSAGE);
                      if (answer != JOptionPane.OK_OPTION) {
                        return List.<Unit>of();
                      }
                      return boxes.entrySet().stream()
                          .filter(e -> e.getKey().isSelected())
                          .map(Map.Entry::getValue)
                          .toList();
                    }))
        .result
        .orElse(List.of());
  }

  /** One of {@code options}; for units, with the land zone each unit goes to. */
  private @Nullable RecruitmentOption chooseUnitsOption(
      final String title, final String question, final List<RecruitmentOption> options) {
    if (options.isEmpty() || getPlayerBridge().isGameOver()) {
      return null;
    }
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      final Object chosen =
                          JOptionPane.showInputDialog(
                              ui,
                              question,
                              title,
                              JOptionPane.QUESTION_MESSAGE,
                              null,
                              options.toArray(),
                              options.get(0));
                      if (!(chosen instanceof RecruitmentOption option)) {
                        return null;
                      }
                      if (option.getKind() != RecruitmentOption.Kind.UNITS) {
                        return option;
                      }
                      // rules 12.7, 3.3: each unit to a land zone of its own choosing
                      final List<String> names =
                          option.getZones().stream().map(Territory::getName).toList();
                      final List<Territory> where = new ArrayList<>();
                      for (int i = 0; i < option.getCount(); i++) {
                        final Object zone =
                            JOptionPane.showInputDialog(
                                ui,
                                "Where does "
                                    + (option.getCount() > 1 ? "unit " + (i + 1) + " of " : "")
                                    + option.describe()
                                    + " go?",
                                title,
                                JOptionPane.QUESTION_MESSAGE,
                                null,
                                names.toArray(),
                                names.get(
                                    option
                                        .getZones()
                                        .indexOf(
                                            where.isEmpty()
                                                ? option.getZones().get(0)
                                                : where.get(0))));
                        final int index = zone == null ? -1 : names.indexOf(zone);
                        where.add(
                            index >= 0
                                ? option.getZones().get(index)
                                : where.isEmpty() ? option.getZones().get(0) : where.get(0));
                      }
                      return option.placing(where);
                    }))
        .result
        .orElse(null);
  }

  @Override
  public int chooseDeclarationOfWar(
      final String question,
      final List<String> options,
      final @Nullable Territory zone,
      final Collection<Unit> arriving) {
    if (options.isEmpty() || getPlayerBridge().isGameOver()) {
      return -1;
    }
    if (zone != null) {
      ui.getMapPanel().centerOn(zone);
    }
    final String title = "Declaration of War: " + getGamePlayer().getName();
    return Interruptibles.awaitResult(
            () ->
                SwingAction.invokeAndWaitResult(
                    () -> {
                      if (options.size() == 1) {
                        return JOptionPane.showConfirmDialog(
                                    ui,
                                    question + "\n\n" + options.get(0) + "?",
                                    title,
                                    JOptionPane.YES_NO_OPTION,
                                    JOptionPane.WARNING_MESSAGE)
                                == JOptionPane.YES_OPTION
                            ? 0
                            : -1;
                      }
                      final String none = "No declaration";
                      final List<String> choices = new ArrayList<>(options);
                      choices.add(none);
                      final Object chosen =
                          JOptionPane.showInputDialog(
                              ui,
                              question,
                              title,
                              JOptionPane.WARNING_MESSAGE,
                              null,
                              choices.toArray(),
                              none);
                      return chosen == null ? -1 : options.indexOf(chosen);
                    }))
        .result
        .orElse(-1);
  }

  @Override
  public Collection<Unit> getNumberOfFightersToMoveToNewCarrier(
      final Collection<Unit> fightersThatCanBeMoved, final Territory from) {
    return ui.moveFightersToCarrierOffEdt(fightersThatCanBeMoved, from);
  }

  @Override
  public Territory selectTerritoryForAirToLand(
      final Collection<Territory> candidates,
      final Territory currentTerritory,
      final String unitMessage) {
    return ui.selectTerritoryForAirToLand(candidates, currentTerritory, unitMessage);
  }

  @Override
  public boolean confirmMoveInFaceOfAa(final Collection<Territory> aaFiringTerritories) {
    if (!ClientSetting.showAaFlyoverWarning.getValueOrThrow()) {
      return true;
    }
    String question =
        "Your units will be fired on in: "
            + MyFormatter.defaultNamedToTextList(aaFiringTerritories)
            + ".  Do you still want to move?";
    JCheckBox dontWarnAgain = new JCheckBox("Don't show this warning again");
    JPanel panel =
        new JPanelBuilder()
            .borderLayout()
            .addCenter(new JLabel(question))
            .addSouth(dontWarnAgain)
            .build();
    boolean result = ui.getOkOffEdt(panel, question);
    if (dontWarnAgain.isSelected()) {
      ClientSetting.showAaFlyoverWarning.setValue(false);
    }
    return result;
  }

  @Override
  public boolean confirmMoveKamikaze() {
    final String question =
        "Not all air units in destination territory can land, do you still want to move?";
    return ui.getOkOffEdt(question, question);
  }

  @Override
  public boolean acceptAction(
      final GamePlayer playerSendingProposal,
      final String acceptanceQuestion,
      final boolean politics) {
    return !getGamePlayer().amNotDeadYet()
        || getPlayerBridge().isGameOver()
        || ui.acceptActionOffEdt(
            playerSendingProposal,
            "To " + getGamePlayer().getName() + ": " + acceptanceQuestion,
            politics);
  }

  private void battle() {
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    final IBattleDelegate battleDel;
    try {
      battleDel = (IBattleDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }

    final GamePlayer gamePlayer = this.getGamePlayer();
    while (true) {
      if (getPlayerBridge().isGameOver()) {
        return;
      }
      final BattleListing battleListing = battleDel.getBattleListing();
      if (battleListing.isEmpty()) {
        return;
      }
      if (!soundPlayedAlreadyBattle) {
        playSound(SoundPath.CLIP_PHASE_BATTLE);
        soundPlayedAlreadyBattle = true;
      }
      final FightBattleDetails details = ui.getBattleOffEdt(gamePlayer, battleListing);
      if (getPlayerBridge().isGameOver()) {
        return;
      }
      if (details != null) {
        final String error =
            battleDel.fightBattle(
                details.getWhere(), details.isBombingRaid(), details.getBattleType());
        if (error != null) {
          ui.notifyErrorOffEdt(error);
        }
      }
    }
  }

  private void place() {
    final boolean bid = GameStepPropertiesHelper.isBid(getGameData());
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    final GamePlayer gamePlayer = this.getGamePlayer();
    final IAbstractPlaceDelegate placeDel;
    try {
      placeDel = (IAbstractPlaceDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }
    while (true) {
      if (!soundPlayedAlreadyPlacement) {
        playSound(SoundPath.CLIP_PHASE_PLACEMENT);
        soundPlayedAlreadyPlacement = true;
      }
      final PlaceData placeData = ui.waitForPlaceOffEdt(gamePlayer, bid, getPlayerBridge());
      if (placeData == null) {
        // this only happens in lhtr rules
        if (!GameStepPropertiesHelper.isRemoveAirThatCanNotLand(getGameData())
            || canAirLand(false, gamePlayer)
            || getPlayerBridge().isGameOver()) {
          return;
        }
        continue;
      }
      placeDel
          .placeUnits(
              placeData.getUnits(),
              placeData.getAt(),
              bid ? IAbstractPlaceDelegate.BidMode.BID : IAbstractPlaceDelegate.BidMode.NOT_BID)
          .ifPresent(error -> ui.notifyErrorOffEdt(error));
    }
  }

  private void endTurn() {
    if (getPlayerBridge().isGameOver()) {
      return;
    }
    // play a sound for this phase
    final IAbstractForumPosterDelegate endTurnDelegate;
    try {
      endTurnDelegate = (IAbstractForumPosterDelegate) getPlayerBridge().getRemoteDelegate();
    } catch (final ClassCastException e) {
      final String errorContext =
          "PlayerBridge step name: "
              + getPlayerBridge().getStepName()
              + ", Remote class name: "
              + getPlayerBridge().getRemoteDelegate().getClass();
      log.error(errorContext, e);
      throw new IllegalStateException(errorContext, e);
    }
    if (!soundPlayedAlreadyEndTurn
        && TerritoryAttachment.doWeHaveEnoughCapitalsToProduce(
            this.getGamePlayer(), getGameData().getMap())) {
      // do not play if we are reloading a save game from pbem (gets annoying)
      if (!endTurnDelegate.getHasPostedTurnSummary()) {
        playSound(SoundPath.CLIP_PHASE_END_TURN);
      }
      soundPlayedAlreadyEndTurn = true;
    }
    ui.waitForEndTurnOffEdt(this.getGamePlayer(), getPlayerBridge());
  }

  @Override
  public Optional<Territory> retreatQuery(
      final UUID battleId,
      final boolean submerge,
      final Territory battleTerritory,
      final Collection<Territory> possibleTerritories,
      final String message) {
    return ui.getBattlePanel().getRetreat(battleId, message, possibleTerritories, submerge);
  }

  @Override
  public Map<Territory, Collection<Unit>> scrambleUnitsQuery(
      final Territory scrambleTo,
      final Map<Territory, Tuple<Collection<Unit>, Collection<Unit>>> possibleScramblers) {
    return ui.scrambleUnitsQuery(scrambleTo, possibleScramblers);
  }

  @Override
  public Collection<Unit> selectUnitsQuery(
      final Territory current, final Collection<Unit> possible, final String message) {
    return ui.selectUnitsQuery(current, possible, message);
  }

  @Override
  public void confirmEnemyCasualties(
      final UUID battleId, final String message, final GamePlayer hitPlayer) {
    // no need, we have already confirmed since we are firing player
    if (ui.getLocalPlayers().playing(hitPlayer)) {
      return;
    }
    // we don't want to confirm enemy casualties
    if (!ClientSetting.confirmEnemyCasualties.getValueOrThrow()) {
      return;
    }
    ui.getBattlePanel().confirmCasualties(battleId, message);
  }

  @Override
  public void confirmOwnCasualties(final UUID battleId, final String message) {
    ui.getBattlePanel().confirmCasualties(battleId, message);
  }

  @Override
  public @Nullable Map<Territory, Map<Unit, IntegerMap<Resource>>> selectKamikazeSuicideAttacks(
      final Map<Territory, Collection<Unit>> possibleUnitsToAttack) {
    final GamePlayer gamePlayer = this.getGamePlayer();
    final PlayerAttachment pa = PlayerAttachment.get(gamePlayer);
    if (pa == null) {
      return null;
    }
    final IntegerMap<Resource> resourcesAndAttackValues = pa.getSuicideAttackResources();
    if (resourcesAndAttackValues.isEmpty()) {
      return null;
    }
    final IntegerMap<Resource> playerResourceCollection =
        gamePlayer.getResources().getResourcesCopy();
    final IntegerMap<Resource> attackTokens = new IntegerMap<>();
    for (final Resource possible : resourcesAndAttackValues.keySet()) {
      final int amount = playerResourceCollection.getInt(possible);
      if (amount > 0) {
        attackTokens.put(possible, amount);
      }
    }
    if (attackTokens.isEmpty()) {
      return null;
    }
    final Map<Territory, Map<Unit, IntegerMap<Resource>>> kamikazeSuicideAttacks = new HashMap<>();
    for (final Entry<Resource, Integer> entry : attackTokens.entrySet()) {
      final Resource resource = entry.getKey();
      final int max = entry.getValue();
      final Map<Territory, IntegerMap<Unit>> selection =
          ui.selectKamikazeSuicideAttacks(possibleUnitsToAttack, resource, max);
      for (final Entry<Territory, IntegerMap<Unit>> selectionEntry : selection.entrySet()) {
        final Territory territory = selectionEntry.getKey();
        final Map<Unit, IntegerMap<Resource>> currentTerr =
            kamikazeSuicideAttacks.computeIfAbsent(territory, key -> new HashMap<>());
        for (final Entry<Unit, Integer> unitEntry : selectionEntry.getValue().entrySet()) {
          final Unit unit = unitEntry.getKey();
          final Integer amount = unitEntry.getValue();
          currentTerr.computeIfAbsent(unit, key -> new IntegerMap<>()).add(resource, amount);
        }
      }
    }
    return kamikazeSuicideAttacks;
  }

  @Override
  public Tuple<Territory, Set<Unit>> pickTerritoryAndUnits(
      final List<Territory> territoryChoices,
      final List<Unit> unitChoices,
      final int unitsPerPick) {
    if (territoryChoices == null || territoryChoices.isEmpty() || unitsPerPick < 1) {
      return Tuple.of(null, new HashSet<>());
    }
    return ui.pickTerritoryAndUnits(
        this.getGamePlayer(), territoryChoices, unitChoices, unitsPerPick);
  }

  public final void setFrame(final TripleAFrame frame) {
    ui = frame;
  }
}
