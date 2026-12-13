package games.strategy.triplea.delegate.data;

/** The unit choices of a corps sent abroad (e.g. Global War 1936 rule 15.1, the DAK). */
public enum DakChoice {
  /** The units on the board that join the corps when it is created; none: not now. */
  CREATE,
  /** The corps' units on the board recalled to the Home Country; none: not now. */
  RECALL
}
