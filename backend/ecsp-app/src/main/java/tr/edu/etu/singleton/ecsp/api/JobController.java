package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.application.ScreeningRequest;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;

/** Job submission (202) and progress (15.5.9-15.5.11, 15.7). The Command Client is the Facade (H-5), not this class. */
@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Jobs")
public final class JobController {

  private static final System.Logger LOG = System.getLogger(JobController.class.getName());
  private final ScreeningService service;
  private final ErrorTexts texts;

  public JobController(ScreeningService service, ErrorTexts texts) {
    this.service = Objects.requireNonNull(service);
    this.texts = Objects.requireNonNull(texts);
  }

  @PostMapping("/api/postings/{postingId}/screenings")
  @Operation(
      operationId = "startScreening",
      summary = "Start a screening job for one, several or all pending applications")
  @ApiResponse(responseCode = "202")
  @ApiErrors({404, 409, 422, 503})
  public ResponseEntity<JobViewDto> startScreening(
      @PathVariable String postingId,
      @Valid @RequestBody(required = false) ScreeningRequestDto body) {
    ScreeningRequest request = body == null ? ScreeningRequest.allPending() : body.toCommand();
    return accepted(service.startScreening(ApiIds.posting(postingId), request));
  }

  @PostMapping("/api/postings/{postingId}/rescorings")
  @Operation(
      operationId = "startRescoring",
      summary = "Re-score every scored application with the current strategy (stages 5-6)")
  @ApiResponse(responseCode = "202")
  @ApiErrors({404, 409, 503})
  public ResponseEntity<JobViewDto> startRescoring(@PathVariable String postingId) {
    return accepted(service.startRescoring(ApiIds.posting(postingId)));
  }

  @GetMapping("/api/jobs/{jobId}")
  @Operation(operationId = "getJob", summary = "Job progress (poll every 1.5 s while active)")
  @ApiErrors({404})
  public JobViewDto getJob(@PathVariable String jobId) {
    return JobViewDto.from(service.getJob(ApiIds.job(jobId)), texts);
  }

  private ResponseEntity<JobViewDto> accepted(JobView job) {
    JobViewDto dto = JobViewDto.from(job, texts);
    LOG.log(
        System.Logger.Level.INFO,
        "event=job.submitted jobId="
            + dto.jobId()
            + " type="
            + dto.type()
            + " postingId="
            + dto.postingId()
            + " items="
            + dto.totalItems()); // 17.3.9
    return ResponseEntity.accepted().location(URI.create("/api/jobs/" + dto.jobId())).body(dto);
  }
}
