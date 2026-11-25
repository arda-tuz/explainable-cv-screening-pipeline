package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.kernel.SkillLevel;
import tr.edu.etu.singleton.ecsp.profile.SkillCategory;
import tr.edu.etu.singleton.ecsp.profile.SkillSupport;

/** Candidate facts with their positional ids S1.., E1.., D1.., P1.. (5.2.3) so evidenceRefs resolve in the UI. */
@Schema(name = "Skill")
public record SkillDto(
    String id,
    String name,
    SkillLevel level,
    @Schema(nullable = true) Double years,
    String evidence,
    SkillCategory category,
    SkillSupport support) {}
