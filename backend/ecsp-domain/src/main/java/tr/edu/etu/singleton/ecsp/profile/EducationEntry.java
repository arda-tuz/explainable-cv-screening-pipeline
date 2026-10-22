package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

public record EducationEntry(DegreeLevel degreeLevel, String field, String evidence)
    implements CandidateFact {
  public EducationEntry {
    notNull(degreeLevel, "EducationEntry.degreeLevel");
    field =
        lineOrEmpty(
            notNull(field, "EducationEntry.field").strip(),
            80,
            "EducationEntry.field"); // never an institution name
    boundedText(evidence, 500, "EducationEntry.evidence");
  }

  @Override
  public String toString() {
    return "EducationEntry[" + degreeLevel + "]";
  }
}
