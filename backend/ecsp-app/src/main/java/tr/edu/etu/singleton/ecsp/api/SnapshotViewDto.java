package tr.edu.etu.singleton.ecsp.api;

import com.fasterxml.jackson.annotation.JsonRawValue;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import tr.edu.etu.singleton.ecsp.explanation.SnapshotEntry;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** explanation.SnapshotEntry; state = the stored document as raw JSON (J-API-9), only when not redacted (FR-04.4, AT-10). */
@Schema(name = "SnapshotView")
public record SnapshotViewDto(
    Stage before,
    boolean redacted,
    Instant createdAt,
    @Schema(nullable = true) RedactedSummaryDto redactedSummary,
    @JsonRawValue @Schema(nullable = true, implementation = Object.class) String state) {
  static SnapshotViewDto from(SnapshotEntry e) {
    return new SnapshotViewDto(
        e.before(),
        e.redacted(),
        e.createdAt(),
        e.redactedSummary() == null ? null : RedactedSummaryDto.from(e.redactedSummary()),
        e.stateJson());
  }

  @Override
  public String toString() {
    return "SnapshotViewDto[" + before + ", redacted=" + redacted + "]";
  } // J-12
}
