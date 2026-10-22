package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.YearMonth;
import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;

public record ExperienceEntry(
    String role,
    Double durationYears /* nullable */,
    String evidence,
    EmploymentType employmentType,
    YearMonth start /* nullable */,
    YearMonth end /* nullable */,
    boolean ongoing,
    String summary,
    List<String> keywords)
    implements CandidateFact {
  public static final int MAX_MONTHS = 720;

  public ExperienceEntry {
    role = singleLine(notNull(role, "ExperienceEntry.role").strip(), 80, "ExperienceEntry.role");
    boundedText(evidence, 500, "ExperienceEntry.evidence");
    notNull(employmentType, "ExperienceEntry.employmentType");
    check(
        (start == null) == (end == null),
        "ExperienceEntry.start",
        "start and end are both present or both absent");
    if (start == null) {
      check(
          durationYears == null,
          "ExperienceEntry.durationYears",
          "absent when the dates are absent (DATE_UNPARSEABLE)");
      check(!ongoing, "ExperienceEntry.ongoing", "an ongoing entry needs a start month");
    } else {
      check(!end.isBefore(start), "ExperienceEntry.end", "must not be before start");
      int months = monthsInclusive(start, end);
      check(months <= MAX_MONTHS, "ExperienceEntry.end", "range must be at most 720 months");
      check(
          durationYears != null && durationYears == Decimals.round1(months / 12.0),
          "ExperienceEntry.durationYears",
          "must equal round1(months / 12)");
    }
    summary =
        lineOrEmpty(
            notNull(summary, "ExperienceEntry.summary").strip(), 200, "ExperienceEntry.summary");
    keywords = listCopy(keywords, 10, "ExperienceEntry.keywords");
    keywords.forEach(k -> singleLine(k, 40, "ExperienceEntry.keywords[]"));
  }

  /**
   * start/end are clamped by the converter: "present" and future ends become
   * SkillSet.referenceMonth (section 11).
   */
  public static ExperienceEntry of(
      String role,
      EmploymentType type,
      YearMonth start,
      YearMonth end,
      boolean ongoing,
      String summary,
      List<String> keywords,
      String evidence) {
    Double years = start == null ? null : Decimals.round1(monthsInclusive(start, end) / 12.0);
    return new ExperienceEntry(role, years, evidence, type, start, end, ongoing, summary, keywords);
  }

  /** 2019-07..2022-06 -> 36. */
  public static int monthsInclusive(YearMonth start, YearMonth end) {
    return (end.getYear() * 12 + end.getMonthValue())
        - (start.getYear() * 12 + start.getMonthValue())
        + 1;
  }

  public int months() {
    return start == null ? 0 : monthsInclusive(start, end);
  }

  public boolean internship() {
    return employmentType == EmploymentType.INTERNSHIP;
  }

  @Override
  public String toString() {
    return "ExperienceEntry[" + employmentType + ", months=" + months() + "]";
  }
}
