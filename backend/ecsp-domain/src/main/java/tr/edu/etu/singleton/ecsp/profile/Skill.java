package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.kernel.SkillLevel;

public record Skill(
    String name,
    SkillLevel level,
    Double years /* nullable */,
    String evidence,
    SkillCategory category,
    SkillSupport support)
    implements CandidateFact {
  public Skill {
    name = singleLine(notNull(name, "Skill.name").strip(), 60, "Skill.name");
    notNull(level, "Skill.level");
    if (years != null)
      check(years > 0.0 && years <= 60.0, "Skill.years", "must be within (0, 60] or null");
    boundedText(evidence, 500, "Skill.evidence");
    notNull(category, "Skill.category");
    notNull(support, "Skill.support");
  }

  @Override
  public String toString() {
    return "Skill[" + category + ", " + level + ", " + support + "]";
  }
}
