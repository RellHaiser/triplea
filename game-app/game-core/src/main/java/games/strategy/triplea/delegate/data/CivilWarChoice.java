package games.strategy.triplea.delegate.data;

/** The land zone choices of civil wars (e.g. Global War 1936 rules 4.10, 15.1). */
public enum CivilWarChoice {
  /** Where the winner's controller places its free volunteers (the Blue Division). */
  VOLUNTEERS,
  /** Which fighter becomes the Condor Legion; none: not now. */
  CONDOR_LEGION,
  /** Where the Condor Legion goes in Spain. */
  CONDOR_LEGION_TRANSFER,
  /** Where in Home Country the Condor Legion is recalled to; none: not now. */
  CONDOR_LEGION_RECALL,
  /** Rule 14.3.1: the Capital of a nation that evolves to a Major Power. */
  CAPITAL
}
