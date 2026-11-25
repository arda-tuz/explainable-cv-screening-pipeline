package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "MatchingChange")
public record MatchingChangeDto(
    @Schema(allowableValues = "MATCHING") String kind,
    List<String> metIds,
    List<String> notMetIds,
    @Schema(nullable = true) Integer requiredMet,
    @Schema(nullable = true) Integer requiredPartial,
    @Schema(nullable = true) Integer requiredTotal,
    List<String> missingIds)
    implements StageChangeDto {}
