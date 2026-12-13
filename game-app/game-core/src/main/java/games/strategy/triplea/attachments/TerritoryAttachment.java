package games.strategy.triplea.attachments;

import static com.google.common.base.Preconditions.checkNotNull;

import com.google.common.annotations.VisibleForTesting;
import games.strategy.engine.data.Attachable;
import games.strategy.engine.data.DefaultAttachment;
import games.strategy.engine.data.GameData;
import games.strategy.engine.data.GameMap;
import games.strategy.engine.data.GamePlayer;
import games.strategy.engine.data.GameState;
import games.strategy.engine.data.MutableProperty;
import games.strategy.engine.data.Resource;
import games.strategy.engine.data.ResourceCollection;
import games.strategy.engine.data.Territory;
import games.strategy.engine.data.TerritoryEffect;
import games.strategy.engine.data.UnitType;
import games.strategy.engine.data.gameparser.GameParseException;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.formatter.MyFormatter;
import java.io.Serial;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.jetbrains.annotations.NonNls;
import org.triplea.java.collections.CollectionUtils;

/**
 * An attachment for instances of {@link Territory}.
 *
 * <p>Note: Empty collection fields default to null to minimize memory use and serialization size.
 */
public class TerritoryAttachment extends DefaultAttachment {
  @Serial private static final long serialVersionUID = 9102862080104655281L;

  private @NonNls @Nullable String capital = null;
  private boolean originalFactory = false;
  // "setProduction" will set both production and unitProduction.
  // While "setProductionOnly" sets only production.
  @Getter private int production = 0;
  @Getter private int victoryCity = 0;
  // the strategic bombing damage its city has taken in all (e.g. Global War 1936 rule 10.6.2, see
  // CityBombing), repairs not subtracted
  @Getter private int cityDamage = 0;
  private boolean isImpassable = false;
  private @Nullable GamePlayer originalOwner = null;
  private boolean convoyRoute = false;
  private @Nullable Set<Territory> convoyAttached = null;
  private @Nullable List<GamePlayer> changeUnitOwners = null;
  private @Nullable List<GamePlayer> captureUnitOnEnteringBy = null;
  private boolean navalBase = false;
  private boolean airBase = false;
  private boolean kamikazeZone = false;
  @Getter private int unitProduction = 0;
  private boolean blockadeZone = false;
  private @Nullable List<TerritoryEffect> territoryEffect = null;
  // Border terrain (e.g. Global War 1936 rule 1.7): territory effects met when entering this
  // territory from a given neighbour. Their movement rules apply on entering across that border;
  // their combat modifiers apply in the first battle round only, to the units that crossed it.
  private @Nullable Map<Territory, List<TerritoryEffect>> borderTerritoryEffect = null;
  // Border defenses: the borders that this territory's units of a type guard (see UnitAttachment
  // borderDefenseEffect and coastalDefense). A type not listed guards the whole territory.
  private @Nullable Map<UnitType, Set<Territory>> borderDefense = null;
  // Border defenses here guard the whole territory, whatever they face (Global War 1936 rule 1.10:
  // cities and Special Fortification Areas); no facing is chosen when they are placed.
  @Getter private boolean wholeZoneBorderDefense = false;
  // Railroads and rivers (e.g. Global War 1936 rules 1.6, 1.11, 13.2.8): the neighbours across a
  // border a railroad crosses, or that a river joins this territory to. Supply Paths travel along
  // them. broadGauge: this territory's railroads are broad gauge. Kept by name: territories that
  // refer to each other along a whole railway would nest too deep for serialization.
  private @Nullable Set<String> railroads = null;
  private @Nullable Set<String> rivers = null;
  @Getter private boolean broadGauge = false;
  // the region of the map this territory's Strategic Rail Movement counts against (e.g. Global War
  // 1936 rule 11.2); see StrategicRail
  @Getter private @Nullable String railRegion = null;
  // rule 5.5: a land zone of North or South America (MonroeDoctrine)
  @Getter private boolean americas = false;
  // rule 5.5: a sea zone within 3 sea zones of USA Home Country (MonroeDoctrine)
  @Getter private boolean monroeDoctrine = false;
  // Narrow crossings (e.g. Global War 1936 rule 1.9), one entry each: "Picardy:3:A22:A23", the
  // land territory across, the units that may cross a Player Turn and the sea zones the crossing
  // line touches. Passages: "Picardy:A22:A23", moving between those two sea zones passes the line
  // of the crossing towards Picardy. Kept by name. See NarrowCrossings.
  private @Nullable List<String> narrowCrossings = null;
  private @Nullable List<String> narrowCrossingPassages = null;
  private @Nullable List<String> whenCapturedByGoesTo = null;
  // rule 10.10.3: other players whose Capital is also here, moved to an ally's Capital (Great
  // Britain's to Sydney or Calcutta); see Capitals
  private @Nullable List<String> capitalsAlso = null;
  private @Nullable ResourceCollection resources = null;

  public TerritoryAttachment(
      final String name, final Attachable attachable, final GameData gameData) {
    super(name, attachable, gameData);
  }

  private void setCapitalsAlso(final String value) {
    if (capitalsAlso == null) {
      capitalsAlso = new ArrayList<>();
    }
    for (final String s : splitOnColon(value)) {
      capitalsAlso.add(s.intern());
    }
  }

  private void setCapitalsAlso(final List<String> value) {
    capitalsAlso = value;
  }

  public List<String> getCapitalsAlso() {
    return getListProperty(capitalsAlso);
  }

  private void resetCapitalsAlso() {
    capitalsAlso = null;
  }

  /** Whether this is {@code player}'s Capital: its capital, or one of capitalsAlso. */
  public boolean isCapitalOf(final GamePlayer player) {
    return player.getName().equals(capital) || getCapitalsAlso().contains(player.getName());
  }

