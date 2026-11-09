package tr.edu.etu.singleton.ecsp.application.job;

import java.util.Set;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;

/**
 * 13.10: does the official match still cover the posting? A requirement added after the match has no verdict, and
 * MatchResult.averageCredit / notMet (5.5.5 verdictOf) would throw ERR-INVARIANT in every strategy. A removed requirement
 * is harmless (the strategies iterate the CURRENT posting's requirements). Shared by ApplicationScreener.beginRescore and
 * the Facade's what-if load. Not a pattern participant.
 */
public final class MatchCoverage {
  public static final String ERROR = "ERR-REQUIREMENTS-CHANGED";

  private MatchCoverage() {}

  public static boolean missesRequirement(CandidateProfile official, JobPosting posting) {
    Set<String> verdictIds =
        official.match().verdicts().stream()
            .map(RequirementVerdict::requirementId)
            .collect(Collectors.toSet());
    return !verdictIds.containsAll(posting.requirementIds());
  }
}
