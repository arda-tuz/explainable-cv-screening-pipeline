package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.anonymization.AnonymizationResult;
import tr.edu.etu.singleton.ecsp.anonymization.Anonymizer;
import tr.edu.etu.singleton.ecsp.anonymization.GateOutcome;
import tr.edu.etu.singleton.ecsp.anonymization.Inspection;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.pipeline.AbstractPipelineFilter;
import tr.edu.etu.singleton.ecsp.pipeline.InputValidationException;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.StageOutput;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;

/** Pattern: Template Method (ConcreteClass) - PAT-01; Audited Step (ConcreteStep) - PAT-09 */
public final class AnonymizationFilter extends AbstractPipelineFilter {

  public static final String RESIDUAL_PII = "RESIDUAL_PII_AFTER_PASS";

  /** Gate outcome BLOCK: a known value survived redaction (DEC-ANON-23); raised in addition to RESIDUAL_PII. */
  public static final String KNOWN_VALUE_SURVIVED = "KNOWN_VALUE_SURVIVED";

  private final Anonymizer
      anonymizer; // Sanitizer of PAT-21 over the detector ensemble (PiiDetector Strategy, rule
  // Composite PAT-15), section 9
  private final PrivacyGate gate; // the one source inspection (PAT-21 rule 2, DEC-PAT-46)

  public AnonymizationFilter(Clock clock, Anonymizer anonymizer, PrivacyGate gate) {
    super(clock);
    this.anonymizer = Objects.requireNonNull(anonymizer);
    this.gate = Objects.requireNonNull(gate);
  }

  @Override
  public Stage stage() {
    return Stage.ANONYMIZATION;
  }

  @Override
  protected void validateInput(PipelineContext ctx) {
    if (!ctx.builder().hasExtractedText())
      throw new InputValidationException("ERR-STAGE-PRECONDITION", stage());
  }

  @Override
  protected StageOutput doProcess(PipelineContext ctx) {
    AnonymizationResult result =
        anonymizer.anonymize(ctx.builder().extractedText()); // local Java only (FR-01.4, AD-3)
    ctx.builder().withAnonymizedCv(result.cv()); // drops the raw ExtractedText (FR-01.5)
    ctx.recordRedactions(result.redactions()); // DEC-ANON-25: persisted by the importer (13, 14)
    PrivacyScope scope =
        ctx.issueReceipt(result.fingerprints()); // DEC-PIPE-03: owner + receipt + Clearance.none()
    result
        .uncertainties()
        .forEach(
            u -> ctx.flagForReview(ReviewReason.ANONYMIZATION_UNCERTAIN, u)); // 8a, ruling N-12
    Inspection inspection =
        gate.inspect(scope, result.cv()); // independent re-scan (section 9, 9.22.8)
    int findings =
        switch (inspection) {
          case Inspection.Clean c -> {
            // the gate's own NER pass did not run (a timeout after the anonymizer's pass ran):
            // never a silent PASS
            if (!c.notRun().isEmpty()
                && !result.uncertainties().contains(AnonymizationResult.DETECTOR_UNAVAILABLE))
              ctx.flagForReview(
                  ReviewReason.ANONYMIZATION_UNCERTAIN, AnonymizationResult.DETECTOR_UNAVAILABLE);
            yield 0;
          }
          case Inspection.Quarantined q -> {
            ctx.flagForReview(
                ReviewReason.ANONYMIZATION_UNCERTAIN,
                RESIDUAL_PII); // 8a: excluded from LLM until confirmed
            if (q.blocks())
              ctx.flagForReview(
                  ReviewReason.ANONYMIZATION_UNCERTAIN, KNOWN_VALUE_SURVIVED); // BLOCK, DEC-ANON-23
            yield q.findings().size();
          }
        };
    GateOutcome outcome =
        inspection.outcome() == GateOutcome.PASS && !result.uncertainties().isEmpty()
            ? GateOutcome.NEEDS_REVIEW
            : inspection.outcome(); // PASS needs Clean AND no uncertainty (9.22.8)
    return StageOutput.facts(facts(result, findings, outcome, ctx));
  }

  private static Map<String, String> facts(
      AnonymizationResult result, int findings, GateOutcome outcome, PipelineContext ctx) {
    AnonymizedCv cv = result.cv();
    int uncertainties = result.uncertainties().size();
    return StageFacts.create()
        .put("replacements", cv.totalReplacements())
        .put(
            "replacementCounts",
            cv.replacementCounts().entrySet().stream()
                .map(e -> e.getKey().name() + "=" + e.getValue())
                .collect(Collectors.joining(",")))
        .put("imagesRemoved", cv.imagesRemoved())
        .put("uncertainties", uncertainties)
        .put("findings", findings)
        .put("gateOutcome", outcome.name()) // PASS | NEEDS_REVIEW | BLOCK (5.12 GateOutcome)
        .put("redactionSpans", result.redactions().size())
        .putList(
            "detectors",
            result.detectorsRun()) // DEC-ANON-ENSEMBLE provenance: detector ids that ran
        .putList(
            "reviewDetail",
            ctx.reviewFlags().stream()
                .filter(f -> f.reason() == ReviewReason.ANONYMIZATION_UNCERTAIN)
                .map(f -> f.detail())
                .toList())
        .build();
  }
}
