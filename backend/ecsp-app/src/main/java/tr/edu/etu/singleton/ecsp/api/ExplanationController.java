package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tr.edu.etu.singleton.ecsp.application.ScreeningService;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationReport;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.sandbox.WhatIfComparison;

/** UC-04: explanation, explanation export, what-if (15.5.15, 15.5.16, 15.5.18). */
@RestController
@RequestMapping(
    path = "/api/applications/{applicationId}",
    produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Explanation")
public final class ExplanationController {

  private final ScreeningService service;
  private final ErrorTexts texts;

  public ExplanationController(ScreeningService service, ErrorTexts texts) {
    this.service = Objects.requireNonNull(service);
    this.texts = Objects.requireNonNull(texts);
  }

  @GetMapping("/explanation")
  @Operation(
      operationId = "getExplanation",
      summary = "Stage-by-stage explanation of the official run (no LLM call)")
  @ApiErrors({404})
  public ExplanationReportDto getExplanation(@PathVariable String applicationId) {
    ExplanationReport report = service.explain(ApiIds.application(applicationId));
    return ExplanationReportDto.from(report, StrategyLabels.of(service.strategies()), texts);
  }

  @PostMapping(path = "/what-if", consumes = MediaType.APPLICATION_JSON_VALUE)
  @Operation(
      operationId = "runWhatIf",
      summary = "Replay scoring and justification with another strategy; never persisted")
  @ApiErrors({400, 404, 409, 422})
  public WhatIfComparisonDto runWhatIf(
      @PathVariable String applicationId, @Valid @RequestBody WhatIfRequestDto body) {
    WhatIfComparison result = service.whatIf(ApiIds.application(applicationId), body.toCommand());
    return WhatIfComparisonDto.from(result, StrategyLabels.of(service.strategies()), texts);
  }

  @GetMapping(path = "/explanation/export", produces = "text/markdown")
  @Operation(operationId = "exportExplanationMarkdown", summary = "Explanation as Markdown")
  @ApiErrors({404})
  public ResponseEntity<String> exportExplanationMarkdown(@PathVariable String applicationId) {
    ApplicationId id = ApiIds.application(applicationId);
    return PostingController.markdown(
        service.exportExplanationMarkdown(id), "ecsp-explanation-" + id.displayId() + ".md");
  }
}
