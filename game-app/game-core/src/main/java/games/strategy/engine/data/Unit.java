package games.strategy.engine.data;

import static com.google.common.base.Preconditions.checkNotNull;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.collect.ImmutableList;
import games.strategy.triplea.Constants;
import games.strategy.triplea.Properties;
import games.strategy.triplea.attachments.TerritoryAttachment;
import games.strategy.triplea.attachments.UnitAttachment;
import games.strategy.triplea.delegate.Matches;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NonNls;
import org.triplea.java.collections.CollectionUtils;

/**
 * Extended unit for triplea games.
 *
 * <p>As with all game data components, changes made to this unit must be made through a Change
 * instance. Calling setters on this directly will not serialize the changes across the network.
 */
@Slf4j
@Getter
@EqualsAndHashCode(of = "id", callSuper = false)
public class Unit extends GameDataComponent implements DynamicallyModifiable {
  @AllArgsConstructor
  public enum PropertyName {
    TRANSPORTED_BY("transportedBy"),
    UNLOADED("unloaded"),
    LOADED_THIS_TURN("wasLoadedThisTurn"),
    UNLOADED_TO("unloadedTo"),
    UNLOADED_IN_COMBAT_PHASE("wasUnloadedInCombatPhase"),
    ALREADY_MOVED("alreadyMoved"),
    BONUS_MOVEMENT("bonusMovement"),
    SUBMERGED("submerged"),
    WAS_IN_COMBAT("wasInCombat"),
    LOADED_AFTER_COMBAT("wasLoadedAfterCombat"),
    UNLOADED_AMPHIBIOUS("wasAmphibious"),
    ORIGINATED_FROM("originatedFrom"),
    WAS_SCRAMBLED("wasScrambled"),
    MAX_SCRAMBLE_COUNT("maxScrambleCount"),
    WAS_IN_AIR_BATTLE("wasInAirBattle"),
    LAUNCHED("launched"),
    AIRBORNE("airborne"),
    CHARGED_FLAT_FUEL_COST("chargedFlatFuelCost"),
    BORDER_FACING("borderFacing"),
    PRODUCTION_LIMIT("productionLimit"),
    SEA_FACING("seaFacing"),
    REPAIR_SLOTS_USED("repairSlotsUsed"),
    LEND_LEASE_TO("lendLeaseTo"),
    LEND_LEASED("lendLeased"),
    LEND_LEASE_REPAIR("lendLeaseRepair"),
    LEND_LEASE_REPAIR_DELIVERED("lendLeaseRepairDelivered"),
    IN_PORT("inPort"),
    SHORE_BOMBARDED("shoreBombarded"),
    CREW_ASHORE("crewAshore"),
    SKELETON_CREW("skeletonCrew"),
    ESCORT("escort"),
    RAIDER("raider"),
    CONVOY_RAID("convoyRaid"),
    RAIDED_CONVOY("raidedConvoy"),
    PATROL("patrol"),
    CONTINUING("continuing"),
    MOVED_EARLIER("movedEarlier"),
    ;

    private final String value;

    public static Optional<PropertyName> parseFromString(final String stringPropertyValue) {
      return Arrays.stream(PropertyName.values())
          .filter(propertyName -> propertyName.value.equals(stringPropertyValue))
          .findAny();
    }

    @Override
    public String toString() {
      return value;
    }
  }

  private static final long serialVersionUID = -79061939642779999L;

  private static volatile Supplier<UUID> idSource = UUID::randomUUID;

  private GamePlayer owner;
  private final UUID id;
  @Setter private int hits = 0;
  private final UnitType type;

