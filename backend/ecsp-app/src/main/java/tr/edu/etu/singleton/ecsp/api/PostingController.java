package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

/** /api/postings: list, create, detail, update, strategy, ranking, export (15.5). Calls only ScreeningService (PAT-05). */
@RestController
@RequestMapping(path = "/api/postings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Postings")
public final class PostingController {

  private static final MediaType MARKDOWN =
      new MediaType("text", "markdown", StandardCharsets.UTF_8); // BE3-UC04 (15.8, 15.10.1)
  private final ScreeningService service;

  public PostingController(ScreeningService service) {
    this.service = Objects.requireNonNull(service);
  }

  @GetMapping
  @Operation(operationId = "listPostings", summary = "List job postings with application counts")
  public List<PostingSummaryDto> listPostings() {
    return service.listPostings().stream().map(PostingSummaryDto::from).toList();
  }

  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  @Operation(
      operationId = "createPosting",
      summary = "Create a job posting (default strategy LLM_RUBRIC)")
  @ApiResponse(responseCode = "201")
  @ApiErrors({422})
  public ResponseEntity<PostingViewDto> createPosting(
      @Valid @RequestBody CreatePostingCommandDto body) {
    PostingViewDto created = PostingViewDto.from(service.createPosting(body.toCommand()));
    return ResponseEntity.created(URI.create("/api/postings/" + created.id())).body(created);
  }

  @GetMapping("/{postingId}")
  @Operation(operationId = "getPosting", summary = "Posting detail")
  @ApiErrors({404})
  public PostingViewDto getPosting(@PathVariable String postingId) {
    return PostingViewDto.from(service.getPosting(ApiIds.posting(postingId)));
  }

  @GetMapping("/{postingId}/ranking")
  @Operation(operationId = "getRanking", summary = "Ranked applications of a posting (FR-02.7)")
  @ApiErrors({404})
  public RankingViewDto getRanking(@PathVariable String postingId) {
    return RankingViewDto.from(service.ranking(ApiIds.posting(postingId)));
  }

  @GetMapping(path = "/{postingId}/export", produces = "text/markdown")
  @Operation(
      operationId = "exportRankingMarkdown",
      summary = "Ranking and justifications as Markdown")
  @ApiErrors({404})
  public ResponseEntity<String> exportRankingMarkdown(@PathVariable String postingId) {
    PostingId id = ApiIds.posting(postingId);
    return markdown(
        service.exportRankingMarkdown(id), "ecsp-ranking-posting-" + id.value() + ".md");
  }

  @PutMapping(path = "/{postingId}", consumes = MediaType.APPLICATION_JSON_VALUE)
  @Operation(
      operationId = "updatePosting",
      summary = "Update title, description, requirements and minimum years")
  @ApiErrors({404, 409, 422})
  public PostingViewDto updatePosting(
      @PathVariable String postingId, @Valid @RequestBody UpdatePostingCommandDto body) {
    return PostingViewDto.from(service.updatePosting(ApiIds.posting(postingId), body.toCommand()));
  }

  @PutMapping(path = "/{postingId}/strategy", consumes = MediaType.APPLICATION_JSON_VALUE)
  @Operation(
      operationId = "setStrategy",
      summary = "Set the scoring strategy and its parameters (UC-03)")
  @ApiErrors({404, 409, 422})
  public PostingViewDto setStrategy(
      @PathVariable String postingId, @Valid @RequestBody StrategyConfigDto body) {
    return PostingViewDto.from(service.setStrategy(ApiIds.posting(postingId), body.toDomain()));
  }

  /** Markdown download (15.8): attachment with an ECSP-generated file name; shared with ExplanationController (BE3-UC04). */
  static ResponseEntity<String> markdown(String body, String fileName) {
    return ResponseEntity.ok()
        .contentType(MARKDOWN)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename(fileName).build().toString())
        .body(body);
  }
}
