package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobType;

@Schema(name = "JobView")
public record JobViewDto(
    String jobId,
    JobType type,
    long postingId,
    JobStatus status,
    int totalItems,
    int completedItems,
    int succeededItems,
    int failedItems,
    int skippedItems,
    @Schema(minimum = "0", maximum = "100") int progressPercent,
    @Schema(nullable = true) JobCurrentItemDto current,
    Instant createdAt,
    @Schema(nullable = true) Instant startedAt,
    @Schema(nullable = true) Instant finishedAt,
    List<JobItemFailureDto> failures) { // one per FAILED item, list_index order (13.3)
  static JobViewDto from(JobView j, ErrorTexts texts) {
    return new JobViewDto(
        j.jobId().value().toString(),
        j.type(),
        j.postingId().value(),
        j.status(),
        j.totalItems(),
        j.completedItems(),
        j.succeededItems(),
        j.failedItems(),
        j.skippedItems(),
        j.progressPercent(),
        j.current() == null ? null : JobCurrentItemDto.from(j.current()),
        j.createdAt(),
        j.startedAt(),
        j.finishedAt(),
        j.failures().stream().map(f -> JobItemFailureDto.from(f, texts)).toList());
  }
}
