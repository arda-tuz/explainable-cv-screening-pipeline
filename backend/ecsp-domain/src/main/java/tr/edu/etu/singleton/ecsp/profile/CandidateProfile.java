package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;

/** Pattern: Builder (Product) - PAT-02. Immutable, complete; built only by CandidateProfileBuilder.build(). */
public record CandidateProfile(
    ApplicationId id,
    AnonymizedCv anonymizedCv,
    SkillSet skills,
    MatchResult match,
    Score score,
    Justification justification) {
  public CandidateProfile {
    notNull(id, "CandidateProfile.id");
    notNull(anonymizedCv, "CandidateProfile.anonymizedCv");
    notNull(skills, "CandidateProfile.skills");
    notNull(match, "CandidateProfile.match");
    notNull(score, "CandidateProfile.score");
    notNull(justification, "CandidateProfile.justification");
  }

  @Override
  public String toString() {
    return "CandidateProfile[" + id.displayId() + ", score=" + score.value() + "]";
  }
}
