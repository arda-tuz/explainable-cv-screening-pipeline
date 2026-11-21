package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/** Upload and list under a posting; application detail; review (15.5.5-15.5.8). */
@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Applications")
public final class ApplicationController {

  /** DEC-API-11; also SystemInfoView.maxFilesPerUpload and the {maxFiles} text placeholder. */
  public static final int MAX_FILES_PER_REQUEST = 60;

  private final ScreeningService service;
  private final ErrorTexts texts;
  private final long maxFileBytes;

  public ApplicationController(
      ScreeningService service,
      ErrorTexts texts,
      @Value("${ecsp.upload.max-file-bytes}") long maxFileBytes) {
    this.service = Objects.requireNonNull(service);
    this.texts = Objects.requireNonNull(texts);
    this.maxFileBytes = maxFileBytes;
  }

  @GetMapping("/api/postings/{postingId}/applications")
  @Operation(
      operationId = "listApplications",
      summary = "Applications of a posting, optionally filtered by status")
  @ApiErrors({404})
  public List<ApplicationSummaryDto> listApplications(
      @PathVariable String postingId,
      @RequestParam(name = "status", required = false) List<String> status) {
    return service.listApplications(ApiIds.posting(postingId), statuses(status)).stream()
        .map(ApplicationSummaryDto::from)
        .toList();
  }

  private static Set<ApplicationStatus> statuses(List<String> raw) {
    if (raw == null) return Set.of();
    EnumSet<ApplicationStatus> out = EnumSet.noneOf(ApplicationStatus.class);
    for (String value : raw) {
      for (String token : value.split(",")) {
        String t = token.strip();
        if (t.isEmpty()) continue;
        try {
          out.add(ApplicationStatus.valueOf(t));
        } catch (IllegalArgumentException e) {
          throw new ApiParameterException("status");
        }
      }
    }
    return out;
  }
}
