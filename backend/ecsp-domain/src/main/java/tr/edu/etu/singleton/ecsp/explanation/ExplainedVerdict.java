package tr.edu.etu.singleton.ecsp.explanation;

import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;

/** A verdict with its requirement as the posting states it now; text and kind are null for a requirement removed after the run. */
public record ExplainedVerdict(
    RequirementVerdict verdict,
    String requirementText /* nullable */,
    RequirementKind kind /* nullable */) {
  public ExplainedVerdict {
    Invariants.notNull(verdict, "ExplainedVerdict.verdict");
    Invariants.check(
        (requirementText == null) == (kind == null),
        "ExplainedVerdict.kind",
        "text and kind come together");
  }

  @Override
  public String toString() {
    return "ExplainedVerdict[" + verdict.requirementId() + "]";
  }
}