  // the transport that is currently transporting us
  private Unit transportedBy = null;
  // the units we have unloaded this turn
  @Getter private List<Unit> unloaded = List.of();
  // was this unit loaded this turn?
  private boolean wasLoadedThisTurn = false;
  // the territory this unit was unloaded to this turn
  @Getter private Territory unloadedTo = null;
  // was this unit unloaded in combat phase this turn?
  private boolean wasUnloadedInCombatPhase = false;
  // movement used this turn
  @Getter private BigDecimal alreadyMoved = BigDecimal.ZERO;
  // movement used this turn
  @Getter private int bonusMovement = 0;
  // amount of damage unit has sustained
  @Getter private int unitDamage = 0;
  // is this submarine submerged
  private boolean submerged = false;
  // original owner of this unit
  @Getter private GamePlayer originalOwner = null;
  // Was this unit in combat
  private boolean wasInCombat = false;
  private boolean wasLoadedAfterCombat = false;
  private boolean wasAmphibious = false;
  // the territory this unit started in (for use with scrambling)
  @Getter private Territory originatedFrom = null;
  private boolean wasScrambled = false;
  @Getter private int maxScrambleCount = -1;
  private boolean wasInAirBattle = false;
  private boolean disabled = false;
  // the number of airborne units launched by this unit this turn
  @Getter private int launched = 0;
  // was this unit airborne and launched this turn
  private boolean airborne = false;
  // was charged flat fuel cost already this turn
  private boolean chargedFlatFuelCost = false;
  // the border a border defense (fortification, coastal artillery) faces, chosen when placed;
  // null: see TerritoryAttachment borderDefense
  @Getter private @Nullable Territory borderFacing = null;
  // the most this unit may produce this turn (e.g. repaired this turn: what it produced at the
  // start
  // of the turn); -1: no limit
  @Getter private int productionLimit = -1;
  // the sea zones a naval facility (port, dockyard, shipyard, seaplane or submarine base) sits on,
  // one or two of those beside its territory; null or empty: every sea zone beside it
  private @Nullable List<Territory> seaFacing = null;
  // the repair slots this facility used this turn (rules like Global War 1936 13.2.5, where a
  // shipyard's slots are shared between repairs and production); set by ShipRepairs
  @Getter private int repairSlotsUsed = 0;
  // Lend-lease (e.g. Global War 1936 rules 8.7, 12.4; LendLease): the player this unit, waiting
  // in its owner's units to place, is sent to; null when it is not Lend-lease
  @Getter private @Nullable GamePlayer lendLeaseTo = null;
  // a base or upgrade its owner received by Lend-lease: placed only in the owner's Home Country,
  // without a factory
  private boolean lendLeased = false;
  // a facility whose full repair the player lendLeaseRepair sends by Lend-lease; once delivered,
  // it is repaired at the start of its owner's next turn
  @Getter private @Nullable GamePlayer lendLeaseRepair = null;
  private boolean lendLeaseRepairDelivered = false;
  // the facility this ship, or the ship carrying this unit, is in port at (InPort); null at sea
  @Getter private @Nullable Unit inPort = null;
  // the land zone this ship shore bombarded this turn (kept for InPort)
  @Getter private @Nullable Territory shoreBombarded = null;
  // the unit this ship's crew fights as during another player's turn (ShipCrews)
  @Getter private @Nullable Unit crewAshore = null;
  // this ship in port has a skeleton crew (ShipCrews): 0 no, 1 yes, 2 since the start of its
  // owner's turn
  @Getter private int skeletonCrew = 0;
  // this ship is designated as an escort (EscortsAndRaiders)
  @Getter private boolean escort = false;
  // this ship is designated as a raider (EscortsAndRaiders): 0 no, 1 and has not moved since, 2 yes
  @Getter private int raider = 0;
  // the names of the convoy lines this ship is to raid this turn (ConvoyRaids)
  private @Nullable List<String> convoyRaid = null;
  // this ship raided convoys on its owner's last turn (ConvoyRaids)
  @Getter private boolean raidedConvoy = false;
  // this aircraft is on Maritime Air Patrol (AirPatrol), 0 if not
  @Getter private int patrol = 0;
  // this unit is or was in a continuing force this turn (Screening), 0 if not
  @Getter private int continuing = 0;
  // this unit moved in an earlier sequence of moves this Player Turn (Blitzkrieg)
  @Getter private boolean movedEarlier = false;

