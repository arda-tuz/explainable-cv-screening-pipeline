package tr.edu.etu.singleton.ecsp.explanation;

import tr.edu.etu.singleton.ecsp.history.StageChange;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** One pipeline stage of the official run: its record, its before-snapshot, what it changed (FR-04.2). */
public record StageExplanation(
    Stage stage,
    int number,
    StageRecord record /* nullable: not run or gap */,
    boolean inherited,
    Integer inheritedFromRunNumber /* nullable */,
    SnapshotEntry snapshotBefore /* nullable */,
    StageChange change /* nullable */,
    ChangeDetails details /* nullable iff change is null */,
    String summary /* nullable iff change is null */) {
  public StageExplanation {
    Invariants.notNull(stage, "StageExplanation.stage");
    Invariants.check(
        stage.isPipelineStage() && number == stage.number(),
        "StageExplanation.number",
        "must be stage.number()");
    Invariants.check(
        inherited == (inheritedFromRunNumber != null),
        "StageExplanation.inheritedFromRunNumber",
        "present iff inherited");
    Invariants.check(
        (change == null) == (details == null) && (change == null) == (summary == null),
        "StageExplanation.change",
        "change, details and summary come together");
    if (change != null)
      Invariants.check(
          change.stage() == stage, "StageExplanation.change", "must describe this stage");
  }

  @Override
  public String toString() {
    return "StageExplanation["
        + stage
        + ", record="
        + (record != null)
        + ", change="
        + (change != null)
        + "]";
  }
}
