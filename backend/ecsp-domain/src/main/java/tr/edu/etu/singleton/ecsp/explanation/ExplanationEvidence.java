package tr.edu.etu.singleton.ecsp.explanation;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Evidence tab (UC-04 steps 3-5): the official profile's facts plus requirement texts. */
public record ExplanationEvidence(
    SkillSet skills, MatchResult match, List<ExplainedVerdict> verdicts) {
  public ExplanationEvidence {
    Invariants.notNull(skills, "ExplanationEvidence.skills");
    Invariants.notNull(match, "ExplanationEvidence.match");
    verdicts = List.copyOf(verdicts);
  }

  @Override
  public String toString() {
    return "ExplanationEvidence[verdicts=" + verdicts.size() + "]";
  }
}