  /**
   * Whether {@code player} holds its Capital {@code t}: it possesses it, or it moved its Capital to
   * {@code t} and an ally possesses it (e.g. Global War 1936 rule 10.10.3, Great Britain's Capital
   * in Sydney; PlayerAttachment capitalOriginally).
   */
  public static boolean holdsCapital(final GamePlayer player, final Territory t) {
    if (player.equals(t.getOwner())) {
      return true;
    }
    final PlayerAttachment pa = PlayerAttachment.get(player);
    return pa != null
        && pa.getCapitalOriginally() != null
        && !t.getName().equals(pa.getCapitalOriginally())
        && !t.getOwner().isNull()
        && player.isAllied(t.getOwner());
  }

  public static boolean doWeHaveEnoughCapitalsToProduce(
      final GamePlayer player, final GameMap gameMap) {
    final List<Territory> capitalsListOriginal =
        TerritoryAttachment.getAllCapitals(player, gameMap);
    final List<Territory> capitalsListOwned =
        TerritoryAttachment.getAllCurrentlyOwnedCapitals(player, gameMap);
    final PlayerAttachment pa = PlayerAttachment.get(player);

    if (pa == null) {
      return capitalsListOriginal.isEmpty() || !capitalsListOwned.isEmpty();
    }
    return pa.getRetainCapitalProduceNumber() <= capitalsListOwned.size();
  }

  public static Territory getFirstOwnedCapitalOrFirstUnownedCapitalOrThrow(
      final GamePlayer player, final GameMap gameMap) {
    return getFirstOwnedCapitalOrFirstUnownedCapital(player, gameMap)
        .orElseThrow(
            () ->
                new IllegalStateException(
                    String.format(
                        "Player %s has no owned capital or unowned capital as expected", player)));
  }

  /**
   * If we own one of our capitals, return the first one found, otherwise return the first capital
   * we find that we don't own. If a capital has no neighbor connections, it will be sent last.
   */
  public static Optional<Territory> getFirstOwnedCapitalOrFirstUnownedCapital(
      final GamePlayer player, final GameMap gameMap) {
    final List<Territory> capitals = new ArrayList<>();
    final List<Territory> noNeighborCapitals = new ArrayList<>();
    for (final Territory current : gameMap.getTerritories()) {
      final Optional<TerritoryAttachment> optionalTerritoryAttachment =
          TerritoryAttachment.get(current);
      if (optionalTerritoryAttachment.isPresent()) {
        if (optionalTerritoryAttachment.get().isCapitalOf(player)) {
          if (holdsCapital(player, current)) {
            if (!gameMap.getNeighbors(current).isEmpty()) {
              return Optional.of(current);
            }
            noNeighborCapitals.add(current);
          } else {
            capitals.add(current);
          }
        }
      }
    }
    if (!capitals.isEmpty()) {
      return Optional.of(CollectionUtils.getAny(capitals));
    }
    if (!noNeighborCapitals.isEmpty()) {
      return Optional.of(CollectionUtils.getAny(noNeighborCapitals));
    }
    return Optional.empty();
  }

  /** will return empty list if none controlled, never returns null. */
  public static List<Territory> getAllCapitals(final GamePlayer player, final GameMap gameMap) {
    final List<Territory> capitals = new ArrayList<>();
    for (final Territory current : gameMap.getTerritories()) {
      TerritoryAttachment.get(current)
          .filter(ta -> ta.isCapitalOf(player))
          .ifPresent(ta -> capitals.add(current));
    }
    if (!capitals.isEmpty()) {
      return capitals;
    }
    // Added check for optional players- no error thrown for them
    if (player.getOptional()) {
      return capitals;
    }
    throw new IllegalStateException("Capital not found for: " + player);
  }

  /** will return empty list if none controlled, never returns null. */
  public static List<Territory> getAllCurrentlyOwnedCapitals(
      final GamePlayer player, final GameMap gameMap) {
    final List<Territory> capitals = new ArrayList<>();
    for (final Territory current : gameMap.getTerritories()) {
      TerritoryAttachment.get(current)
          .filter(ta -> ta.isCapitalOf(player) && holdsCapital(player, current))
          .ifPresent(ta -> capitals.add(current));
    }
    return capitals;
  }

  /** Convenience method. */
  public static TerritoryAttachment getOrThrow(final @Nonnull Territory t) {
    return get(t, Constants.TERRITORY_ATTACHMENT_NAME)
        .orElseThrow(
            () ->
                new IllegalStateException(
                    String.format(
                        "No territory attachment for %s, but expected here", t.getName())));
  }

  /** Convenience method. */
  public static Optional<TerritoryAttachment> get(final Territory t) {
    return get(t, Constants.TERRITORY_ATTACHMENT_NAME);
  }

  static Optional<TerritoryAttachment> get(final Territory t, final String nameOfAttachment) {
    final TerritoryAttachment territoryAttachment =
        (TerritoryAttachment) t.getAttachment(nameOfAttachment);
    if (territoryAttachment == null && !t.isWater()) {
      throw new IllegalStateException(
          "No territory attachment for: "
              + t.getName()
              + "(non-water) with name: "
              + nameOfAttachment);
    }
    return java.util.Optional.ofNullable(territoryAttachment);
  }

  /**
   * Adds the specified territory attachment to the specified territory.
   *
   * @param territory The territory that will receive the territory attachment.
   * @param territoryAttachment The territory attachment.
   */
  public static void add(
      final @Nonnull Territory territory, final @Nonnull TerritoryAttachment territoryAttachment) {
    checkNotNull(territory);
    checkNotNull(territoryAttachment);

    territory.addAttachment(Constants.TERRITORY_ATTACHMENT_NAME, territoryAttachment);
  }

