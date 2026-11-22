package tr.edu.etu.singleton.ecsp.application;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.application.intake.UploadChecks;
import tr.edu.etu.singleton.ecsp.application.job.ErrorCodes;
import tr.edu.etu.singleton.ecsp.history.OpenedRun;
import tr.edu.etu.singleton.ecsp.history.Runs;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.lifecycle.ReceivedState;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEventPublisher;
import tr.edu.etu.singleton.ecsp.pipeline.ScreeningPipeline;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;
import tr.edu.etu.singleton.ecsp.port.DuplicateDocumentException;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;

/**
 * UC-01 receiver (subsystem of the Facade, 4.9): one file at a time, failure isolated per file (FR-01.6).
 * Units A / pipeline / B / C as in 13.6.1 (DEC-APP-01). Never stores, logs or returns a file name or raw text (FR-01.5).
 */
public final class ApplicationImporter {

  private static final System.Logger LOG = System.getLogger(ApplicationImporter.class.getName());

  private final UploadChecks checks;
  private final ApplicationRepository applications;
  private final HistoryRepository histories;
  private final TransactionRunner tx;
  private final ScreeningPipeline pipeline;
  private final Fingerprinter fingerprinter;
  private final Clock clock;

  /** Signature fixed by 3.5.3. */
  public ApplicationImporter(
      UploadChecks checks,
      ApplicationRepository applications,
      HistoryRepository histories,
      TransactionRunner tx,
      ScreeningPipeline pipeline,
      Fingerprinter fingerprinter,
      Clock clock) {
    this.checks = Objects.requireNonNull(checks);
    this.applications = Objects.requireNonNull(applications);
    this.histories = Objects.requireNonNull(histories);
    this.tx = Objects.requireNonNull(tx);
    this.pipeline = Objects.requireNonNull(pipeline);
    this.fingerprinter = Objects.requireNonNull(fingerprinter);
    this.clock = Objects.requireNonNull(clock);
  }

  /** Called by ScreeningService.importApplications outside any transaction (TX-1). */
  public ImportResult importAll(JobPosting posting, List<UploadedFile> files) {
    Objects.requireNonNull(posting);
    Objects.requireNonNull(files);
    List<ImportItem> items = new ArrayList<>(files.size());
    for (int i = 0; i < files.size(); i++) {
      UploadedFile file = files.get(i);
      try {
        items.add(importOne(i, posting, file));
      } finally {
        file.wipe(); // I6
      }
    }
    ImportResult result = new ImportResult(posting.id(), items);
    LOG.log(
        System.Logger.Level.INFO,
        "event=import.finished postingId="
            + posting.id().value()
            + " files="
            + files.size()
            + " created="
            + result.createdCount()
            + " rejected="
            + result.rejectedCount());
    return result;
  }

  private ImportItem importOne(int index, JobPosting posting, UploadedFile file) {
    return switch (checks.check(file.content(), file.filename(), file.contentType())) { // I1
      case UploadChecks.Rejected r -> {
        LOG.log(
            System.Logger.Level.INFO,
            "event=import.file index=" + index + " outcome=REJECTED code=" + r.errorCode());
        yield ImportItem.rejected(index, r.errorCode()); // 2a: no application
      }
      case UploadChecks.Accepted a -> {
        try {
          yield importAccepted(
              index,
              posting,
              a.document(),
              sourceSha256(file.content())); // I1b (kind = a.document().kind())
        } finally {
          a.document().discard(); // I6
        }
      }
    };
  }

  /** Unit A's result: the opened INITIAL run, or the application that already holds the same file (DEC-APP-15). */
  private record Admission(
      OpenedRun opened /* nullable */, ApplicationId duplicateOf /* nullable */) {}

