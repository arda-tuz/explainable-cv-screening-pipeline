package tr.edu.etu.singleton.ecsp.fixture;

import java.time.Instant;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;
import tr.edu.etu.singleton.ecsp.profile.Justification;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** NC-07: must NOT compile, the wide memento is private to the Originator (2.7.4, PAT-04). */
final class PeekSnapshot {
  Object attempt(
      Stage before,
      ApplicationId id,
      Instant at,
      AnonymizedCv cv,
      SkillSet skills,
      MatchResult match,
      Score score,
      Justification justification) {
    Object s = new CandidateProfileBuilder.Snapshot(before, id, at, cv, skills, match, score, justification);
    return s;
  }
}