  /**
   * Replaces where new units get their ids; null restores random ids. Ids decide the iteration
   * order of unit sets and maps, so a tool replaying a game reproducibly needs ids that repeat.
   */
  public static void setIdSource(final @Nullable Supplier<UUID> newIdSource) {
    idSource = newIdSource == null ? UUID::randomUUID : newIdSource;
  }

  /** Creates new Unit. Owner can be null. */
  public Unit(final UnitType type, @Nullable final GamePlayer owner, final GameData data) {
    super(data);
    this.type = checkNotNull(type);
    this.id = idSource.get();

    setOwner(owner);
  }

  public Unit(final UUID uuid, final UnitType type, final GamePlayer owner, final GameData data) {
    super(data);
    this.id = uuid;
    this.type = checkNotNull(type);
    setOwner(owner);
  }

  public UnitAttachment getUnitAttachment() {
    return type.getUnitAttachment();
  }

  public void setOwner(final @Nullable GamePlayer player) {
    owner = Optional.ofNullable(player).orElse(getData().getPlayerList().getNullPlayer());
  }

  public final boolean isOwnedBy(final GamePlayer player) {
    // Use getOwner() to allow test mocks to override that method.
    return getOwner().equals(player);
  }

  public boolean isEquivalent(final Unit unit) {
    return type != null
        && type.equals(unit.getType())
        && owner != null
        && owner.equals(unit.getOwner())
        && hits == unit.getHits();
  }

  public int getHowMuchCanThisUnitBeRepaired(final Territory t) {
    return Math.max(
        0, (getHowMuchDamageCanThisUnitTakeTotal(t) - getHowMuchMoreDamageCanThisUnitTake(t)));
  }

  /**
   * How much more damage can this unit take? Will return 0 if the unit cannot be damaged, or is at
   * max damage.
   */
  public int getHowMuchMoreDamageCanThisUnitTake(final Territory t) {
    if (!Matches.unitCanBeDamaged().test(this)) {
      return 0;
    }
    return Properties.getDamageFromBombingDoneToUnitsInsteadOfTerritories(getData().getProperties())
        ? Math.max(0, getHowMuchDamageCanThisUnitTakeTotal(t) - getUnitDamage())
        : Integer.MAX_VALUE;
  }

  /**
   * How much damage is the max this unit can take, accounting for territory, etc. Will return -1 if
   * the unit is of the type that cannot be damaged
   */
  public int getHowMuchDamageCanThisUnitTakeTotal(final Territory t) {
    if (!Matches.unitCanBeDamaged().test(this)) {
      return -1;
    }
    final UnitAttachment ua = getType().getUnitAttachment();
    final int territoryUnitProduction = TerritoryAttachment.getUnitProduction(t);
    if (Properties.getDamageFromBombingDoneToUnitsInsteadOfTerritories(getData().getProperties())) {
      if (ua.getMaxDamage() <= 0) {
        // factories may or may not have max damage set, so we must still determine here
        // assume that if maxDamage <= 0, then the max damage must be based on the territory value
        // can use "production" or "unitProduction"
        return territoryUnitProduction * 2;
      }

      if (Matches.unitCanProduceUnits().test(this)) {
        // can use "production" or "unitProduction"
        return (ua.getCanProduceXUnits() < 0)
            ? territoryUnitProduction * ua.getMaxDamage()
            : ua.getMaxDamage();
      }

      return ua.getMaxDamage();
    }

    return Integer.MAX_VALUE;
  }

  @Override
  public String toString() {
    // TODO: none of these should happen,... except that they did a couple times.
    if (type == null || owner == null || id == null || this.getData() == null) {
      final String text =
          "Unit.toString() -> Possible java de-serialization error: "
              + (type == null ? "Unit of UNKNOWN TYPE" : type.getName())
              + " owned by "
              + (owner == null ? "UNKNOWN OWNER" : owner.getName())
              + " with id: "
              + getId();
      UnitDeserializationErrorLazyMessage.printError(text);
      return text;
    }
    return type.getName() + " owned by " + owner.getName();
  }

