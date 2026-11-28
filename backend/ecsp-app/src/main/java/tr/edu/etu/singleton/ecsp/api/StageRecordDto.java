package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.kernel.StageStatus;

/** history.StageRecord on the wire: Duration -> durationMs; errorMessage rendered from errorCode (DEC-API-14). */
@Schema(name = "StageRecord")
public record StageRecordDto(
    Stage stage,
    StageStatus status,
    @Schema(nullable = true) ApplicationStatus failureStatus,
    @Schema(nullable = true) String errorCode,
    @Schema(nullable = true) String errorMessage,
    long durationMs,
    Instant finishedAt,
    List<LlmCallMetadataDto> llmCalls,
    Map<String, String> facts) {
  static StageRecordDto from(StageRecord r, ErrorTexts texts) {
    return new StageRecordDto(
        r.stage(),
        r.status(),
        r.failureStatus(),
        r.errorCode(),
        r.errorCode() == null ? null : texts.message(r.errorCode()),
        r.duration().toMillis(),
        r.finishedAt(),
        LlmCallMetadataDto.all(r.llmCalls()),
        r.facts());
  }
}
