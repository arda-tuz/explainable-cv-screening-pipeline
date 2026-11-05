package tr.edu.etu.singleton.ecsp.scoring;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;

/**
 * Pattern: Strategy (parameter object) - PAT-03 (DEC-PAT-21). No model override: every LLM call uses the one
 * configured model claude-haiku-5-5 (DEC-LLM-MODEL), so a what-if can change the strategy and its parameters only.
 */
public record ScoringInput(MatchResult match, JobPosting posting, PrivacyScope privacy) {
  public ScoringInput {
    notNull(match, "ScoringInput.match");
    notNull(posting, "ScoringInput.posting");
    notNull(privacy, "ScoringInput.privacy"); // anonymization.PrivacyScope (section 9)
  }

  @Override
  public String toString() {
    return "ScoringInput[posting="
        + posting.id().value()
        + ", strategy="
        + posting.strategyConfig().strategyName()
        + "]";
  }
}
