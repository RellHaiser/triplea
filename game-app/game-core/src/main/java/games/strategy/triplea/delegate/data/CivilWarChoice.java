package games.strategy.triplea.delegate.data;

/**
 * The land zone choices of civil wars and surrenders (e.g. Global War 1936 rules 4.10, 4.11, 15.1).
 */
public enum CivilWarChoice {
  /** Where the winner's controller places its free volunteers (the Blue Division). */
  VOLUNTEERS,
  /** Which fighter becomes the Condor Legion; none: not now. */
  CONDOR_LEGION,
  /** Where the Condor Legion goes in Spain. */
  CONDOR_LEGION_TRANSFER,
  /** Where in Home Country the Condor Legion is recalled to; none: not now. */
  CONDOR_LEGION_RECALL,
  /**
   * Rules 14.3.1, 4.11, 10.10.3: the Capital of a nation that evolves to a Major Power, or is
   * created, or has lost its Capital.
   */
  CAPITAL,
  /** Rule 10.10.3: whether a Capital moves back to its original location (offered first). */
  CAPITAL_BACK,
  /** Rule 4.11.2: whether the ships of a nation just created go in port. */
  PUPPET_FLEET,
  /** Rule 4.11.2: where a ship acquired from a nation that surrendered goes. */
  ACQUIRED_SHIP,
  /** Rule 4.11.2: where units leave a surrendered nation's land zone for. */
  EVACUATION,
  /** Rule 15.4: the zone of Japan's Surprise Attack; none: no Surprise Attack. */
  SURPRISE_ATTACK,
  /** Rule 15.4: the land zone of the amphibious assault after a Surprise Attack at sea; none. */
  SURPRISE_LANDING,
  /** Rule 15.1: where the DAK's units leaving the place units box go. */
  DAK,
  /** Rule 15.1: where in Home Country the DAK's units recalled go; none: no recall. */
  DAK_RECALL
}
