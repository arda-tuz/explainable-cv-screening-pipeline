package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractPipelineFilter;
import tr.edu.etu.singleton.ecsp.pipeline.InputValidationException;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.StageFailure;
import tr.edu.etu.singleton.ecsp.pipeline.StageOutput;
import tr.edu.etu.singleton.ecsp.pipeline.UnparseableDocumentException;
import tr.edu.etu.singleton.ecsp.port.OcrFailedException;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;
import tr.edu.etu.singleton.ecsp.port.TextExtractor;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;

/** Pattern: Template Method (ConcreteClass) - PAT-01; Audited Step (ConcreteStep) - PAT-09 */
public final class ParsingFilter extends AbstractPipelineFilter {

  /** Message of the extractors' UncheckedIOException when the text exceeds MAX_EXTRACT_CHARS (section 8.16). */
  static final String TEXT_TOO_LONG = "ERR-UPLOAD-TEXT-TOO-LONG";

  private final TextExtractor
      extractor; // TextExtractorFactory: PDF (page chain) | DOCX, ODT (TikaOfficeTextExtractor)
  // (section 8)
  private final OcrGate gate; // DEC-OCR-GATE (6.9.1)

  public ParsingFilter(Clock clock, TextExtractor extractor, OcrGate gate) {
    super(clock);
    this.extractor = Objects.requireNonNull(extractor);
    this.gate = Objects.requireNonNull(gate);
  }

  @Override
  public Stage stage() {
    return Stage.PARSING;
  }

  @Override
  protected void validateInput(PipelineContext ctx) {
    if (ctx.source().isEmpty()
        || ctx.builder().hasExtractedText()
        || ctx.builder().hasAnonymizedCv())
      throw new InputValidationException("ERR-STAGE-PRECONDITION", stage());
  }

  @Override
  protected StageOutput doProcess(PipelineContext ctx) {
    SourceDocument document = ctx.source().orElseThrow();
    ExtractedText text =
        extractor.extract(document); // OcrFailedException / UncheckedIOException -> onError
    OcrGate.Verdict verdict = gate.assess(text);
    switch (verdict) {
      case OcrGate.Verdict.Reject r ->
          throw new UnparseableDocumentException(r.errorCode()); // 5b: nothing enters the builder
      case OcrGate.Verdict.Pass p ->
          p.reviewDetails()
              .forEach(
                  d ->
                      ctx.flagForReview(
                          ReviewReason.OCR_LOW_CONFIDENCE, d)); // 5a: a flag, not a failure
    }
    ctx.builder().withExtractedText(text); // raw text lives only until stage 2 (FR-01.5)
    return StageOutput.facts(facts(text, verdict));
  }

  /** First real use of the onError hook (DEC-PAT-37); no catch inside doProcess (PAT-01 pitfall 4). */
  @Override
  protected StageFailure onError(RuntimeException e) {
    if (e instanceof OcrFailedException o) // Proxy / Adapter failure vocabulary (PAT-17)
    return new StageFailure(
          ApplicationStatus.REJECTED_UNPARSEABLE,
          o.errorCode()); // ERR-OCR-TIMEOUT | -FAILED | -INTERRUPTED
    if (e
        instanceof
        UncheckedIOException u) // extractor contract (section 8): unreadable after intake
    return new StageFailure(
          ApplicationStatus.REJECTED_UNPARSEABLE,
          TEXT_TOO_LONG.equals(u.getMessage())
              ? TEXT_TOO_LONG
              : "ERR-DOCUMENT-UNREADABLE"); // the only two messages
    return super.onError(e);
  }

  private static Map<String, String> facts(ExtractedText t, OcrGate.Verdict verdict) {
    StageFacts f =
        StageFacts.create()
            .put("method", t.method())
            .put("pages", t.pageCount())
            .put(
                "pagesTextLayer",
                t.pages().stream()
                    .filter(p -> p.method() == ExtractionMethod.PDF_TEXT_LAYER)
                    .count())
            .put("pagesOcr", t.ocrPages().size())
            .put("pagesEmpty", t.pages().stream().filter(p -> p.text().isBlank()).count())
            .put("letters", t.letterCount())
            .put("imageCount", t.imageCount())
            .putList("sections", t.sections().keySet().stream().map(SectionType::name).toList());
    if (t.ocrConfidence() != null) f.putDecimal("ocrConfidence", t.ocrConfidence());
    if (verdict instanceof OcrGate.Verdict.Pass p) f.putList("reviewDetail", p.reviewDetails());
    return f.build();
  }
}