  public String toStringNoOwner() {
    return type.getName();
  }

  /**
   * Until this error gets fixed, lets not scare the crap out of our users, as the problem doesn't
   * seem to be causing any serious issues. TODO: fix the root cause of this deserialization issue
   * (probably a circular dependency somewhere)
   */
  public static final class UnitDeserializationErrorLazyMessage {
    private static boolean shownError = false;

    private UnitDeserializationErrorLazyMessage() {}

    // false positive
    @SuppressWarnings("PMD.UnusedPrivateMethod")
    private static void printError(final String errorMessage) {
      if (!shownError) {
        shownError = true;
        log.error(errorMessage);
      }
    }
  }

  @Override
  public Optional<MutableProperty<?>> getPropertyOrEmpty(@NonNls String propertyName) {
    return switch (propertyName) {
      case "owner" -> Optional.of(MutableProperty.ofSimple(this::setOwner, this::getOwner));
      case "uid" -> Optional.of(MutableProperty.ofReadOnlySimple(this::getId));
      case "hits" -> Optional.of(MutableProperty.ofSimple(this::setHits, this::getHits));
      case "type" -> Optional.of(MutableProperty.ofReadOnlySimple(this::getType));
      case "unitDamage" ->
          Optional.of(MutableProperty.ofSimple(this::setUnitDamage, this::getUnitDamage));
      case Constants.ORIGINAL_OWNER ->
          Optional.of(MutableProperty.ofSimple(this::setOriginalOwner, this::getOriginalOwner));
      case "disabled" ->
          Optional.of(MutableProperty.ofSimple(this::setDisabled, this::getDisabled));
      default ->
          PropertyName.parseFromString(propertyName)
              .map(
                  unitPropertyName ->
                      switch (unitPropertyName) {
                        case TRANSPORTED_BY ->
                            MutableProperty.ofSimple(
                                this::setTransportedBy, this::getTransportedBy);
                        case UNLOADED ->
                            MutableProperty.ofSimple(this::setUnloaded, this::getUnloaded);
                        case LOADED_THIS_TURN ->
                            MutableProperty.ofSimple(
                                this::setWasLoadedThisTurn, this::getWasLoadedThisTurn);
                        case UNLOADED_TO ->
                            MutableProperty.ofSimple(this::setUnloadedTo, this::getUnloadedTo);
                        case UNLOADED_IN_COMBAT_PHASE ->
                            MutableProperty.ofSimple(
                                this::setWasUnloadedInCombatPhase,
                                this::getWasUnloadedInCombatPhase);
                        case ALREADY_MOVED ->
                            MutableProperty.ofSimple(this::setAlreadyMoved, this::getAlreadyMoved);
                        case BONUS_MOVEMENT ->
                            MutableProperty.ofSimple(
                                this::setBonusMovement, this::getBonusMovement);
                        case SUBMERGED ->
                            MutableProperty.ofSimple(this::setSubmerged, this::getSubmerged);
                        case WAS_IN_COMBAT ->
                            MutableProperty.ofSimple(this::setWasInCombat, this::getWasInCombat);
                        case LOADED_AFTER_COMBAT ->
                            MutableProperty.ofSimple(
                                this::setWasLoadedAfterCombat, this::getWasLoadedAfterCombat);
                        case UNLOADED_AMPHIBIOUS ->
                            MutableProperty.ofSimple(
                                this::setWasAmphibious, this::getWasAmphibious);
                        case ORIGINATED_FROM ->
                            MutableProperty.ofSimple(
                                this::setOriginatedFrom, this::getOriginatedFrom);
                        case WAS_SCRAMBLED ->
                            MutableProperty.ofSimple(this::setWasScrambled, this::getWasScrambled);
                        case MAX_SCRAMBLE_COUNT ->
                            MutableProperty.ofSimple(
                                this::setMaxScrambleCount, this::getMaxScrambleCount);
                        case WAS_IN_AIR_BATTLE ->
                            MutableProperty.ofSimple(
                                this::setWasInAirBattle, this::getWasInAirBattle);
                        case LAUNCHED ->
                            MutableProperty.ofSimple(this::setLaunched, this::getLaunched);
                        case AIRBORNE ->
                            MutableProperty.ofSimple(this::setAirborne, this::getAirborne);
                        case CHARGED_FLAT_FUEL_COST ->
                            MutableProperty.ofSimple(
                                this::setChargedFlatFuelCost, this::getChargedFlatFuelCost);
                        case BORDER_FACING ->
                            MutableProperty.ofSimple(this::setBorderFacing, this::getBorderFacing);
                        case PRODUCTION_LIMIT ->
                            MutableProperty.ofSimple(
                                this::setProductionLimit, this::getProductionLimit);
                        case SEA_FACING ->
                            MutableProperty.ofSimple(this::setSeaFacing, this::getSeaFacing);
                        case REPAIR_SLOTS_USED ->
                            MutableProperty.ofSimple(
                                this::setRepairSlotsUsed, this::getRepairSlotsUsed);
                        case LEND_LEASE_TO ->
                            MutableProperty.ofSimple(this::setLendLeaseTo, this::getLendLeaseTo);
                        case LEND_LEASED ->
                            MutableProperty.ofSimple(this::setLendLeased, this::isLendLeased);
                        case LEND_LEASE_REPAIR ->
                            MutableProperty.ofSimple(
                                this::setLendLeaseRepair, this::getLendLeaseRepair);
                        case LEND_LEASE_REPAIR_DELIVERED ->
                            MutableProperty.ofSimple(
                                this::setLendLeaseRepairDelivered,
                                this::isLendLeaseRepairDelivered);
                        case IN_PORT -> MutableProperty.ofSimple(this::setInPort, this::getInPort);
                        case SHORE_BOMBARDED ->
                            MutableProperty.ofSimple(
                                this::setShoreBombarded, this::getShoreBombarded);
                        case CREW_ASHORE ->
                            MutableProperty.ofSimple(this::setCrewAshore, this::getCrewAshore);
                        case SKELETON_CREW ->
                            MutableProperty.ofSimple(this::setSkeletonCrew, this::getSkeletonCrew);
                        case ESCORT -> MutableProperty.ofSimple(this::setEscort, this::isEscort);
                        case RAIDER -> MutableProperty.ofSimple(this::setRaider, this::getRaider);
                        case CONVOY_RAID ->
                            MutableProperty.ofSimple(this::setConvoyRaid, this::getConvoyRaid);
                        case RAIDED_CONVOY ->
                            MutableProperty.ofSimple(this::setRaidedConvoy, this::isRaidedConvoy);
                        case PATROL -> MutableProperty.ofSimple(this::setPatrol, this::getPatrol);
                        case CONTINUING ->
                            MutableProperty.ofSimple(this::setContinuing, this::getContinuing);
                        case MOVED_EARLIER ->
                            MutableProperty.ofSimple(this::setMovedEarlier, this::isMovedEarlier);
                      });
    };
  }