  private ImportItem importAccepted(
      int index, JobPosting posting, SourceDocument document, String sourceSha256) {
    DocumentKind kind = document.kind(); // reported on every item of this file
    Admission admission;
    try {
      admission =
          tx.inTransaction(
              () -> { // unit A (duplicate guard, then T1)
                Optional<ApplicationId> existing =
                    applications.findBySourceHash(posting.id(), sourceSha256);
                if (existing.isPresent())
                  return new Admission(
                      null, existing.get()); // nothing written, nothing re-screened
                Instant now = clock.instant();
                ApplicationId id = applications.insertReceived(posting.id(), sourceSha256);
                OpenedRun run =
                    Runs.initial(histories.nextRunId(), id, posting.strategyConfig(), now);
                histories.saveRun(run.run());
                histories.makeOfficial(id, run.run().id());
                return new Admission(run, null);
              });
    } catch (DuplicateDocumentException e) { // a concurrent upload of the same file won
      admission = new Admission(null, null);
    } catch (RuntimeException e) { // nothing persisted
      LOG.log(
          System.Logger.Level.ERROR,
          "event=import.file index="
              + index
              + " outcome=NOT_CREATED exception="
              + e.getClass().getName());
      return ImportItem.rejected(index, kind, "ERR-IMPORT-FAILED");
    }
    if (admission.opened() == null) {
      LOG.log(
          System.Logger.Level.INFO,
          "event=import.file index="
              + index
              + " outcome=DUPLICATE existing="
              + (admission.duplicateOf() == null
                  ? "unknown"
                  : admission.duplicateOf().displayId()));
      return ImportItem.duplicate(index, kind, admission.duplicateOf());
    }
    OpenedRun opened = admission.opened();
    ApplicationId id = opened.run().applicationId();
    CandidateProfileBuilder builder = CandidateProfileBuilder.start(id, clock, fingerprinter);
    PipelineContext ctx =
        PipelineContext.forImport(
            id,
            posting,
            builder,
            opened.trail(),
            document,
            PipelineEventPublisher.silent()); // H-6 silent channel
    ImportItem item;
    try {
      pipeline.run(ctx, Stage.PARSING, Stage.ANONYMIZATION); // I3, no transaction
      item = tx.inTransaction(() -> finish(index, kind, id, opened, ctx, builder)); // unit B
    } catch (RuntimeException e) {
      LOG.log(
          System.Logger.Level.ERROR,
          "event=import.persist_failed app="
              + id.displayId()
              + " exception="
              + e.getClass().getName());
      item = compensate(index, kind, id, opened, ErrorCodes.of(e)); // unit C
    }
    LOG.log(
        System.Logger.Level.INFO,
        "event=import.file index="
            + index
            + " app="
            + id.displayId()
            + " status="
            + item.status()
            + " code="
            + item.errorCode());
    return item;
  }

  /** Unit B: T2 / T3 / T4 (5.8.7). */
  private ImportItem finish(
      int index,
      DocumentKind kind,
      ApplicationId id,
      OpenedRun opened,
      PipelineContext ctx,
      CandidateProfileBuilder builder) {
    Instant now = clock.instant();
    histories.save(opened.trail()); // 2 redacted snapshots + 2 records (or fewer)
    ApplicationLifecycle lifecycle = requireRecord(id).lifecycle(); // TX-6
    Optional<PipelineFailure> failure = ctx.failure();
    if (failure.isPresent()) {
      PipelineFailure f = failure.get();
      lifecycle.importFailed(f); // T4: TerminalState(REJECTED_UNPARSEABLE | STAGE_FAILED)
      applications.saveLifecycle(lifecycle, f);
      histories.saveRun(opened.run().finished(f.status(), now));
      return ImportItem.created(index, kind, lifecycle, Set.of(), null, f.errorCode());
    }
    AnonymizedCv cv = builder.anonymizedCv();
    Set<ReviewReason> reasons = ctx.reviewReasons(); // 5a / 8a flags, not failures (6.6)
    applications.saveAnonymization(
        id,
        cv,
        ctx.piiFingerprints(),
        ctx.redactions()); // resume point + receipt (PAT-21) + spans (DEC-ANON-25)
    lifecycle.importFinished(reasons); // T2 or T3
    applications.saveLifecycle(lifecycle, null);
    histories.saveRun(opened.run().finished(lifecycle.status(), now));
    return ImportItem.created(index, kind, lifecycle, reasons, cv, null);
  }

  /** Unit C: the engine or unit B threw; the row is still RECEIVED (unit B rolled back). */
  private ImportItem compensate(
      int index, DocumentKind kind, ApplicationId id, OpenedRun opened, String code) {
    try {
      return tx.inTransaction(
          () -> {
            PipelineFailure f =
                PipelineFailure.of(Stage.PARSING, ApplicationStatus.STAGE_FAILED, code);
            ApplicationLifecycle lifecycle = requireRecord(id).lifecycle();
            lifecycle.importFailed(f); // T4 with a generic cause
            applications.saveLifecycle(lifecycle, f);
            histories.saveRun(
                opened.run().finished(ApplicationStatus.STAGE_FAILED, clock.instant()));
            return ImportItem.created(index, kind, lifecycle, Set.of(), null, code);
          });
    } catch (RuntimeException e) { // row stays RECEIVED; T5 at next start
      LOG.log(
          System.Logger.Level.ERROR,
          "event=import.compensation_failed app="
              + id.displayId()
              + " exception="
              + e.getClass().getName());
      return ImportItem.created(
          index,
          kind,
          new ApplicationLifecycle(id, new ReceivedState()),
          Set.of(),
          null,
          "ERR-IMPORT-INTERRUPTED");
    }
  }

  private ApplicationRecord requireRecord(ApplicationId id) {
    return applications
        .find(id)
        .orElseThrow(() -> new IllegalStateException("ERR-APPLICATION-NOT-FOUND"));
  }

  /** I1b, DEC-APP-15: SHA-256 of the exact upload bytes as 64 lower-case hex characters (JDK only). */
  static String sourceSha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(
          "SHA-256 unavailable", e); // every Java SE platform provides it
    }
  }
}
