package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;

@Schema(name = "ParsingChange")
public record ParsingChangeDto(
    @Schema(allowableValues = "PARSING") String kind,
    ExtractionMethod method,
    @Schema(nullable = true) Double ocrConfidence,
    List<SectionType> presentSections,
    @Schema(nullable = true) Integer pageCount)
    implements StageChangeDto {}
