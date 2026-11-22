package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.application.UploadedFile;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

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

  @PostMapping(
      path = "/api/postings/{postingId}/applications",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(
      operationId = "importApplications",
      summary = "Upload CVs and anonymize them (UC-01); per-file results")
  @ApiErrors({404, 413})
  public ImportResultDto importApplications(
      @PathVariable String postingId,
      @RequestPart(name = "files", required = false) List<MultipartFile> files) {
    PostingId id = ApiIds.posting(postingId);
    if (files == null || files.isEmpty()) throw new UploadRejectedException("ERR-UPLOAD-NO-FILES");
    if (files.size() > MAX_FILES_PER_REQUEST)
      throw new UploadRejectedException("ERR-UPLOAD-TOO-MANY-FILES");
    List<UploadedFile> uploads = new ArrayList<>(files.size());
    for (MultipartFile part : files) uploads.add(read(part));
    return ImportResultDto.from(service.importApplications(id, uploads), texts);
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

  @GetMapping("/api/applications/{applicationId}")
  @Operation(
      operationId = "getApplication",
      summary = "Application detail with the anonymized text and open findings")
  @ApiErrors({404})
  public ApplicationViewDto getApplication(@PathVariable String applicationId) {
    return ApplicationViewDto.from(
        service.getApplication(ApiIds.application(applicationId)), texts);
  }

  @PostMapping(
      path = "/api/applications/{applicationId}/review",
      consumes = MediaType.APPLICATION_JSON_VALUE)
  @Operation(
      operationId = "reviewApplication",
      summary = "Confirm or reject an application that needs review")
  @ApiErrors({404, 409, 422})
  public ApplicationViewDto reviewApplication(
      @PathVariable String applicationId, @Valid @RequestBody ReviewDecisionDto body) {
    return ApplicationViewDto.from(
        service.reviewApplication(ApiIds.application(applicationId), body.toCommand()), texts);
  }

  /** U-5: bounded copy; the part's filename is the neutral name (U-2). */
  private UploadedFile read(MultipartFile part) {
    try (InputStream in = part.getInputStream()) {
      byte[] content = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8L, maxFileBytes + 1));
      return new UploadedFile(content, part.getOriginalFilename(), part.getContentType());
    } catch (IOException e) {
      throw new UploadRejectedException("ERR-UPLOAD-MALFORMED"); // unreadable part = broken request
    }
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
