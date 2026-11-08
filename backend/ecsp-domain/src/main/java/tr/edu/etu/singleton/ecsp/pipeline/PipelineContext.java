package tr.edu.etu.singleton.ecsp.pipeline;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.history.AuditTrail;
import tr.edu.etu.singleton.ecsp.history.SandboxTrail;
import tr.edu.etu.singleton.ecsp.history.ScreeningHistory;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;

/** Pattern: Audited Step (AuditContext) - PAT-09 */
public final class PipelineContext {

  /** What a context may run (DEC-PIPE-02): from in [minFrom, maxFrom], {@code to <= maxTo}, {@code from <= to}. */
  enum Kind {
    IMPORT(Stage.PARSING, Stage.PARSING, Stage.ANONYMIZATION), // UC-01, stages 1-2 only
    RUN(
        Stage.SKILL_EXTRACTION,
        Stage.JUSTIFICATION,
        Stage.JUSTIFICATION), // UC-02 INITIAL / RETRY, UC-03 RESCORE
    WHAT_IF(
        Stage.SCORING, Stage.JUSTIFICATION, Stage.JUSTIFICATION); // UC-04 step 7, never stages 1-4
    private final Stage minFrom, maxFrom, maxTo;

    Kind(Stage minFrom, Stage maxFrom, Stage maxTo) {
      this.minFrom = minFrom;
      this.maxFrom = maxFrom;
      this.maxTo = maxTo;
    }

    boolean admits(Stage from, Stage to) {
      return from.isPipelineStage()
          && to.isPipelineStage()
          && from.compareTo(minFrom) >= 0
          && from.compareTo(maxFrom) <= 0
          && to.compareTo(maxTo) <= 0
          && from.compareTo(to) <= 0;
    }
  }

  private final Kind kind;
  private final ApplicationId applicationId;
  private final JobPosting posting; // for WHAT_IF: the in-memory variant posting
  private final CandidateProfileBuilder builder;
  private final AuditTrail history;
  private final SourceDocument source; // nullable: IMPORT only (J-13: field, Optional accessor)
  private final PipelineEventPublisher events;
  private PrivacyScope privacyScope; // IMPORT: null until issueReceipt (DEC-PIPE-03); else fixed
  private List<RedactionSpan>
      redactions; // IMPORT: null until recordRedactions (DEC-ANON-25); else unused
  private PipelineFailure failure; // null = not failed
  private final Set<ReviewFlag> reviewFlags =
      new LinkedHashSet<>(); // insertion order, duplicates ignored
  private boolean started; // single use (DEC-PIPE-01)

  private PipelineContext(
      Kind kind,
      ApplicationId applicationId,
      JobPosting posting,
      CandidateProfileBuilder builder,
      AuditTrail history,
      SourceDocument source,
      PrivacyScope privacyScope,
      PipelineEventPublisher events) {
    this.kind = Objects.requireNonNull(kind);
    this.applicationId = Objects.requireNonNull(applicationId, "applicationId");
    this.posting = Objects.requireNonNull(posting, "posting");
    this.builder = Objects.requireNonNull(builder, "builder");
    this.history = Objects.requireNonNull(history, "history");
    this.source = source;
    this.privacyScope = privacyScope;
    this.events = Objects.requireNonNull(events, "events");
    if (privacyScope != null && !privacyScope.owner().equals(applicationId))
      throw new IllegalArgumentException(
          "ERR-PII-PROVENANCE"); // a scope belongs to exactly one application
  }

  /** UC-01: stages 1-2 on a fresh INITIAL trail; no privacy scope yet (the receipt is issued by stage 2). */
  public static PipelineContext forImport(
      ApplicationId applicationId,
      JobPosting posting,
      CandidateProfileBuilder builder,
      ScreeningHistory history,
      SourceDocument source,
      PipelineEventPublisher events) {
    Objects.requireNonNull(source, "source");
    if (!history.snapshots().isEmpty() || !history.records().isEmpty())
      throw new IllegalArgumentException(
          "ERR-CONTEXT-STATE"); // an import starts an empty INITIAL trail
    return new PipelineContext(
        Kind.IMPORT, applicationId, posting, builder, history, source, null, events);
  }

  /** UC-02 (INITIAL continuation, RETRY) and UC-03 (RESCORE): the run's writable ScreeningHistory (7.4.2), stored privacy scope, job publisher. */
  public static PipelineContext forRun(
      ApplicationId applicationId,
      JobPosting posting,
      CandidateProfileBuilder builder,
      ScreeningHistory history,
      PrivacyScope privacyScope,
      PipelineEventPublisher events) {
    Objects.requireNonNull(privacyScope, "privacyScope");
    return new PipelineContext(
        Kind.RUN, applicationId, posting, builder, history, null, privacyScope, events);
  }

