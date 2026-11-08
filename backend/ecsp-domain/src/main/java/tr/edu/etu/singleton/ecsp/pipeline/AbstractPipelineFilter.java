package tr.edu.etu.singleton.ecsp.pipeline;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmInvalidOutputException;
import tr.edu.etu.singleton.ecsp.port.LlmTransientException;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;
import tr.edu.etu.singleton.ecsp.port.PiiLeakBlockedException;

/**
 * Pattern: Template Method (AbstractClass) - PAT-01; Audited Step (AuditedStep) - PAT-09
 *
 * <p>Teaching points (4.5, 4.25): the Hollywood principle, {@code process} calls the subclass and
 * never the other way round; {@code validateInput} and {@code onError} are hooks with defaults,
 * {@code stage} and {@code doProcess} are primitive operations. {@code final} protects the
 * algorithm from subclasses and the sealed {@code PipelineFilter} protects it from implementers who
 * would go around the class, so every stage takes its snapshot and writes its record the same way.
 * The failure mapping is an exhaustive pattern switch over the sealed {@code LlmException}, not an
 * ordered catch ladder, and only {@code RuntimeException} is caught: an {@code Error} stops the job.
 */
public abstract non-sealed class AbstractPipelineFilter implements PipelineFilter {

  private final Clock clock;

  protected AbstractPipelineFilter(Clock clock) {
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public abstract Stage stage(); // primitive operation

  /** Template method: fixed order; cannot be overridden; every failure is recorded the same way. */
  @Override
  public final void process(PipelineContext ctx) {
    Instant start = clock.instant();
    try {
      validateInput(ctx); // hook
      ctx.history().saveBefore(stage(), ctx.builder().createMemento(stage())); // Memento (PAT-04)
      StageOutput out = doProcess(ctx); // primitive operation
      Instant end = clock.instant(); // one read: duration end == finishedAt
      ctx.history()
          .record(
              StageRecord.completed(
                  stage(),
                  out.llmCalls(),
                  out.facts(),
                  Duration.between(start, end),
                  end)); // kernel types only (DEC-PAT-36)
    } catch (RuntimeException e) { // never Throwable: an Error stops the job
      Failure f = classify(e);
      Instant end = clock.instant();
      f.review().ifPresent(r -> ctx.flagForReview(r, f.errorCode()));
      ctx.markFailed(
          PipelineFailure.of(stage(), f.status(), f.errorCode())); // fail-stop; message null (J-9)
      ctx.history()
          .record(
              StageRecord.failed(
                  stage(),
                  f.status(),
                  f.errorCode(),
                  Duration.between(start, end),
                  end,
                  f.attempts()));
    }
  }

  protected void validateInput(PipelineContext ctx) {} // hook

  protected abstract StageOutput doProcess(PipelineContext ctx); // primitive operation

  /** Hook: status AND code for failures no other branch knows (DEC-PAT-37). Never NEEDS_REVIEW. */
  protected StageFailure onError(RuntimeException e) {
    return StageFailure.DEFAULT;
  }

  /** The injected clock, for filters that derive values from "now" (SkillExtractionFilter: reference month). */
  protected final Clock clock() {
    return clock;
  }

  /** The status mapping of 6.6.3 as two switches: inner exhaustive (sealed LlmException), outer dominance-checked. */
  private Failure classify(RuntimeException e) {
    return switch (e) {
      case LlmException llm ->
          switch (llm) { // no default: compiler-checked
            case LlmUnavailableException u ->
                Failure.of(ApplicationStatus.LLM_UNAVAILABLE, u.errorCode(), u.attempts());
            case LlmTransientException t ->
                Failure.of(ApplicationStatus.LLM_UNAVAILABLE, "ERR-LLM-UNAVAILABLE", t.attempts());
            case LlmInvalidOutputException i ->
                Failure.of(ApplicationStatus.LLM_INVALID_OUTPUT, i.errorCode(), i.attempts());
            case PiiLeakBlockedException p ->
                Failure.needsReview(ReviewReason.PII_BLOCKED_BY_GUARD, p.errorCode(), p.attempts());
          };
      case ReviewRequiredException r -> Failure.needsReview(r.reason(), r.errorCode(), List.of());
      case PipelineException p -> Failure.of(p.status(), p.errorCode(), List.of());
      default -> {
        StageFailure sf = onError(e);
        yield Failure.of(sf.status(), sf.errorCode(), List.of());
      }
    };
  }

  /** Codes only; e.getMessage() may quote CV text (J-9). reviewOrNull is nullable (J-13). */
  private record Failure(
      ApplicationStatus status,
      String errorCode,
      ReviewReason reviewOrNull,
      List<LlmCallMetadata> attempts) {
    Failure {
      attempts = List.copyOf(attempts);
    }

    Optional<ReviewReason> review() {
      return Optional.ofNullable(reviewOrNull);
    }

    static Failure of(ApplicationStatus s, String code, List<LlmCallMetadata> attempts) {
      return new Failure(s, code, null, attempts);
    }

    static Failure needsReview(ReviewReason r, String code, List<LlmCallMetadata> attempts) {
      return new Failure(ApplicationStatus.NEEDS_REVIEW, code, r, attempts);
    }
  }
}
