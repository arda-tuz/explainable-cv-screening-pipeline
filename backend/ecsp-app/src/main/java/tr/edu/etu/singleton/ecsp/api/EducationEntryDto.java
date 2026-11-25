package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.profile.DegreeLevel;

@Schema(name = "EducationEntry")
public record EducationEntryDto(
    String id, DegreeLevel degreeLevel, String field, String evidence) {}
