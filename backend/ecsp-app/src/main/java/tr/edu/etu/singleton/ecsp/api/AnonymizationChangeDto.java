package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

@Schema(name = "AnonymizationChange")
public record AnonymizationChangeDto(
    @Schema(allowableValues = "ANONYMIZATION") String kind,
    int replacements,
    Map<TokenType, Integer> replacementCounts,
    int imagesRemoved)
    implements StageChangeDto {}
