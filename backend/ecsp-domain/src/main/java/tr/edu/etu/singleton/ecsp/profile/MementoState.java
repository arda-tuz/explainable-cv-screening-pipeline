package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.Instant;
import tr.edu.etu.singleton.ecsp.history.RedactedSummary;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * Pattern: Memento (controlled persistence form of the wide interface) - PAT-04.
 * Produced and consumed only by CandidateProfileBuilder.MementoCodec (section 7); serialized by infrastructure.json.MementoStateJson.
 */
public sealed interface MementoState permits MementoState.Full, MementoState.Redacted {
  Stage before();

  ApplicationId applicationId();

  Instant createdAt();

  /** Before SKILL_EXTRACTION .. COMPLETED: the parts produced by the stages strictly before `before`. */
  record Full(
      Stage before,
      ApplicationId applicationId,
      Instant createdAt,
      AnonymizedCv cv,
      SkillSet skills /* nullable */,
      MatchResult match /* nullable */,
      Score score /* nullable */,
      Justification justification /* nullable */)
      implements MementoState {
    public Full {
      notNull(before, "MementoState.Full.before");
      check(
          before.compareTo(Stage.SKILL_EXTRACTION) >= 0,
          "MementoState.Full.before",
          "full snapshots start before SKILL_EXTRACTION");
      notNull(applicationId, "MementoState.Full.applicationId");
      notNull(createdAt, "MementoState.Full.createdAt");
      notNull(cv, "MementoState.Full.cv");
      presentIff(skills, before.compareTo(Stage.MATCHING) >= 0, "MementoState.Full.skills");
      presentIff(match, before.compareTo(Stage.SCORING) >= 0, "MementoState.Full.match");
      presentIff(score, before.compareTo(Stage.JUSTIFICATION) >= 0, "MementoState.Full.score");
      presentIff(justification, before == Stage.COMPLETED, "MementoState.Full.justification");
    }

    private static void presentIff(Object part, boolean expected, String where) {
      check(
          (part != null) == expected,
          where,
          expected ? "required for this stage label" : "must be absent for this stage label");
    }

    @Override
    public String toString() {
      return "MementoState.Full[" + applicationId.displayId() + ", before " + before + "]";
    }
  }

  /** Before PARSING and before ANONYMIZATION (FR-04.4): a summary only, never text; not restorable. */
  record Redacted(
      Stage before, ApplicationId applicationId, Instant createdAt, RedactedSummary summary)
      implements MementoState {
    public Redacted {
      notNull(before, "MementoState.Redacted.before");
      check(
          before == Stage.PARSING || before == Stage.ANONYMIZATION,
          "MementoState.Redacted.before",
          "redacted snapshots exist only before PARSING and ANONYMIZATION");
      notNull(applicationId, "MementoState.Redacted.applicationId");
      notNull(createdAt, "MementoState.Redacted.createdAt");
      notNull(summary, "MementoState.Redacted.summary");
      check(
          (before == Stage.PARSING) == summary.extractedNothing(),
          "MementoState.Redacted.summary",
          "before PARSING nothing is extracted; before ANONYMIZATION the summary describes the"
              + " extracted text");
    }
  }
}
