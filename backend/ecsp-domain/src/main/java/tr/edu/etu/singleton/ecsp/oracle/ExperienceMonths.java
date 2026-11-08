package tr.edu.etu.singleton.ecsp.oracle;

import java.time.YearMonth;
import java.util.BitSet;
import java.util.Collection;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;
import tr.edu.etu.singleton.ecsp.profile.ExperienceEntry;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Pattern: Verified Oracle (Arbiter) - PAT-20. Relevant years as the union of month ranges; internships at half weight. */
public final class ExperienceMonths {

  public static final double INTERNSHIP_WEIGHT = 0.5;

  private ExperienceMonths() {}

  /** Unknown ids, non-experience ids and entries without dates are ignored. Result in [0, 60], one decimal. */
  public static double unionOf(SkillSet skills, Collection<String> experienceIds) {
    BitSet regular = new BitSet(), internship = new BitSet();
    YearMonth reference = skills.referenceMonth();
    for (String id : experienceIds) {
      if (!(skills.fact(id).orElse(null) instanceof ExperienceEntry e) || e.start() == null)
        continue;
      YearMonth end = e.end().isAfter(reference) ? reference : e.end();
      if (e.start().isAfter(end)) continue;
      (e.internship() ? internship : regular).set(index(e.start()), index(end) + 1);
    }
    internship.andNot(regular);
    double months = regular.cardinality() + INTERNSHIP_WEIGHT * internship.cardinality();
    return Math.min(MatchResult.MAX_RELEVANT_YEARS, Decimals.round1(months / 12.0));
  }

  private static int index(YearMonth m) {
    return m.getYear() * 12 + m.getMonthValue() - 1;
  }
}
