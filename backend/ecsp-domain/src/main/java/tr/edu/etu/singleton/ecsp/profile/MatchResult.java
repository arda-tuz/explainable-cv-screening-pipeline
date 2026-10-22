package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.posting.Requirements;

public record MatchResult(
    List<RequirementVerdict> verdicts,
    double relevantYears,
    List<ProjectHighlight> relevantProjects,
    String experienceSummary,
    List<String> relevantExperienceIds) {

  public static final double MAX_RELEVANT_YEARS = 60.0;
  private static final Pattern EXPERIENCE_ID = Pattern.compile("E[1-9][0-9]{0,2}");

  public MatchResult {
    verdicts = listCopy(verdicts, JobPosting.MAX_REQUIREMENTS, "MatchResult.verdicts");
    for (int i = 1; i < verdicts.size(); i++)
      check(
          Requirements.number(verdicts.get(i - 1).requirementId())
              < Requirements.number(verdicts.get(i).requirementId()),
          "MatchResult.verdicts",
          "must be ordered by requirement number without duplicates");
    inRange(relevantYears, 0.0, MAX_RELEVANT_YEARS, "MatchResult.relevantYears");
    check(
        Decimals.hasAtMostOneDecimal(relevantYears),
        "MatchResult.relevantYears",
        "must have at most one decimal");
    relevantProjects =
        listCopy(relevantProjects, SkillSet.MAX_PROJECTS, "MatchResult.relevantProjects");
    experienceSummary =
        lineOrEmpty(
            notNull(experienceSummary, "MatchResult.experienceSummary"),
            300,
            "MatchResult.experienceSummary");
    relevantExperienceIds =
        listCopy(
            relevantExperienceIds, SkillSet.MAX_EXPERIENCE, "MatchResult.relevantExperienceIds");
    for (int i = 0; i < relevantExperienceIds.size(); i++) {
      matches(relevantExperienceIds.get(i), EXPERIENCE_ID, "MatchResult.relevantExperienceIds[]");
      if (i > 0)
        check(
            Integer.parseInt(relevantExperienceIds.get(i - 1).substring(1))
                < Integer.parseInt(relevantExperienceIds.get(i).substring(1)),
            "MatchResult.relevantExperienceIds",
            "must be ascending without duplicates");
    }
  }

  /**
   * The one template of experienceSummary (never LLM text), e.g. "3.0 years of relevant experience
   * from 1 entry", "4.5 years of relevant experience from 3 entries (internships counted at 50 %)",
   * "No relevant experience found".
   */
  public static String summarizeExperience(
      double relevantYears, int entryCount, int internshipCount) {
    if (entryCount == 0) return "No relevant experience found";
    String s =
        String.format(
            Locale.ROOT,
            "%.1f years of relevant experience from %d %s",
            relevantYears,
            entryCount,
            entryCount == 1 ? "entry" : "entries");
    return internshipCount > 0 ? s + " (internships counted at 50 %)" : s;
  }

  /**
   * 12.3, F-2 / F-3 (req/pref): mean credit over the given requirements; 0.0 for an empty list
   * (callers handle "no preferred").
   */
  public double averageCredit(List<Requirement> requirements) {
    if (requirements.isEmpty()) return 0.0;
    return requirements.stream().mapToDouble(r -> verdictOf(r).credit()).sum()
        / requirements.size();
  }

  /** Requirements of the list whose verdict is NOT_MET, in list order (Must-Have-First knock-out). */
  public List<Requirement> notMet(List<Requirement> requirements) {
    return requirements.stream().filter(r -> verdictOf(r).verdict() == Verdict.NOT_MET).toList();
  }

  public Optional<RequirementVerdict> verdictFor(String requirementId) {
    return verdicts.stream().filter(v -> v.requirementId().equals(requirementId)).findFirst();
  }

  public List<String> metIds() {
    return idsWith(Verdict.MET);
  }

  public List<String> partialIds() {
    return idsWith(Verdict.PARTIAL);
  }

  public List<String> notMetIds() {
    return idsWith(Verdict.NOT_MET);
  }

  public int metCount() {
    return metIds().size();
  }

  public int downgradedCount() {
    return (int) verdicts.stream().filter(RequirementVerdict::downgraded).count();
  }

  /** A missing verdict is a bug: RequirementCoverageVerifier guarantees exactly one verdict per requirement. */
  private RequirementVerdict verdictOf(Requirement r) {
    return verdictFor(r.id())
        .orElseThrow(
            () ->
                new IllegalStateException(
                    Invariants.CODE + " MatchResult.verdicts: no verdict for " + r.id()));
  }

  private List<String> idsWith(Verdict v) {
    return verdicts.stream()
        .filter(x -> x.verdict() == v)
        .map(RequirementVerdict::requirementId)
        .toList();
  }

  @Override
  public String toString() {
    return "MatchResult[verdicts="
        + verdicts.size()
        + ", met="
        + metCount()
        + ", relevantYears="
        + relevantYears
        + "]";
  }
}
