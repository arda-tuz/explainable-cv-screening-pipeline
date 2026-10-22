package tr.edu.etu.singleton.ecsp.profile;

/** A verified item of stage 3; its id is its position in the SkillSet list (5.5.4). */
public sealed interface CandidateFact permits Skill, ExperienceEntry, EducationEntry, ProjectEntry {
  /** Verbatim passage of the anonymized CV text, verified by the evidence matcher (FR-02.4). */
  String evidence();
}