  public Optional<MutableProperty<?>> getProperty(PropertyName propertyName) {
    return getPropertyOrEmpty(propertyName.toString());
  }

  public void setUnitDamage(final int unitDamage) {
    this.unitDamage = unitDamage;
  }

  public boolean getSubmerged() {
    return submerged;
  }

  public void setSubmerged(final boolean submerged) {
    this.submerged = submerged;
  }

  private void setOriginalOwner(final GamePlayer originalOwner) {
    this.originalOwner = originalOwner;
  }

  public boolean getWasInCombat() {
    return wasInCombat;
  }

  private void setWasInCombat(final boolean value) {
    wasInCombat = value;
  }

  public boolean getWasScrambled() {
    return wasScrambled;
  }

  private void setWasScrambled(final boolean value) {
    wasScrambled = value;
  }

  private void setMaxScrambleCount(final int value) {
    maxScrambleCount = value;
  }

  private void setLaunched(final int value) {
    launched = value;
  }

  public boolean getAirborne() {
    return airborne;
  }

  private void setAirborne(final boolean value) {
    airborne = value;
  }

  public boolean getChargedFlatFuelCost() {
    return chargedFlatFuelCost;
  }

  private void setChargedFlatFuelCost(final boolean value) {
    chargedFlatFuelCost = value;
  }

