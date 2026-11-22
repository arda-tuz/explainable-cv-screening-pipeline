package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/** One placeholder of the stored text and its provenance (anonymization.RedactionSpan, 9.22.9); empty detectors = reviewer redaction. */
@Schema(name = "RedactionSpan")
public record RedactionSpanDto(
    int start, int end, TokenType type, List<DetectorProvenanceDto> detectors) {
  static RedactionSpanDto from(RedactionSpan r) {
    return new RedactionSpanDto(
        r.start(), r.end(), r.type(), DetectorProvenanceDto.all(r.detectors()));
  }
}
