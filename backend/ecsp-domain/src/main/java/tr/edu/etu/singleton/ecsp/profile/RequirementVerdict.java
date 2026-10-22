package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.posting.Requirement;

public record RequirementVerdict(
    String requirementId,
    Verdict verdict,
    double strength,
    String reason,
    String evidence /* nullable */,
    List<String> evidenceRefs,
    boolean downgraded) {

  public static final String DOWNGRADE_SUFFIX =
      " (no verifiable evidence)"; // 25 chars (evidence gating, 11.9.4 M-6)
  public static final int MAX_REASON = 300;

  public RequirementVerdict {
    matches(requirementId, Requirement.ID, "RequirementVerdict.requirementId");
    notNull(verdict, "RequirementVerdict.verdict");
    inRange(strength, 0.0, 1.0, "RequirementVerdict.strength");
    singleLine(reason, MAX_REASON, "RequirementVerdict.reason");
    if (evidence != null) boundedText(evidence, 500, "RequirementVerdict.evidence");
    evidenceRefs = listCopy(evidenceRefs, 20, "RequirementVerdict.evidenceRefs");
    evidenceRefs.forEach(r -> matches(r, SkillSet.FACT_ID, "RequirementVerdict.evidenceRefs[]"));
    check(
        evidenceRefs.stream().distinct().count() == evidenceRefs.size(),
        "RequirementVerdict.evidenceRefs",
        "must be distinct");
    check(
        (evidence == null) == evidenceRefs.isEmpty(),
        "RequirementVerdict.evidence",
        "the quote of the first reference, present iff there is a reference");
    if (verdict != Verdict.NOT_MET) { // evidence gating as a domain fact (11.9.4 M-6)
      check(
          !evidenceRefs.isEmpty(),
          "RequirementVerdict.evidenceRefs",
          "MET and PARTIAL need a resolvable fact reference");
      notNull(evidence, "RequirementVerdict.evidence");
    }
    if (downgraded) {
      check(
          verdict == Verdict.NOT_MET,
          "RequirementVerdict.downgraded",
          "only NOT_MET verdicts are downgraded");
      check(
          strength == 0.0 && evidenceRefs.isEmpty() && evidence == null,
          "RequirementVerdict.downgraded",
          "a downgraded verdict has strength 0, no references and no evidence");
      check(
          reason.endsWith(DOWNGRADE_SUFFIX),
          "RequirementVerdict.reason",
          "a downgraded reason ends with DOWNGRADE_SUFFIX");
    }
  }

  /**
   * Evidence gating (11.9.4 M-6), used by RequirementMatchingOutput.downgradeUnsupported (section
   * 11) for a MET or PARTIAL answer none of whose references resolves: NOT_MET, strength 0, no
   * refs, no evidence, reason = the answer's reason (CR/LF -> space, stripped, cut to MAX_REASON -
   * 25 UTF-16 chars, never inside a surrogate pair) + DOWNGRADE_SUFFIX.
   */
  public static RequirementVerdict downgradedFrom(String requirementId, String answerReason) {
    String r =
        notNull(answerReason, "RequirementVerdict.reason")
            .replace('\r', ' ')
            .replace('\n', ' ')
            .strip();
    int max = MAX_REASON - DOWNGRADE_SUFFIX.length();
    if (r.length() > max)
      r = r.substring(0, Character.isHighSurrogate(r.charAt(max - 1)) ? max - 1 : max);
    return new RequirementVerdict(
        requirementId, Verdict.NOT_MET, 0.0, r + DOWNGRADE_SUFFIX, null, List.of(), true);
  }

  public double credit() {
    return verdict.credit();
  }

  @Override
  public String toString() {
    return "RequirementVerdict["
        + requirementId
        + ", "
        + verdict
        + ", downgraded="
        + downgraded
        + "]";
  }
}