  private void setBorderFacing(final @Nullable Territory value) {
    borderFacing = value;
  }

  /**
   * The sea zones this naval facility sits on (e.g. Global War 1936's ports, dockyards and
   * shipyards, each drawn on a land zone's border with one or two sea zones); empty when it serves
   * every sea zone beside its territory.
   */
  public List<Territory> getSeaFacing() {
    return seaFacing == null ? List.of() : seaFacing;
  }

  private void setSeaFacing(final @Nullable List<Territory> value) {
    seaFacing = value == null || value.isEmpty() ? null : List.copyOf(value);
  }

  private void setRepairSlotsUsed(final int value) {
    repairSlotsUsed = value;
  }

  private void setLendLeaseTo(final @Nullable GamePlayer value) {
    lendLeaseTo = value;
  }

  public boolean isLendLeased() {
    return lendLeased;
  }

  private void setLendLeased(final boolean value) {
    lendLeased = value;
  }

  private void setLendLeaseRepair(final @Nullable GamePlayer value) {
    lendLeaseRepair = value;
  }

  public boolean isLendLeaseRepairDelivered() {
    return lendLeaseRepairDelivered;
  }

  private void setLendLeaseRepairDelivered(final boolean value) {
    lendLeaseRepairDelivered = value;
  }

  private void setInPort(final @Nullable Unit value) {
    inPort = value;
  }

  private void setShoreBombarded(final @Nullable Territory value) {
    shoreBombarded = value;
  }

  private void setCrewAshore(final @Nullable Unit value) {
    crewAshore = value;
  }

  private void setSkeletonCrew(final int value) {
    skeletonCrew = value;
  }

  private void setEscort(final boolean value) {
    escort = value;
  }

  private void setRaider(final int value) {
    raider = value;
  }

  public List<String> getConvoyRaid() {
    return convoyRaid == null ? List.of() : convoyRaid;
  }

  private void setConvoyRaid(final @Nullable List<String> value) {
    convoyRaid = value == null || value.isEmpty() ? null : List.copyOf(value);
  }

  private void setRaidedConvoy(final boolean value) {
    raidedConvoy = value;
  }

  private void setPatrol(final int value) {
    patrol = value;
  }

  private void setContinuing(final int value) {
    continuing = value;
  }

  private void setMovedEarlier(final boolean value) {
    movedEarlier = value;
  }

  private void setProductionLimit(final int value) {
    productionLimit = value;
  }

  private void setWasInAirBattle(final boolean value) {
    wasInAirBattle = value;
  }

  public boolean getWasInAirBattle() {
    return wasInAirBattle;
  }

  public boolean getWasLoadedAfterCombat() {
    return wasLoadedAfterCombat;
  }

  private void setWasLoadedAfterCombat(final boolean value) {
    wasLoadedAfterCombat = value;
  }

  public boolean getWasAmphibious() {
    return wasAmphibious;
  }

  @VisibleForTesting
  public Unit setWasAmphibious(final boolean value) {
    wasAmphibious = value;
    return this;
  }

  public boolean getDisabled() {
    return disabled;
  }

  private void setDisabled(final boolean value) {
    disabled = value;
  }

  @VisibleForTesting
  public void setTransportedBy(final Unit transportedBy) {
    this.transportedBy = transportedBy;
  }

