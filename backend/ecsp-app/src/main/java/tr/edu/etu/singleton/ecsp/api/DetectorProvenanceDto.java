package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.anonymization.DetectorProvenance;

/** One detector behind a span (anonymization.DetectorProvenance, 9.22.6): id RULES | SEED | NER | GAZETTEER | PROPAGATION. */
@Schema(name = "DetectorProvenance")
public record DetectorProvenanceDto(
    String detector, @Schema(nullable = true) Double score) { // score: NER only, 0..1
  static List<DetectorProvenanceDto> all(List<DetectorProvenance> list) {
    return list.stream().map(p -> new DetectorProvenanceDto(p.detector(), p.score())).toList();
  }
}