  /**
   * Removes any territory attachment from the specified territory.
   *
   * @param territory The territory from which the attachment will be removed.
   */
  public static void remove(final @Nonnull Territory territory) {
    checkNotNull(territory);

    territory.removeAttachment(Constants.TERRITORY_ATTACHMENT_NAME);
  }

  /** Convenience method since TerritoryAttachment.get could return null. */
  public static int getProduction(final Territory t) {
    return TerritoryAttachment.get(t).map(TerritoryAttachment::getProduction).orElse(0);
  }

  /** Convenience method since TerritoryAttachment.get could return null. */
  public static int getUnitProduction(final Territory t) {
    return TerritoryAttachment.get(t).map(TerritoryAttachment::getUnitProduction).orElse(0);
  }

  public static boolean hasNavalBase(final Territory t) {
    final Optional<TerritoryAttachment> optionalTerritoryAttachment = TerritoryAttachment.get(t);
    return optionalTerritoryAttachment.isPresent()
        && optionalTerritoryAttachment.get().getNavalBase();
  }

  public static boolean hasAirBase(final Territory t) {
    final Optional<TerritoryAttachment> optionalTerritoryAttachment = TerritoryAttachment.get(t);
    return optionalTerritoryAttachment.isPresent()
        && optionalTerritoryAttachment.get().getAirBase();
  }

  /**
   * Returns the collection of territories that make up the convoy route containing the specified
   * territory or returns an empty collection if the specified territory is not part of a convoy
   * route.
   */
  public static Collection<Territory> getWhatTerritoriesThisIsUsedInConvoysFor(
      final Territory territory, final GameState data) {
    final Optional<TerritoryAttachment> optionalTerritoryAttachment =
        TerritoryAttachment.get(territory);
    if (optionalTerritoryAttachment.isEmpty()
        || !optionalTerritoryAttachment.get().getConvoyRoute()) {
      return new HashSet<>();
    }

    final Collection<Territory> territories = new HashSet<>();
    // already checked above
    data.getMap().getTerritories().stream()
        .filter(current -> !current.equals(territory))
        .forEach(
            current -> {
              final Optional<TerritoryAttachment> optionalCurrentTerritoryAttachment =
                  TerritoryAttachment.get(current);
              if (optionalCurrentTerritoryAttachment.isEmpty()
                  || !optionalCurrentTerritoryAttachment.get().getConvoyRoute()) {
                return;
              }
              if (optionalCurrentTerritoryAttachment
                  .get()
                  .getConvoyAttached()
                  .contains(territory)) {
                territories.add(current);
              }
            });
    return territories;
  }

  public Optional<ResourceCollection> getResources() {
    return Optional.ofNullable(resources);
  }

  private void setResources(final String value) throws GameParseException {
    if (resources == null) {
      resources = new ResourceCollection(getData());
    }
    final String[] s = splitOnColon(value);
    final int amount = getInt(s[0]);
    if (s[1].equals(Constants.PUS)) {
      throw new GameParseException(
          "Please set PUs using production, not resource" + thisErrorMsg());
    }
    final Resource resource = getResourceOrThrowGameParseException(s[1]);
    resources.putResource(resource, amount);
  }

  private void setResources(final ResourceCollection value) {
    resources = value;
  }

  /**
   * Might return {@code null} if the attribute is {@code null}. Avoid usage; instead, see {@link
   * #getResources()}.
   *
   * @return Returns {@link #resources}.
   */
  private ResourceCollection getResourcesOrNull() {
    return resources;
  }

  private void resetResources() {
    resources = null;
  }

  public boolean getIsImpassable() {
    return isImpassable;
  }

  private void setIsImpassable(final String value) {
    setIsImpassable(getBool(value));
  }

  private void setIsImpassable(final boolean value) {
    isImpassable = value;
  }

  private void resetIsImpassable() {
    isImpassable = false;
  }

  public boolean isCapital() {
    return capital != null;
  }

  public Optional<String> getCapital() {
    return Optional.ofNullable(capital);
  }

  public void setCapital(final String value) throws GameParseException {
    getPlayerByName(value)
        .orElseThrow(
            () ->
                new GameParseException(
                    MessageFormat.format(
                        "TerritoryAttachment: Setting capital with value {0} not possible; No such player found",
                        value)));
    capital = value;
  }

