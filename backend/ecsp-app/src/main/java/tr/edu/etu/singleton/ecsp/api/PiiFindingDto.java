package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFinding;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Open residual finding (anonymization.PiiFinding, PAT-21, 9.15), all seven components verbatim: key = opaque ruleId + ":" + 64 hex
 * digest (PiiFinding.KEY, never the matched text); hard = always true in v1 (DEC-ANON-09; false is reserved); start/end = UTF-16 offsets
 * into ApplicationView.anonymizedText (C-7); detectors = the gate detector(s) that found the residual value (DEC-ANON-25).
 */
@Schema(name = "PiiFinding")
public record PiiFindingDto(
    String ruleId,
    TokenType type,
    String key,
    boolean hard,
    int start,
    int end,
    List<DetectorProvenanceDto> detectors) {
  static PiiFindingDto from(PiiFinding f) {
    return new PiiFindingDto(
        f.ruleId(),
        f.type(),
        f.key(),
        f.hard(),
        f.start(),
        f.end(),
        DetectorProvenanceDto.all(f.detectors()));
  }
}
