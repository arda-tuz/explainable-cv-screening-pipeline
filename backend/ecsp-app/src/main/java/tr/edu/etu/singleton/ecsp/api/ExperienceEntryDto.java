package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.YearMonth;
import java.util.List;
import tr.edu.etu.singleton.ecsp.profile.EmploymentType;

@Schema(name = "ExperienceEntry")
public record ExperienceEntryDto(
    String id,
    String role,
    @Schema(nullable = true) Double durationYears,
    String evidence,
    EmploymentType employmentType,
    @Schema(nullable = true, type = "string", example = "2021-07") YearMonth start,
    @Schema(nullable = true, type = "string", example = "2024-06") YearMonth end,
    boolean ongoing,
    String summary,
    List<String> keywords) {}