  public String getCapitalOrThrow() {
    return getCapital()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    String.format("No expected capital found for TerritoryAttachment %s", this)));
  }

  /**
   * Might return {@code null} if the attribute is {@code null}. Avoid usage; instead, see {@link
   * #getCapital()}.
   *
   * @return Returns {@link #capital}.
   */
  private @Nullable @NonNls String getCapitalOrNull() {
    return capital;
  }

  private void resetCapital() {
    capital = null;
  }

  private void setVictoryCity(final int value) {
    victoryCity = value;
  }

  private void setCityDamage(final int value) {
    cityDamage = value;
  }

  public boolean getOriginalFactory() {
    return originalFactory;
  }

  private void setOriginalFactory(final String value) {
    setOriginalFactory(getBool(value));
  }

  private void setOriginalFactory(final boolean value) {
    originalFactory = value;
  }

  private void resetOriginalFactory() {
    originalFactory = false;
  }

  /**
   * Sets production and unitProduction (or just "production" in a map xml) of a territory to be
   * equal to the string value passed. This method is used when parsing game XML since it passes
   * string values.
   */
  private void setProduction(final String value) {
    production = getInt(value);
    // do NOT remove. unitProduction should always default to production
    unitProduction = production;
  }

  /**
   * Sets production and unitProduction (or just "production" in a map xml) of a territory to be
   * equal to the Integer value passed. This method is used when working with game history since it
   * passes Integer values.
   */
  private void setProduction(final Integer value) {
    production = value;
    // do NOT remove. unitProduction should always default to production
    unitProduction = production;
  }

  /**
   * Resets production and unitProduction (or just "production" in a map xml) of a territory to the
   * default value.
   */
  private void resetProduction() {
    production = 0;
    // do NOT remove. unitProduction should always default to production
    unitProduction = production;
  }

  /** Sets only production. */
  private void setProductionOnly(final String value) {
    production = getInt(value);
  }

  private void setUnitProduction(final int value) {
    unitProduction = value;
  }

  public Optional<GamePlayer> getOriginalOwner() {
    return Optional.ofNullable(originalOwner);
  }

  /**
   * Should not be set by a game xml during attachment parsing, but CAN be set by initialization
   * parsing.
   */
  private void setOriginalOwner(final @Nullable GamePlayer gamePlayer) {
    originalOwner = gamePlayer;
  }

  private void setOriginalOwner(final String player) throws GameParseException {
    originalOwner =
        getPlayerByName(player)
            .orElseThrow(
                () ->
                    new GameParseException(
                        MessageFormat.format(
                            "TerritoryAttachment: Setting originalOwner with value {0} not possible; No such player found",
                            player)));
  }

  /** Should only be used for @link{MutableProperty}. */
  private GamePlayer getOriginalOwnerOrNull() {
    return getOriginalOwner().orElse(null);
  }

  public GamePlayer getOriginalOwnerOrThrow() {
    return getOriginalOwner()
        .orElseThrow(
            () -> new IllegalStateException(String.format("Original owner expected for %s", this)));
  }

  private void resetOriginalOwner() {
    originalOwner = null;
  }

  public boolean getConvoyRoute() {
    return convoyRoute;
  }

  private void setConvoyRoute(final String value) {
    convoyRoute = getBool(value);
  }

  private void setConvoyRoute(final Boolean value) {
    convoyRoute = value;
  }

  private void resetConvoyRoute() {
    convoyRoute = false;
  }

  public List<GamePlayer> getChangeUnitOwners() {
    return getListProperty(changeUnitOwners);
  }

  private void setChangeUnitOwners(final String value) throws GameParseException {
    if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) {
      changeUnitOwners = null;
    } else {
      changeUnitOwners = parsePlayerList(value, changeUnitOwners);
    }
  }

  private void setChangeUnitOwners(final List<GamePlayer> value) {
    changeUnitOwners = value;
  }

  private void resetChangeUnitOwners() {
    changeUnitOwners = null;
  }

  public List<GamePlayer> getCaptureUnitOnEnteringBy() {
    return getListProperty(captureUnitOnEnteringBy);
  }

  private void setCaptureUnitOnEnteringBy(final String value) throws GameParseException {
    captureUnitOnEnteringBy = parsePlayerList(value, captureUnitOnEnteringBy);
  }

  private void setCaptureUnitOnEnteringBy(final List<GamePlayer> value) {
    captureUnitOnEnteringBy = value;
  }

  private void resetCaptureUnitOnEnteringBy() {
    captureUnitOnEnteringBy = null;
  }

  private List<String> getWhenCapturedByGoesTo() {
    return getListProperty(whenCapturedByGoesTo);
  }

  @VisibleForTesting
  void setWhenCapturedByGoesTo(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length != 2) {
      throw new GameParseException(
          "whenCapturedByGoesTo must have 2 player names separated by a colon" + thisErrorMsg());
    }
    for (final String name : s) {
      getPlayerByName(name)
          .orElseThrow(
              () ->
                  new GameParseException(
                      MessageFormat.format(
                          "TerritoryAttachment: Setting whenCapturedByGoesTo with value {0} not possible; No player found for {1}",
                          value, name)));
    }
    if (whenCapturedByGoesTo == null) {
      whenCapturedByGoesTo = new ArrayList<>();
    }
    whenCapturedByGoesTo.add(value.intern());
  }

  private void setWhenCapturedByGoesTo(final List<String> value) {
    whenCapturedByGoesTo = value;
  }

  private void resetWhenCapturedByGoesTo() {
    whenCapturedByGoesTo = null;
  }

  public Collection<CaptureOwnershipChange> getCaptureOwnershipChanges() {
    return getWhenCapturedByGoesTo().stream()
        .map(this::parseCaptureOwnershipChange)
        .collect(Collectors.toList());
  }

  private CaptureOwnershipChange parseCaptureOwnershipChange(
      final String encodedCaptureOwnershipChange) {
    final String[] tokens = splitOnColon(encodedCaptureOwnershipChange);
    assert tokens.length == 2;
    try {
      return new CaptureOwnershipChange(
          getPlayerByName(tokens[0])
              .orElseThrow(
                  () ->
                      new GameParseException(
                          MessageFormat.format(
                              "Invalid captureOwnershipChange with value {0} \n from-player: {1} unknown{2}",
                              encodedCaptureOwnershipChange, tokens[0], thisErrorMsg()))),
          getPlayerByName(tokens[1])
              .orElseThrow(
                  () ->
                      new GameParseException(
                          MessageFormat.format(
                              "Invalid captureOwnershipChange with value {0} \n to-player: {1} unknown{2}",
                              encodedCaptureOwnershipChange, tokens[1], thisErrorMsg()))));
    } catch (GameParseException gameParseException) {
      // @TODO: ownershipChanges should not be a list of strings that have to be parsed all the
      // time;
      // separate object needed in the future to ensure parsing is done only once
      throw new IllegalStateException(gameParseException);
    }
  }

  public List<TerritoryEffect> getTerritoryEffect() {
    return getListProperty(territoryEffect);
  }

  private void setTerritoryEffect(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    for (final String name : s) {
      final TerritoryEffect effect = getData().getTerritoryEffectList().get(name);
      if (effect != null) {
        if (territoryEffect == null) {
          territoryEffect = new ArrayList<>();
        }
        territoryEffect.add(effect);
      } else {
        throw new GameParseException("No TerritoryEffect named: " + name + thisErrorMsg());
      }
    }
  }

  private void setTerritoryEffect(final List<TerritoryEffect> value) {
    territoryEffect = value;
  }

  private void resetTerritoryEffect() {
    territoryEffect = null;
  }

  /** The border territory effects of each neighbour that has any (see the field comment). */
  public Map<Territory, List<TerritoryEffect>> getBorderTerritoryEffect() {
    return getMapProperty(borderTerritoryEffect);
  }

  /** The territory effects met when entering this territory from {@code from}. */
  public List<TerritoryEffect> getBorderTerritoryEffects(final Territory from) {
    return borderTerritoryEffect == null
        ? List.of()
        : borderTerritoryEffect.getOrDefault(from, List.of());
  }

  /** "Belgium:mountain:river": entering from Belgium crosses mountains and a river. */
  private void setBorderTerritoryEffect(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length < 2) {
      throw new GameParseException(
          "borderTerritoryEffect must name a territory and at least one TerritoryEffect"
              + thisErrorMsg());
    }
    final Territory from =
        getTerritory(s[0])
            .orElseThrow(
                () -> new GameParseException("No territory named: " + s[0] + thisErrorMsg()));
    final List<TerritoryEffect> effects = new ArrayList<>();
    for (int i = 1; i < s.length; i++) {
      final TerritoryEffect effect = getData().getTerritoryEffectList().get(s[i]);
      if (effect == null) {
        throw new GameParseException("No TerritoryEffect named: " + s[i] + thisErrorMsg());
      }
      effects.add(effect);
    }
    if (borderTerritoryEffect == null) {
      borderTerritoryEffect = new HashMap<>();
    }
    borderTerritoryEffect.computeIfAbsent(from, k -> new ArrayList<>()).addAll(effects);
  }

  private void setBorderTerritoryEffect(final Map<Territory, List<TerritoryEffect>> value) {
    borderTerritoryEffect = value;
  }

  private void resetBorderTerritoryEffect() {
    borderTerritoryEffect = null;
  }

  public Set<Territory> getRailroads() {
    return territories(railroads);
  }

  public Set<Territory> getRivers() {
    return territories(rivers);
  }

  private Set<Territory> territories(final @Nullable Set<String> names) {
    if (names == null) {
      return Set.of();
    }
    final Set<Territory> out = new LinkedHashSet<>();
    for (final String name : names) {
      out.add(getData().getMap().getTerritoryOrThrow(name));
    }
    return out;
  }

  private static @Nullable Set<String> names(final @Nullable Set<Territory> value) {
    if (value == null || value.isEmpty()) {
      return null;
    }
    final Set<String> out = new LinkedHashSet<>();
    value.forEach(t -> out.add(t.getName()));
    return out;
  }

  /** "Picardy:Paris": neighbours, joined to this territory by a railroad or a river. */
  private @Nullable Set<String> parseNeighbours(final String option, final String value)
      throws GameParseException {
    final Set<String> out = new LinkedHashSet<>();
    for (final String name : splitOnColon(value)) {
      final Territory t =
          getTerritory(name)
              .orElseThrow(
                  () -> new GameParseException("No territory named: " + name + thisErrorMsg()));
      final Territory self = (Territory) getAttachedTo();
      if (self != null && !getData().getMap().getNeighbors(self).contains(t)) {
        throw new GameParseException(option + ": " + name + " is not a neighbour" + thisErrorMsg());
      }
      out.add(t.getName());
    }
    return out.isEmpty() ? null : out;
  }

  private void setRailroads(final String value) throws GameParseException {
    railroads = parseNeighbours("railroads", value);
  }

  private void setRailroads(final Set<Territory> value) {
    railroads = names(value);
  }

  private void setRivers(final String value) throws GameParseException {
    rivers = parseNeighbours("rivers", value);
  }

  private void setRivers(final Set<Territory> value) {
    rivers = names(value);
  }

  @VisibleForTesting
  public TerritoryAttachment setRailroadsForTesting(final Set<Territory> value) {
    setRailroads(value);
    return this;
  }

  @VisibleForTesting
  public TerritoryAttachment setRiversForTesting(final Set<Territory> value) {
    setRivers(value);
    return this;
  }

  private void setBroadGauge(final boolean value) {
    broadGauge = value;
  }

  public List<String> getNarrowCrossings() {
    return narrowCrossings == null ? List.of() : narrowCrossings;
  }

  public List<String> getNarrowCrossingPassages() {
    return narrowCrossingPassages == null ? List.of() : narrowCrossingPassages;
  }

  /** "Picardy:3:A22:A23": adds a narrow crossing; may be given once per crossing. */
  private void addNarrowCrossing(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length < 3) {
      throw new GameParseException(
          "narrowCrossing needs a land territory, a capacity and a sea zone" + thisErrorMsg());
    }
    landTerritory(s[0]);
    if (getInt(s[1]) < 1) {
      throw new GameParseException("narrowCrossing capacity must be 1 or more" + thisErrorMsg());
    }
    for (int i = 2; i < s.length; i++) {
      seaZone(s[i]);
    }
    if (narrowCrossings == null) {
      narrowCrossings = new ArrayList<>();
    }
    narrowCrossings.add(value.intern());
  }

  /** "Picardy:A22:A23": adds a passage of the narrow crossing towards Picardy. */
  private void addNarrowCrossingPassage(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length != 3) {
      throw new GameParseException(
          "narrowCrossingPassage needs a land territory and two sea zones" + thisErrorMsg());
    }
    landTerritory(s[0]);
    final Territory a = seaZone(s[1]);
    final Territory b = seaZone(s[2]);
    if (!getData().getMap().getNeighbors(a).contains(b)) {
      throw new GameParseException(
          "narrowCrossingPassage: " + a + " and " + b + " are not neighbours" + thisErrorMsg());
    }
    if (narrowCrossingPassages == null) {
      narrowCrossingPassages = new ArrayList<>();
    }
    narrowCrossingPassages.add(value.intern());
  }

  private Territory landTerritory(final String name) throws GameParseException {
    final Territory t =
        getTerritory(name)
            .orElseThrow(
                () -> new GameParseException("No territory named: " + name + thisErrorMsg()));
    if (t.isWater()) {
      throw new GameParseException(name + " is not a land territory" + thisErrorMsg());
    }
    return t;
  }

  private Territory seaZone(final String name) throws GameParseException {
    final Territory t =
        getTerritory(name)
            .orElseThrow(
                () -> new GameParseException("No territory named: " + name + thisErrorMsg()));
    if (!t.isWater()) {
      throw new GameParseException(name + " is not a sea zone" + thisErrorMsg());
    }
    return t;
  }

  @VisibleForTesting
  public TerritoryAttachment addNarrowCrossingForTesting(final String value)
      throws GameParseException {
    addNarrowCrossing(value);
    return this;
  }

  @VisibleForTesting
  public TerritoryAttachment addNarrowCrossingPassageForTesting(final String value)
      throws GameParseException {
    addNarrowCrossingPassage(value);
    return this;
  }

  private void setAmericas(final Boolean value) {
    americas = value;
  }

  private void setMonroeDoctrine(final Boolean value) {
    monroeDoctrine = value;
  }

  @VisibleForTesting
  public void setRailRegion(final @Nullable String value) {
    railRegion = value;
  }

  private void setBroadGauge(final String value) {
    broadGauge = getBool(value);
  }

  private void setWholeZoneBorderDefense(final boolean value) {
    wholeZoneBorderDefense = value;
  }

  private void setWholeZoneBorderDefense(final String value) {
    wholeZoneBorderDefense = getBool(value);
  }

  @VisibleForTesting
  public TerritoryAttachment setWholeZoneBorderDefenseForTesting(final boolean value) {
    wholeZoneBorderDefense = value;
    return this;
  }

  private void resetWholeZoneBorderDefense() {
    wholeZoneBorderDefense = false;
  }

  public Map<UnitType, Set<Territory>> getBorderDefense() {
    return getMapProperty(borderDefense);
  }

  /** The borders this territory's units of {@code type} guard; empty for the whole territory. */
  public Optional<Set<Territory>> getGuardedBorders(final UnitType type) {
    return borderDefense == null ? Optional.empty() : Optional.ofNullable(borderDefense.get(type));
  }

  /** "fortification:Bavaria:Baden": fortifications here guard the borders towards those two. */
  private void setBorderDefense(final String value) throws GameParseException {
    final String[] s = splitOnColon(value);
    if (s.length < 2) {
      throw new GameParseException(
          "borderDefense must name a unit type and at least one territory" + thisErrorMsg());
    }
    final UnitType type = getUnitTypeOrThrow(s[0]);
    final Set<Territory> borders = new HashSet<>();
    for (int i = 1; i < s.length; i++) {
      final String name = s[i];
      borders.add(
          getTerritory(name)
              .orElseThrow(
                  () -> new GameParseException("No territory named: " + name + thisErrorMsg())));
    }
    if (borderDefense == null) {
      borderDefense = new HashMap<>();
    }
    borderDefense.computeIfAbsent(type, k -> new HashSet<>()).addAll(borders);
  }

  private void setBorderDefense(final Map<UnitType, Set<Territory>> value) {
    borderDefense = value;
  }

  private void resetBorderDefense() {
    borderDefense = null;
  }

  public Set<Territory> getConvoyAttached() {
    return getSetProperty(convoyAttached);
  }

  private void setConvoyAttached(final String value) throws GameParseException {
    if (value.isEmpty()) {
      return;
    }
    for (final String subString : splitOnColon(value)) {
      final Territory territory =
          getTerritory(subString)
              .orElseThrow(
                  () ->
                      new GameParseException(
                          MessageFormat.format(
                              "TerritoryAttachment: No territory found for {0}; Setting convoyAttached not possible with value {1}",
                              subString, value)));
      if (convoyAttached == null) {
        convoyAttached = new HashSet<>();
      }
      convoyAttached.add(territory);
    }
  }

  private void setConvoyAttached(final Set<Territory> value) {
    convoyAttached = value;
  }

  private void resetConvoyAttached() {
    convoyAttached = null;
  }

  public boolean getNavalBase() {
    return navalBase;
  }

  private void setNavalBase(final String value) {
    navalBase = getBool(value);
  }

  private void setNavalBase(final Boolean value) {
    navalBase = value;
  }

  private void resetNavalBase() {
    navalBase = false;
  }

  public boolean getAirBase() {
    return airBase;
  }

  private void setAirBase(final String value) {
    airBase = getBool(value);
  }

  private void setAirBase(final Boolean value) {
    airBase = value;
  }

  private void resetAirBase() {
    airBase = false;
  }

  public boolean getKamikazeZone() {
    return kamikazeZone;
  }

  private void setKamikazeZone(final String value) {
    kamikazeZone = getBool(value);
  }

  private void setKamikazeZone(final Boolean value) {
    kamikazeZone = value;
  }

  private void resetKamikazeZone() {
    kamikazeZone = false;
  }

  public boolean getBlockadeZone() {
    return blockadeZone;
  }

  private void setBlockadeZone(final String value) {
    blockadeZone = getBool(value);
  }

  private void setBlockadeZone(final Boolean value) {
    blockadeZone = value;
  }

  private void resetBlockadeZone() {
    blockadeZone = false;
  }

  /**
   * Returns a string suitable for display describing the territory to which this attachment is
   * attached.
   */
  public String toStringForInfo(final boolean useHtml, final boolean includeAttachedToName) {
    final StringBuilder sb = new StringBuilder();
    final String br = (useHtml ? "<br>" : ", ");
    final Territory t = (Territory) this.getAttachedTo();
    if (t == null) {
      return sb.toString();
    }
    if (includeAttachedToName) {
      sb.append(t.getName());
      sb.append(br);
      if (t.isWater()) {
        sb.append("Water Territory");
      } else {
        sb.append("Land Territory");
      }
      sb.append(br);
      final GamePlayer owner = t.getOwner();
      if (owner != null && !owner.isNull()) {
        sb.append("Current Owner: ").append(t.getOwner().getName());
        sb.append(br);
      }
      getOriginalOwner()
          .ifPresent(
              origOwner -> {
                sb.append("Original Owner: ").append(origOwner.getName());
                sb.append(br);
              });
    }
    if (isImpassable) {
      sb.append("Is Impassable");
      sb.append(br);
    }
    if (capital != null && capital.length() > 0) {
      sb.append("A Capital of ").append(capital);
      sb.append(br);
    }
    if (victoryCity != 0) {
      sb.append("Is a Victory location");
      sb.append(br);
    }
    if (kamikazeZone) {
      sb.append("Is Kamikaze Zone");
      sb.append(br);
    }
    if (blockadeZone) {
      sb.append("Is a Blockade Zone");
      sb.append(br);
    }
    if (navalBase) {
      sb.append("Is a Naval Base");
      sb.append(br);
    }
    if (airBase) {
      sb.append("Is an Air Base");
      sb.append(br);
    }
    if (convoyRoute) {
      if (!getConvoyAttached().isEmpty()) {
        sb.append("Needs: ").append(MyFormatter.defaultNamedToTextList(convoyAttached)).append(br);
      }
      final Collection<Territory> requiredBy =
          getWhatTerritoriesThisIsUsedInConvoysFor(t, getData());
      if (!requiredBy.isEmpty()) {
        sb.append("Required By: ")
            .append(MyFormatter.defaultNamedToTextList(requiredBy))
            .append(br);
      }
    }
    if (!getChangeUnitOwners().isEmpty()) {
      sb.append("Units May Change Ownership Here");
      sb.append(br);
    }
    if (!getCaptureUnitOnEnteringBy().isEmpty()) {
      sb.append("May Allow The Capture of Some Units");
      sb.append(br);
    }
    if (!getWhenCapturedByGoesTo().isEmpty()) {
      sb.append("Captured By -> Ownership Goes To");
      sb.append(br);
      for (final String value : whenCapturedByGoesTo) {
        final String[] s = splitOnColon(value);
        sb.append(s[0]).append(" -> ").append(s[1]);
        sb.append(br);
      }
    }
    sb.append(br);
    if (!t.isWater()
        && unitProduction > 0
        && Properties.getDamageFromBombingDoneToUnitsInsteadOfTerritories(
            getData().getProperties())) {
      sb.append("Base Unit Production: ");
      sb.append(unitProduction);
      sb.append(br);
    }
    if (production > 0 || (resources != null && resources.toString().length() > 0)) {
      sb.append("Production: ");
      sb.append(br);
      if (production > 0) {
        sb.append("&nbsp;&nbsp;&nbsp;&nbsp;").append(production).append(" PUs");
        sb.append(br);
      }
      if (resources != null) {
        if (useHtml) {
          sb.append("&nbsp;&nbsp;&nbsp;&nbsp;")
              .append(
                  resources.toStringForHtml().replaceAll("<br>", "<br>&nbsp;&nbsp;&nbsp;&nbsp;"));
        } else {
          sb.append(resources);
        }
        sb.append(br);
      }
    }
    if (!getTerritoryEffect().isEmpty()) {
      sb.append("Territory Effects: ");
      sb.append(br);
      sb.append(
          territoryEffect.stream()
              .map(TerritoryEffect::getName)
              .map(name -> "&nbsp;&nbsp;&nbsp;&nbsp;" + name + br)
              .collect(Collectors.joining()));
    }
    return sb.toString();
  }

  @Override
  public void validate(final GameState data) {}

  @Override
  public Optional<MutableProperty<?>> getPropertyOrEmpty(final @NonNls String propertyName) {
    return switch (propertyName) {
      case "capitalsAlso" ->
          Optional.of(
              MutableProperty.of(
                  this::setCapitalsAlso,
                  this::setCapitalsAlso,
                  this::getCapitalsAlso,
                  this::resetCapitalsAlso));
      case "capital" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setCapital, this::getCapitalOrNull, this::resetCapital));
      case "originalFactory" ->
          Optional.of(
              MutableProperty.of(
                  this::setOriginalFactory,
                  this::setOriginalFactory,
                  this::getOriginalFactory,
                  this::resetOriginalFactory));
      case "production" ->
          Optional.of(
              MutableProperty.of(
                  this::setProduction,
                  this::setProduction,
                  this::getProduction,
                  this::resetProduction));
      case "productionOnly" ->
          Optional.of(MutableProperty.ofWriteOnlyString(this::setProductionOnly));
      case "victoryCity" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt, this::setVictoryCity, this::getVictoryCity, () -> 0));
      case "cityDamage" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt, this::setCityDamage, this::getCityDamage, () -> 0));
      case "isImpassable" ->
          Optional.of(
              MutableProperty.of(
                  this::setIsImpassable,
                  this::setIsImpassable,
                  this::getIsImpassable,
                  this::resetIsImpassable));
      case "originalOwner" ->
          Optional.of(
              MutableProperty.of(
                  this::setOriginalOwner,
                  this::setOriginalOwner,
                  this::getOriginalOwnerOrNull,
                  this::resetOriginalOwner));
      case "convoyRoute" ->
          Optional.of(
              MutableProperty.of(
                  this::setConvoyRoute,
                  this::setConvoyRoute,
                  this::getConvoyRoute,
                  this::resetConvoyRoute));
      case "convoyAttached" ->
          Optional.of(
              MutableProperty.of(
                  this::setConvoyAttached,
                  this::setConvoyAttached,
                  this::getConvoyAttached,
                  this::resetConvoyAttached));
      case "changeUnitOwners" ->
          Optional.of(
              MutableProperty.of(
                  this::setChangeUnitOwners,
                  this::setChangeUnitOwners,
                  this::getChangeUnitOwners,
                  this::resetChangeUnitOwners));
      case "captureUnitOnEnteringBy" ->
          Optional.of(
              MutableProperty.of(
                  this::setCaptureUnitOnEnteringBy,
                  this::setCaptureUnitOnEnteringBy,
                  this::getCaptureUnitOnEnteringBy,
                  this::resetCaptureUnitOnEnteringBy));
      case "navalBase" ->
          Optional.of(
              MutableProperty.of(
                  this::setNavalBase,
                  this::setNavalBase,
                  this::getNavalBase,
                  this::resetNavalBase));
      case "airBase" ->
          Optional.of(
              MutableProperty.of(
                  this::setAirBase, this::setAirBase, this::getAirBase, this::resetAirBase));
      case "kamikazeZone" ->
          Optional.of(
              MutableProperty.of(
                  this::setKamikazeZone,
                  this::setKamikazeZone,
                  this::getKamikazeZone,
                  this::resetKamikazeZone));
      case "unitProduction" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getInt,
                  this::setUnitProduction,
                  this::getUnitProduction,
                  () -> 0));
      case "blockadeZone" ->
          Optional.of(
              MutableProperty.of(
                  this::setBlockadeZone,
                  this::setBlockadeZone,
                  this::getBlockadeZone,
                  this::resetBlockadeZone));
      case "wholeZoneBorderDefense" ->
          Optional.of(
              MutableProperty.of(
                  this::setWholeZoneBorderDefense,
                  this::setWholeZoneBorderDefense,
                  this::isWholeZoneBorderDefense,
                  this::resetWholeZoneBorderDefense));
      case "railroads" ->
          Optional.of(
              MutableProperty.of(
                  this::setRailroads,
                  this::setRailroads,
                  this::getRailroads,
                  () -> railroads = null));
      case "rivers" ->
          Optional.of(
              MutableProperty.of(
                  this::setRivers, this::setRivers, this::getRivers, () -> rivers = null));
      case "americas" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool, this::setAmericas, this::isAmericas, () -> false));
      case "monroeDoctrine" ->
          Optional.of(
              MutableProperty.ofMapper(
                  DefaultAttachment::getBool,
                  this::setMonroeDoctrine,
                  this::isMonroeDoctrine,
                  () -> false));
      case "railRegion" ->
          Optional.of(
              MutableProperty.ofString(
                  this::setRailRegion, this::getRailRegion, () -> railRegion = null));
      case "broadGauge" ->
          Optional.of(
              MutableProperty.of(
                  this::setBroadGauge,
                  this::setBroadGauge,
                  this::isBroadGauge,
                  () -> broadGauge = false));
      case "narrowCrossing" ->
          Optional.of(
              MutableProperty.<List<String>>of(
                  value -> narrowCrossings = value,
                  this::addNarrowCrossing,
                  this::getNarrowCrossings,
                  () -> narrowCrossings = null));
      case "narrowCrossingPassage" ->
          Optional.of(
              MutableProperty.<List<String>>of(
                  value -> narrowCrossingPassages = value,
                  this::addNarrowCrossingPassage,
                  this::getNarrowCrossingPassages,
                  () -> narrowCrossingPassages = null));
      case "borderDefense" ->
          Optional.of(
              MutableProperty.of(
                  this::setBorderDefense,
                  this::setBorderDefense,
                  this::getBorderDefense,
                  this::resetBorderDefense));
      case "borderTerritoryEffect" ->
          Optional.of(
              MutableProperty.of(
                  this::setBorderTerritoryEffect,
                  this::setBorderTerritoryEffect,
                  this::getBorderTerritoryEffect,
                  this::resetBorderTerritoryEffect));
      case "territoryEffect" ->
          Optional.of(
              MutableProperty.of(
                  this::setTerritoryEffect,
                  this::setTerritoryEffect,
                  this::getTerritoryEffect,
                  this::resetTerritoryEffect));
      case "whenCapturedByGoesTo" ->
          Optional.of(
              MutableProperty.of(
                  this::setWhenCapturedByGoesTo,
                  this::setWhenCapturedByGoesTo,
                  this::getWhenCapturedByGoesTo,
                  this::resetWhenCapturedByGoesTo));
      case "resources" ->
          Optional.of(
              MutableProperty.of(
                  this::setResources,
                  this::setResources,
                  this::getResourcesOrNull,
                  this::resetResources));
      default -> Optional.empty();
    };
  }

  /**
   * Specifies the player that will take ownership of a territory when it is captured by another
   * player.
   */
  @AllArgsConstructor(access = AccessLevel.PACKAGE)
  @EqualsAndHashCode
  @ToString
  public static final class CaptureOwnershipChange {
    public final GamePlayer capturingPlayer;
    public final GamePlayer receivingPlayer;
  }
}
