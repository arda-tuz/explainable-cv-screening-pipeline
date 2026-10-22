package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

/** A project the matching relied on: copy of a P# fact cited by a MET or PARTIAL verdict (section 11). */
public record ProjectHighlight(String summary, String evidence) {
  public ProjectHighlight {
    singleLine(summary, 200, "ProjectHighlight.summary");
    boundedText(evidence, 500, "ProjectHighlight.evidence");
  }

  @Override
  public String toString() {
    return "ProjectHighlight[]";
  }
}