  /**
   * Try not to use this method if possible.
   *
   * @return Unmodifiable collection of units that this unit is transporting in the same territory
   *     it is located in
   * @deprecated This is a very slow method because it checks all territories on the map.
   */
  @Deprecated
  public List<Unit> getTransporting() {
    if (Matches.unitCanTransport().test(this) || Matches.unitIsCarrier().test(this)) {
      // we don't store the units we are transporting
      // rather we look at the transported by property of units
      for (final Territory t : getData().getMap()) {
        // find the territory this transport is in
        if (t.getUnitCollection().contains(this)) {
          return getTransporting(t);
        }
      }
    }
    return List.of();
  }

  /**
   * @return Unmodifiable collection of units in the territory that this unit is transporting
   */
  public List<Unit> getTransporting(final Territory territory) {
    return getTransporting(territory.getUnitCollection());
  }

  /**
   * @return Unmodifiable collection of a subset of the units that this unit is transporting
   */
  public List<Unit> getTransporting(final Collection<Unit> transportedUnitsPossible) {
    // we don't store the units we are transporting
    // rather we look at the transported by property of units
    return Collections.unmodifiableList(
        CollectionUtils.getMatches(transportedUnitsPossible, o -> equals(o.getTransportedBy())));
  }

  @VisibleForTesting
  public void setUnloaded(final List<Unit> unloaded) {
    if (unloaded == null || unloaded.isEmpty()) {
      this.unloaded = List.of();
    } else {
      this.unloaded = ImmutableList.copyOf(unloaded);
    }
  }

  public boolean getWasLoadedThisTurn() {
    return wasLoadedThisTurn;
  }

  private void setWasLoadedThisTurn(final boolean value) {
    wasLoadedThisTurn = value;
  }

  private void setUnloadedTo(final Territory unloadedTo) {
    this.unloadedTo = unloadedTo;
  }

  private void setOriginatedFrom(final Territory t) {
    originatedFrom = t;
  }

  public boolean getWasUnloadedInCombatPhase() {
    return wasUnloadedInCombatPhase;
  }

  private void setWasUnloadedInCombatPhase(final boolean value) {
    wasUnloadedInCombatPhase = value;
  }

  public void setAlreadyMoved(final BigDecimal alreadyMoved) {
    this.alreadyMoved = alreadyMoved;
  }

  private void setBonusMovement(final int bonusMovement) {
    this.bonusMovement = bonusMovement;
  }

  /** Does not account for any movement already made. Generally equal to UnitType movement */
  public int getMaxMovementAllowed() {
    return Math.max(0, bonusMovement + getType().getUnitAttachment().getMovement(getOwner()));
  }

  public BigDecimal getMovementLeft() {
    return new BigDecimal(getType().getUnitAttachment().getMovement(getOwner()))
        .add(new BigDecimal(bonusMovement))
        .subtract(alreadyMoved);
  }

  public boolean hasMovementLeft() {
    return getMovementLeft().compareTo(BigDecimal.ZERO) > 0;
  }

  public boolean isDamaged() {
    return unitDamage > 0 && hits > 0;
  }

  public boolean hasMoved() {
    return alreadyMoved.compareTo(BigDecimal.ZERO) > 0;
  }

  public int hitsUnitCanTakeHitWithoutBeingKilled() {
    return getUnitAttachment().getHitPoints() - 1 - hits;
  }

  public boolean canTakeHitWithoutBeingKilled() {
    return hitsUnitCanTakeHitWithoutBeingKilled() > 0;
  }

  /**
   * Avoid calling this method, it checks every territory on the map. To avoid deprecation we should
   * optimize this to halt on the first territory we have found with a transporting unit, or
   * otherwise optimize this to not check every territory.
   *
   * @deprecated Avoid calling this method, it calls {@link #getTransporting()} which is slow and
   *     needs optimization.
   */
  @Deprecated
  public boolean isTransporting() {
    return !getTransporting().isEmpty();
  }

  public boolean isTransporting(final Territory territory) {
    return !getTransporting(territory).isEmpty();
  }
}
