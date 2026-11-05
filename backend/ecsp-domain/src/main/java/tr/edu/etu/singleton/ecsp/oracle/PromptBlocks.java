package tr.edu.etu.singleton.ecsp.oracle;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.posting.RubricCriterion;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.profile.EducationEntry;
import tr.edu.etu.singleton.ecsp.profile.ExperienceEntry;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.ProjectEntry;
import tr.edu.etu.singleton.ecsp.profile.ProjectHighlight;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;
import tr.edu.etu.singleton.ecsp.profile.Skill;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Builds the prompt input blocks of 11.5.3 (not a pattern participant). Package-private, static, deterministic. */
final class PromptBlocks {

  /** Criterion keys that have their own anchor set in rubric-scoring.v1 (DEC-STG-14). */
  static final Set<String> ANCHOR_SETS =
      Set.of("required_skills", "experience_depth", "relevant_projects", "preferred_skills");

  private PromptBlocks() {}

  static String requirements(JobPosting p) {
    return Stream.concat(p.required().stream(), p.preferred().stream())
        .map(r -> r.id() + " [" + r.kind().name() + "] " + r.text())
        .reduce((a, b) -> a + "\n" + b)
        .orElse("");
  }

  static String facts(SkillSet s) {
    List<String> skills = new ArrayList<>(),
        experience = new ArrayList<>(),
        education = new ArrayList<>(),
        projects = new ArrayList<>();
    for (int i = 0; i < s.skills().size(); i++) {
      Skill k = s.skills().get(i);
      skills.add(
          PromptJson.object()
              .str("id", SkillSet.factId('S', i))
              .str("name", k.name())
              .str("category", k.category().name())
              .str("level", k.level().name())
              .str("support", k.support().name())
              .num("years", k.years() == null ? 0.0 : k.years())
              .build());
    }
    for (int i = 0; i < s.experience().size(); i++) {
      ExperienceEntry e = s.experience().get(i);
      experience.add(
          PromptJson.object()
              .str("id", SkillSet.factId('E', i))
              .str("title", e.role())
              .str("type", e.employmentType().name())
              .num("months", (long) e.months())
              .bool("dates_known", e.start() != null)
              .str("summary", e.summary())
              .strs("keywords", e.keywords())
              .build());
    }
    for (int i = 0; i < s.education().size(); i++) {
      EducationEntry d = s.education().get(i);
      education.add(
          PromptJson.object()
              .str("id", SkillSet.factId('D', i))
              .str("degree_level", d.degreeLevel().name())
              .str("field", d.field())
              .build());
    }
    for (int i = 0; i < s.projects().size(); i++) {
      ProjectEntry pr = s.projects().get(i);
      projects.add(
          PromptJson.object()
              .str("id", SkillSet.factId('P', i))
              .str("title", pr.title())
              .str("summary", pr.summary())
              .strs("keywords", pr.keywords())
              .build());
    }
    return PromptJson.object()
        .raw("skills", PromptJson.array(skills))
        .raw("experience", PromptJson.array(experience))
        .raw("education", PromptJson.array(education))
        .raw("projects", PromptJson.array(projects))
        .build();
  }

  static String matchResults(MatchResult m, JobPosting p) {
    List<String> verdicts = new ArrayList<>();
    for (RequirementVerdict v : m.verdicts()) {
      RequirementKind kind =
          p.requirement(v.requirementId()).map(Requirement::kind).orElse(RequirementKind.REQUIRED);
      verdicts.add(
          PromptJson.object()
              .str("requirement_id", v.requirementId())
              .str("kind", kind.name())
              .str("verdict", v.verdict().name())
              .num("strength", v.strength())
              .str("reason", ShortText.forward(v.reason(), 300))
              .strs("evidence_refs", v.evidenceRefs())
              .build());
    }
    List<String> projects =
        m.relevantProjects().stream()
            .map(ProjectHighlight::summary)
            .map(t -> ShortText.forward(t, 200))
            .map(PromptJson::quote)
            .toList();
    return PromptJson.object()
        .raw("verdicts", PromptJson.array(verdicts))
        .str("experience_summary", m.experienceSummary())
        .raw("relevant_projects", PromptJson.array(projects))
        .build();
  }

  static String rubric(RubricParameters r) {
    List<String> criteria = new ArrayList<>();
    for (RubricCriterion c : r.criteria()) {
      criteria.add(
          PromptJson.object()
              .str("id", c.key())
              .str("name", c.label())
              .str("description", c.description())
              .str("anchors", ANCHOR_SETS.contains(c.key()) ? c.key() : "generic")
              .build());
    }
    return PromptJson.object().raw("criteria", PromptJson.array(criteria)).build();
  }
}
