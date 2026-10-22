package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.YearMonth;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public record SkillSet(
    List<Skill> skills,
    List<ExperienceEntry> experience,
    int droppedForMissingEvidence,
    List<EducationEntry> education,
    List<ProjectEntry> projects,
    YearMonth referenceMonth) {

  public static final int MAX_SKILLS = 40,
      MAX_EXPERIENCE = 12,
      MAX_EDUCATION = 6,
      MAX_PROJECTS = 10; // list caps of stage 3 (11.8)
  public static final Pattern FACT_ID = Pattern.compile("[SEDP][1-9][0-9]{0,2}");

  public SkillSet {
    skills = listCopy(skills, MAX_SKILLS, "SkillSet.skills");
    experience = listCopy(experience, MAX_EXPERIENCE, "SkillSet.experience");
    atLeast(droppedForMissingEvidence, 0, "SkillSet.droppedForMissingEvidence");
    education = listCopy(education, MAX_EDUCATION, "SkillSet.education");
    projects = listCopy(projects, MAX_PROJECTS, "SkillSet.projects");
    notNull(referenceMonth, "SkillSet.referenceMonth");
    for (ExperienceEntry e : experience) {
      if (e.end() != null)
        check(
            !e.end().isAfter(referenceMonth),
            "SkillSet.experience",
            "end months are clamped to referenceMonth");
      if (e.ongoing())
        check(
            referenceMonth.equals(e.end()),
            "SkillSet.experience",
            "an ongoing entry ends at referenceMonth");
    }
    Set<String> seen = new HashSet<>();
    for (Skill s : skills)
      check(
          seen.add(s.name().toLowerCase(Locale.ROOT)),
          "SkillSet.skills",
          "skill names must be unique ignoring case");
  }

  /**
   * UC-02 3b: no item survived (or the CV lists none); Matching still runs and every requirement is
   * NOT_MET.
   */
  public static SkillSet empty(int droppedForMissingEvidence, YearMonth referenceMonth) {
    return new SkillSet(
        List.of(), List.of(), droppedForMissingEvidence, List.of(), List.of(), referenceMonth);
  }

  public boolean noFacts() {
    return skills.isEmpty() && experience.isEmpty() && education.isEmpty() && projects.isEmpty();
  }

  /** Skill names in list order (StageChange.SkillExtraction, changeBetween of 4.8). */
  public List<String> names() {
    return skills.stream().map(Skill::name).toList();
  }

  /**
   * Positional ids: S1..Sn, E1..Em, D1..Dk, P1..Pj, in that order (RequirementCoverageVerifier
   * input, 11.9.4).
   */
  public Set<String> factIds() {
    LinkedHashSet<String> ids = new LinkedHashSet<>();
    addIds(ids, 'S', skills.size());
    addIds(ids, 'E', experience.size());
    addIds(ids, 'D', education.size());
    addIds(ids, 'P', projects.size());
    return Collections.unmodifiableSet(ids);
  }

  public static String factId(char prefix, int index) {
    return prefix + Integer.toString(index + 1);
  }

  /** Resolves "E2" to the second experience entry; empty for malformed or out-of-range ids. */
  public Optional<CandidateFact> fact(String factId) {
    if (factId == null || !FACT_ID.matcher(factId).matches()) return Optional.empty();
    int i = Integer.parseInt(factId.substring(1)) - 1;
    List<? extends CandidateFact> list =
        switch (factId.charAt(0)) {
          case 'S' -> skills;
          case 'E' -> experience;
          case 'D' -> education;
          default -> projects; // 'P' (FACT_ID admits nothing else)
        };
    return i < list.size() ? Optional.of(list.get(i)) : Optional.empty();
  }

  public Optional<String> evidenceOf(String factId) {
    return fact(factId).map(CandidateFact::evidence);
  }

  private static void addIds(Set<String> ids, char prefix, int n) {
    for (int i = 0; i < n; i++) ids.add(factId(prefix, i));
  }

  @Override
  public String toString() {
    return "SkillSet[skills="
        + skills.size()
        + ", experience="
        + experience.size()
        + ", education="
        + education.size()
        + ", projects="
        + projects.size()
        + ", dropped="
        + droppedForMissingEvidence
        + ", ref="
        + referenceMonth
        + "]";
  }
}
