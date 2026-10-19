package tr.edu.etu.singleton.ecsp.kernel;

import java.util.List;

public enum Stage {
  PARSING,
  ANONYMIZATION,
  SKILL_EXTRACTION,
  MATCHING,
  SCORING,
  JUSTIFICATION,
  COMPLETED;

  private static final List<Stage> PIPELINE =
      List.of(PARSING, ANONYMIZATION, SKILL_EXTRACTION, MATCHING, SCORING, JUSTIFICATION);

  /** The six pipeline stages in fixed order (FR-02.1); COMPLETED excluded. */
  public static List<Stage> pipeline() {
    return PIPELINE;
  }

  /** 1..6 for the pipeline stages, 7 for COMPLETED (the label of the final snapshot). */
  public int number() {
    return ordinal() + 1;
  }

  public boolean isPipelineStage() {
    return this != COMPLETED;
  }

  /** Stages 1-2: local Java only, never an LLM call (FR-01.4, AD-3). */
  public boolean isLocal() {
    return this == PARSING || this == ANONYMIZATION;
  }

  /** JUSTIFICATION.next() == COMPLETED; COMPLETED.next() throws. */
  public Stage next() {
    if (this == COMPLETED)
      throw new IllegalStateException(Invariants.CODE + " Stage.next: COMPLETED has no successor");
    return values()[ordinal() + 1];
  }
}
