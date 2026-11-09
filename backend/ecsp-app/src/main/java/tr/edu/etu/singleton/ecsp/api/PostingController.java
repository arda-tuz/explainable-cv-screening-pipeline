package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;

/** /api/postings: list, create, detail, update, strategy, ranking, export (15.5). Calls only ScreeningService (PAT-05). */
@RestController
@RequestMapping(path = "/api/postings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Postings")
public final class PostingController {

  private final ScreeningService service;

  public PostingController(ScreeningService service) {
    this.service = Objects.requireNonNull(service);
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
}
