package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.IntStream;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationEvidence;
import tr.edu.etu.singleton.ecsp.profile.EducationEntry;
import tr.edu.etu.singleton.ecsp.profile.ExperienceEntry;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.ProjectEntry;
import tr.edu.etu.singleton.ecsp.profile.Skill;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

@Schema(name = "EvidenceView")
public record EvidenceViewDto(
    List<SkillDto> skills,
    int droppedForMissingEvidence,
    List<ExperienceEntryDto> experience,
    List<EducationEntryDto> education,
    List<ProjectEntryDto> projects,
    @Schema(type = "string", example = "2026-10") YearMonth referenceMonth,
    List<RequirementVerdictViewDto> verdicts,
    double relevantYears,
    String experienceSummary,
    List<ProjectHighlightDto> relevantProjects,
    List<String> relevantExperienceIds) {
  static EvidenceViewDto from(ExplanationEvidence ev) {
    SkillSet s = ev.skills();
    MatchResult m = ev.match();
    return new EvidenceViewDto(
        IntStream.range(0, s.skills().size())
            .mapToObj(
                i -> {
                  Skill k = s.skills().get(i);
                  return new SkillDto(
                      "S" + (i + 1),
                      k.name(),
                      k.level(),
                      k.years(),
                      k.evidence(),
                      k.category(),
                      k.support());
                })
            .toList(),
        s.droppedForMissingEvidence(),
        IntStream.range(0, s.experience().size())
            .mapToObj(
                i -> {
                  ExperienceEntry x = s.experience().get(i);
                  return new ExperienceEntryDto(
                      "E" + (i + 1),
                      x.role(),
                      x.durationYears(),
                      x.evidence(),
                      x.employmentType(),
                      x.start(),
                      x.end(),
                      x.ongoing(),
                      x.summary(),
                      x.keywords());
                })
            .toList(),
        IntStream.range(0, s.education().size())
            .mapToObj(
                i -> {
                  EducationEntry d = s.education().get(i);
                  return new EducationEntryDto(
                      "D" + (i + 1), d.degreeLevel(), d.field(), d.evidence());
                })
            .toList(),
        IntStream.range(0, s.projects().size())
            .mapToObj(
                i -> {
                  ProjectEntry p = s.projects().get(i);
                  return new ProjectEntryDto(
                      "P" + (i + 1), p.title(), p.summary(), p.keywords(), p.evidence());
                })
            .toList(),
        s.referenceMonth(),
        ev.verdicts().stream().map(RequirementVerdictViewDto::from).toList(),
        m.relevantYears(),
        m.experienceSummary(),
        m.relevantProjects().stream()
            .map(h -> new ProjectHighlightDto(h.summary(), h.evidence()))
            .toList(),
        m.relevantExperienceIds());
  }

  @Override
  public String toString() {
    return "EvidenceViewDto[skills=" + skills.size() + ", verdicts=" + verdicts.size() + "]";
  }
}
