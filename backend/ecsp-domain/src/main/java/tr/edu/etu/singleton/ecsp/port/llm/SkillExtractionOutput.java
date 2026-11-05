package tr.edu.etu.singleton.ecsp.port.llm;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;
import tr.edu.etu.singleton.ecsp.kernel.SkillLevel;
import tr.edu.etu.singleton.ecsp.profile.DegreeLevel;
import tr.edu.etu.singleton.ecsp.profile.EducationEntry;
import tr.edu.etu.singleton.ecsp.profile.EmploymentType;
import tr.edu.etu.singleton.ecsp.profile.ExperienceEntry;
import tr.edu.etu.singleton.ecsp.profile.ProjectEntry;
import tr.edu.etu.singleton.ecsp.profile.Skill;
import tr.edu.etu.singleton.ecsp.profile.SkillCategory;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;
import tr.edu.etu.singleton.ecsp.profile.SkillSupport;

/**
 * Stage-3 answer of skill-extraction.v1. JSON names are the snake_case forms of the component names (parser rules, 11.12).
 * droppedForMissingEvidence is bookkeeping (DEC-STG-18): absent in the JSON (0 on parse), set by SkillEvidenceVerifier.
 */
public record SkillExtractionOutput(
    TextQuality textQuality,
    List<DocumentFlag> documentFlags,
    List<SkillItem> skills,
    List<ExperienceItem> experience,
    List<EducationItem> education,
    List<ProjectItem> projects,
    int droppedForMissingEvidence) {

  public enum TextQuality {
    GOOD,
    POOR,
    UNREADABLE
  }

  public enum DocumentFlag {
    INSTRUCTIONS_TO_AI,
    RESIDUAL_PERSONAL_DATA
  }

  public SkillExtractionOutput {
    textQuality = textQuality == null ? TextQuality.GOOD : textQuality;
    documentFlags = nonNull(documentFlags);
    skills = nonNull(skills);
    experience = nonNull(experience);
    education = nonNull(education);
    projects = nonNull(projects);
    if (droppedForMissingEvidence < 0)
      throw new IllegalArgumentException("droppedForMissingEvidence");
  }

  public record SkillItem(
      String name,
      SkillCategory category,
      SkillLevel level,
      SkillSupport support,
      double years,
      String evidence) {
    public SkillItem {
      name = text(name);
      evidence = text(evidence);
      category = category == null ? SkillCategory.OTHER : category;
      level = level == null ? SkillLevel.UNSPECIFIED : level;
      support = support == null ? SkillSupport.LISTED : support;
    }

    @Override
    public String toString() {
      return "SkillItem[" + category + ", " + support + "]";
    }
  }

  public record ExperienceItem(
      String title,
      EmploymentType employmentType,
      String start,
      String end,
      String summary,
      List<String> keywords,
      String evidence) {
    public ExperienceItem {
      title = text(title);
      start = text(start);
      end = text(end);
      summary = text(summary);
      evidence = text(evidence);
      employmentType = employmentType == null ? EmploymentType.OTHER : employmentType;
      keywords = nonNull(keywords);
    }

    @Override
    public String toString() {
      return "ExperienceItem[" + employmentType + "]";
    }
  }

  public record EducationItem(DegreeLevel degreeLevel, String field, String evidence) {
    public EducationItem {
      degreeLevel = degreeLevel == null ? DegreeLevel.OTHER : degreeLevel;
      field = text(field);
      evidence = text(evidence);
    }

    @Override
    public String toString() {
      return "EducationItem[" + degreeLevel + "]";
    }
  }

  public record ProjectItem(String title, String summary, List<String> keywords, String evidence) {
    public ProjectItem {
      title = text(title);
      summary = text(summary);
      evidence = text(evidence);
      keywords = nonNull(keywords);
    }

    @Override
    public String toString() {
      return "ProjectItem[]";
    }
  }

  /** Number of items the model emitted (all four lists). */
  public int emittedItems() {
    return skills.size() + experience.size() + education.size() + projects.size();
  }

  /** The verifier's repaired copy (a `withSkills`-style copy generalized to all four lists). */
  public SkillExtractionOutput withItems(
      List<SkillItem> skills,
      List<ExperienceItem> experience,
      List<EducationItem> education,
      List<ProjectItem> projects,
      int droppedForMissingEvidence) {
    return new SkillExtractionOutput(
        textQuality,
        documentFlags,
        skills,
        experience,
        education,
        projects,
        droppedForMissingEvidence);
  }

  /**
   * Converts a VERIFIED answer (fields already sanitized and within the domain limits by SkillEvidenceVerifier) into the
   * profile part. Fact ids are list positions (S1.., E1.., D1.., P1..; 5.5.4). Dates: rules D-1..D-6 of 11.8.3.
   */
  public SkillSet toSkillSet(YearMonth referenceMonth) {
    Objects.requireNonNull(referenceMonth);
    List<Skill> outSkills =
        skills.stream()
            .map(
                s ->
                    new Skill(
                        s.name(),
                        s.level(),
                        yearsOrNull(s.years()),
                        s.evidence(),
                        s.category(),
                        s.support()))
            .toList();
    List<ExperienceEntry> outExperience = new ArrayList<>();
    for (ExperienceItem e : experience) {
      YearMonth[] range = range(e.start(), e.end(), referenceMonth);
      boolean ongoing = range != null && PRESENT.matcher(e.end()).matches();
      outExperience.add(
          ExperienceEntry.of(
              e.title(),
              e.employmentType(),
              range == null ? null : range[0],
              range == null ? null : range[1],
              ongoing,
              e.summary(),
              e.keywords(),
              e.evidence()));
    }
    List<EducationEntry> outEducation =
        education.stream()
            .map(d -> new EducationEntry(d.degreeLevel(), d.field(), d.evidence()))
            .toList();
    List<ProjectEntry> outProjects =
        projects.stream()
            .map(p -> new ProjectEntry(p.title(), p.summary(), p.keywords(), p.evidence()))
            .toList();
    return new SkillSet(
        outSkills,
        outExperience,
        droppedForMissingEvidence,
        outEducation,
        outProjects,
        referenceMonth);
  }

  // ---- date rules D-1..D-6 ----
  private static final Pattern YEAR_MONTH = Pattern.compile("(\\d{4})-(0[1-9]|1[0-2])");
  private static final Pattern YEAR = Pattern.compile("\\d{4}");
  private static final Pattern PRESENT = Pattern.compile("(?i)\\s*present\\s*");
  static final int MIN_YEAR = 1950;

  /** {start, end} or null when the dates are unknown (D-6). */
  static YearMonth[] range(String startText, String endText, YearMonth reference) {
    String s = startText.strip().toLowerCase(Locale.ROOT),
        e = endText.strip().toLowerCase(Locale.ROOT);
    boolean present = e.equals("present");
    YearMonth start = parse(s, true), end = present ? reference : parse(e, false); // D-1, D-2, D-3
    if (start == null || end == null) return null;
    if (start.isAfter(end)) { // D-4: widen year-only bounds
      if (YEAR.matcher(s).matches()) start = YearMonth.of(start.getYear(), 1);
      if (!present && YEAR.matcher(e).matches()) end = YearMonth.of(end.getYear(), 12);
    }
    if (end.isAfter(reference)) end = reference; // D-5
    if (start.isAfter(end)
        || ExperienceEntry.monthsInclusive(start, end) > ExperienceEntry.MAX_MONTHS)
      return null; // D-6
    return new YearMonth[] {start, end};
  }

  private static YearMonth parse(String text, boolean isStart) {
    var ym = YEAR_MONTH.matcher(text);
    if (ym.matches())
      return validYear(YearMonth.of(Integer.parseInt(ym.group(1)), Integer.parseInt(ym.group(2))));
    if (YEAR.matcher(text).matches())
      return validYear(YearMonth.of(Integer.parseInt(text), isStart ? 7 : 6));
    return null; // "unknown" and every other form
  }

  private static YearMonth validYear(YearMonth m) {
    return m.getYear() >= MIN_YEAR && m.getYear() <= 2100 ? m : null;
  }

  private static Double yearsOrNull(double years) {
    if (!Double.isFinite(years)) return null;
    double y = Decimals.round1(years);
    return y > 0.0 && y <= 60.0 ? y : null; // 0 = "not stated"
  }

  private static String text(String s) {
    return s == null ? "" : s;
  }

  private static <T> List<T> nonNull(List<T> list) {
    return list == null ? List.of() : list.stream().filter(Objects::nonNull).toList();
  }

  @Override
  public String toString() { // J-12
    return "SkillExtractionOutput[skills="
        + skills.size()
        + ", experience="
        + experience.size()
        + ", education="
        + education.size()
        + ", projects="
        + projects.size()
        + ", quality="
        + textQuality
        + "]";
  }
}