  /** UC-04 what-if (PAT-09 Sandboxed variant): scratch trail only (the type admits no ScreeningHistory); same model as every run (DEC-LLM-MODEL). */
  public static PipelineContext forWhatIf(
      ApplicationId applicationId,
      JobPosting variantPosting,
      CandidateProfileBuilder builder,
      SandboxTrail trail,
      PrivacyScope privacyScope,
      PipelineEventPublisher events) {
    Objects.requireNonNull(privacyScope, "privacyScope");
    return new PipelineContext(
        Kind.WHAT_IF, applicationId, variantPosting, builder, trail, null, privacyScope, events);
  }

  // ---- read side (filters, receivers, sandbox) ----
  public ApplicationId applicationId() {
    return applicationId;
  }

  public JobPosting posting() {
    return posting;
  }

  public CandidateProfileBuilder builder() {
    return builder;
  }

  public AuditTrail history() {
    return history;
  }

  public Optional<SourceDocument> source() {
    return Optional.ofNullable(source);
  }

  public PipelineEventPublisher events() {
    return events;
  }

  public boolean isFailed() {
    return failure != null;
  }

  public Optional<PipelineFailure> failure() {
    return Optional.ofNullable(failure);
  }

  /** PAT-21 scope (owner + receipt + clearance). On an import context it exists only after stage 2 issued the receipt. */
  public PrivacyScope privacyScope() {
    if (privacyScope == null) throw new IllegalStateException("ERR-STAGE-PRECONDITION");
    return privacyScope;
  }

  /** Delegating convenience accessor for the receipt (DEC-PAT-20). */
  public PiiFingerprints piiFingerprints() {
    return privacyScope().receipt();
  }

  /** Redaction spans with detector provenance of stage 2 (DEC-ANON-25); [] before stage 2 and on non-import contexts. */
  public List<RedactionSpan> redactions() {
    return redactions == null ? List.of() : redactions;
  }

  /** Distinct reasons in enum order (input of ApplicationLifecycle.importFinished / screeningFailed, section 13). */
  public Set<ReviewReason> reviewReasons() {
    EnumSet<ReviewReason> reasons = EnumSet.noneOf(ReviewReason.class);
    reviewFlags.forEach(f -> reasons.add(f.reason()));
    return Collections.unmodifiableSet(reasons);
  }

  /** Reason + detail in the order raised (persistence of details: section 13/14). */
  public List<ReviewFlag> reviewFlags() {
    return List.copyOf(reviewFlags);
  }

  // ---- write side ----
  /** Raised by filters (stage 1-2 review conditions) and by the template (PII guard block). Not a failure (4.16 rule 3). */
  public void flagForReview(ReviewReason reason, String detail) {
    reviewFlags.add(new ReviewFlag(reason, detail));
  }

  /** DEC-PIPE-03: called once by AnonymizationFilter on an import context; returns the scope for PrivacyGate.inspect. */
  public PrivacyScope issueReceipt(PiiFingerprints receipt) {
    Objects.requireNonNull(receipt, "receipt");
    if (kind != Kind.IMPORT || privacyScope != null)
      throw new IllegalStateException("ERR-CONTEXT-STATE");
    privacyScope = new PrivacyScope(applicationId, receipt, Clearance.none());
    return privacyScope;
  }

  /** DEC-ANON-25: called once by AnonymizationFilter on an import context; the importer persists the list (13, 14). */
  public void recordRedactions(List<RedactionSpan> spans) {
    Objects.requireNonNull(spans, "redactions");
    if (kind != Kind.IMPORT || redactions != null)
      throw new IllegalStateException("ERR-CONTEXT-STATE");
    redactions = List.copyOf(spans);
  }

  /** Only the template calls this (DEC-PIPE-04). Fail-stop: a context fails at most once. */
  void markFailed(PipelineFailure f) {
    Objects.requireNonNull(f, "failure");
    if (failure != null) throw new IllegalStateException("ERR-CONTEXT-STATE");
    failure = f;
  }

  /** Only ScreeningPipeline calls these (DEC-PIPE-01, DEC-PIPE-02). */
  boolean admits(Stage from, Stage to) {
    return kind.admits(from, to);
  }

  void beginRun() {
    if (started) throw new IllegalStateException("ERR-CONTEXT-STATE");
    started = true;
  }

  /** J-12: the context holds the builder and the upload; print ids and flags only. */
  @Override
  public String toString() {
    return "PipelineContext["
        + kind
        + ", "
        + applicationId.displayId()
        + ", failed="
        + (failure != null)
        + ", reviewFlags="
        + reviewFlags.size()
        + "]";
  }
}
