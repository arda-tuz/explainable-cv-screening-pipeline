package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.anonymization.Clearance;
import tr.edu.etu.singleton.ecsp.anonymization.PiiFingerprints;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationState;
import tr.edu.etu.singleton.ecsp.lifecycle.TerminalState;
import tr.edu.etu.singleton.ecsp.port.ApplicationHeader;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.DuplicateDocumentException;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.ApplicationRepository; Adaptee: Jakarta Persistence / Hibernate. */
@Component
public final class JpaApplicationRepository implements ApplicationRepository {
  private static final Set<String> KEEP_CODE =
      Set.of("LLM_UNAVAILABLE", "LLM_INVALID_OUTPUT", "STAGE_FAILED", "REJECTED_UNPARSEABLE");
  private static final Set<String> IMPORT_FAILED =
      Set.of("STAGE_FAILED", "REJECTED_UNPARSEABLE"); // W5, with no CV stored
  private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
  private static final String HEADER =
      "select new tr.edu.etu.singleton.ecsp.infrastructure.persistence.HeaderRow(a.id, a.postingId,"
          + " a.status, a.failedStage, a.failureCode, a.reviewReasons, a.screeningAttempted,"
          + " a.extractionMethod, a.ocrConfidence, a.officialRunId, a.createdAt, a.updatedAt) from"
          + " ApplicationEntity a ";

  private final EntityManager em;
  private final DomainJson json;
  private final Clock clock;

  public JpaApplicationRepository(
      EntityManager em, DomainJson json, @Qualifier("ecspClock") Clock clock) {
    this.em = Objects.requireNonNull(em);
    this.json = Objects.requireNonNull(json);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public ApplicationId insertReceived(PostingId postingId, String sourceSha256) {
    if (sourceSha256 == null || !SHA256.matcher(sourceSha256).matches())
      throw new IllegalArgumentException(
          "ERR-INVARIANT ApplicationRepository.insertReceived: source hash");
    ApplicationEntity e = new ApplicationEntity();
    e.id = Sequences.next(em, "application_seq");
    e.postingId = postingId.value();
    e.status = ApplicationStatus.RECEIVED.name();
    e.reviewReasons = json.writeReviewReasons(Set.of());
    e.screeningAttempted = false;
    e.acknowledgedPiiKeys = json.writeSortedStrings(Set.of());
    e.sourceSha256 = sourceSha256;
    e.createdAt = e.updatedAt = clock.instant();
    em.persist(e);
    try {
      em.flush(); // the unique key is checked now, not at commit
    } catch (PersistenceException ex) {
      if (violates(ex, "UQ_APPLICATION_SOURCE")) throw new DuplicateDocumentException();
      throw ex;
    }
    return new ApplicationId(e.id);
  }

  @Override
  public Optional<ApplicationId> findBySourceHash(PostingId postingId, String sourceSha256) {
    return em.createQuery(
            "select a.id from ApplicationEntity a where a.postingId = :p and a.sourceSha256 = :h",
            Long.class)
        .setParameter("p", postingId.value())
        .setParameter("h", sourceSha256)
        .getResultStream()
        .findFirst()
        .map(ApplicationId::new);
  }

  @Override
  public int releaseScoredSourceHashes(PostingId postingId) {
    return em.createQuery(
            "update ApplicationEntity a set a.sourceSha256 = null where a.postingId = :p and"
                + " a.status = :s")
        .setParameter("p", postingId.value())
        .setParameter("s", ApplicationStatus.SCORED.name())
        .executeUpdate();
  }

  /** True if the cause chain names the given constraint (H2 reports upper-case names) [verify at scaffold: Hibernate 7 type]. */
  private static boolean violates(Throwable ex, String constraint) {
    for (Throwable t = ex; t != null; t = t.getCause())
      if (t instanceof org.hibernate.exception.ConstraintViolationException c
          && c.getConstraintName() != null
          && c.getConstraintName().toUpperCase(Locale.ROOT).contains(constraint)) return true;
    return false;
  }

  @Override
  public Optional<ApplicationRecord> find(ApplicationId id) {
    ApplicationEntity e = em.find(ApplicationEntity.class, id.value());
    return e == null ? Optional.empty() : Optional.of(toRecord(e));
  }

  @Override
  public List<ApplicationHeader> headers(PostingId postingId, Set<ApplicationStatus> statuses) {
    TypedQuery<HeaderRow> q =
        statuses.isEmpty()
            ? em.createQuery(HEADER + "where a.postingId = :p order by a.id", HeaderRow.class)
            : em.createQuery(
                    HEADER + "where a.postingId = :p and a.status in :s order by a.id",
                    HeaderRow.class)
                .setParameter("s", statuses.stream().map(Enum::name).toList());
    return q.setParameter("p", postingId.value()).getResultList().stream()
        .map(this::toHeader)
        .toList();
  }

  @Override
  public List<ApplicationLifecycle> lifecycles(PostingId postingId, List<ApplicationId> ids) {
    Set<ApplicationId> wanted = Set.copyOf(ids);
    return headers(postingId, Set.of()).stream()
        .filter(h -> wanted.isEmpty() || wanted.contains(h.id()))
        .map(ApplicationHeader::lifecycle)
        .toList();
  }

  @Override
  public List<ApplicationId> idsWithStatus(ApplicationStatus status) {
    return em
        .createQuery(
            "select a.id from ApplicationEntity a where a.status = :s order by a.id", Long.class)
        .setParameter("s", status.name())
        .getResultList()
        .stream()
        .map(ApplicationId::new)
        .toList();
  }

  @Override
  public void saveAnonymization(
      ApplicationId id, AnonymizedCv cv, PiiFingerprints receipt, List<RedactionSpan> redactions) {
    ApplicationEntity e = managed(id);
    if (e.anonymizedCvJson != null)
      throw new IllegalStateException(
          "ERR-INVARIANT ApplicationRepository.saveAnonymization: CV already stored");
    writeCv(e, cv, receipt, redactions);
    e.updatedAt = clock.instant();
  }

  @Override
  public void saveReview(
      ApplicationId id,
      AnonymizedCv cv,
      PiiFingerprints receipt,
      List<RedactionSpan> redactions,
      Clearance clearance) {
    ApplicationEntity e = managed(id);
    if (e.anonymizedCvJson == null)
      throw new IllegalStateException(
          "ERR-INVARIANT ApplicationRepository.saveReview: no CV to review");
    writeCv(e, cv, receipt, redactions);
    e.acknowledgedPiiKeys = json.writeSortedStrings(clearance.acknowledgedKeys());
    e.updatedAt = clock.instant();
  }

  @Override
  public void saveLifecycle(ApplicationLifecycle lifecycle, PipelineFailure cause) {
    ApplicationEntity e = managed(lifecycle.id());
    ApplicationState state = lifecycle.state();
    if (cause != null && cause.status() != state.status()) // W0
    throw new IllegalStateException(
          "ERR-INVARIANT ApplicationRepository.saveLifecycle: cause does not match the new status");
    e.status = state.status().name(); // W1
    e.reviewReasons = json.writeReviewReasons(state.reviewReasons());
    e.screeningAttempted = state.screeningAttempted();
    if (cause != null) e.failureCode = cause.errorCode(); // W2
    else if (!KEEP_CODE.contains(e.status)) e.failureCode = null;
    if (state instanceof TerminalState t) { // W3
      if (t.status() == ApplicationStatus.STAGE_FAILED && cause != null)
        e.failedStage = cause.stage().name();
    } else {
      e.failedStage = state.failedStage().map(Stage::name).orElse(null);
    }
    e.updatedAt = clock.instant(); // W4
    if (e.anonymizedCvJson == null && IMPORT_FAILED.contains(e.status))
      e.sourceSha256 = null; // W5 (DEC-DB-16)
  }

  private ApplicationEntity managed(ApplicationId id) {
    ApplicationEntity e = em.find(ApplicationEntity.class, id.value());
    if (e == null)
      throw new IllegalStateException(
          "ERR-INVARIANT ApplicationRepository: no row " + id.displayId());
    return e;
  }

  private void writeCv(
      ApplicationEntity e,
      AnonymizedCv cv,
      PiiFingerprints receipt,
      List<RedactionSpan> redactions) {
    e.anonymizedCvJson = json.writeAnonymizedCv(cv);
    e.piiFingerprintsJson = json.writeSortedStrings(receipt.digests());
    e.redactionsJson = json.writeRedactions(redactions); // DEC-ANON-25, same statement as the CV
    e.extractionMethod = cv.method().name();
    e.ocrConfidence = cv.ocrConfidence();
  }

  private ApplicationRecord toRecord(ApplicationEntity e) {
    try {
      AnonymizedCv cv =
          e.anonymizedCvJson == null ? null : json.readAnonymizedCv(e.anonymizedCvJson);
      PiiFingerprints receipt =
          e.piiFingerprintsJson == null
              ? null
              : new PiiFingerprints(json.readSortedStrings(e.piiFingerprintsJson));
      List<RedactionSpan> redactions =
          e.redactionsJson == null ? List.of() : json.readRedactions(e.redactionsJson);
      SortedSet<String> keys = json.readSortedStrings(e.acknowledgedPiiKeys);
      Clearance clearance =
          keys.isEmpty()
              ? Clearance.none()
              : Clearance.confirmedByReviewer(keys); // ArchUnit A35 allows this call
      return new ApplicationRecord(
          new ApplicationId(e.id),
          new PostingId(e.postingId),
          ApplicationStatus.valueOf(e.status),
          e.failedStage == null ? null : Stage.valueOf(e.failedStage),
          json.readReviewReasons(e.reviewReasons),
          e.screeningAttempted,
          cv,
          receipt,
          clearance,
          e.failureCode,
          e.officialRunId == null ? null : new RunId(e.officialRunId),
          e.createdAt,
          e.updatedAt,
          redactions);
    } catch (RuntimeException ex) {
      throw PersistenceLog.decodeFailed("application", e.id, DomainJson.STORE_CORRUPT);
    }
  }

  private ApplicationHeader toHeader(HeaderRow r) {
    try {
      return new ApplicationHeader(
          new ApplicationId(r.id()),
          new PostingId(r.postingId()),
          ApplicationStatus.valueOf(r.status()),
          r.failedStage() == null ? null : Stage.valueOf(r.failedStage()),
          r.failureCode(),
          json.readReviewReasons(r.reviewReasons()),
          r.screeningAttempted(),
          r.extractionMethod() == null ? null : ExtractionMethod.valueOf(r.extractionMethod()),
          r.ocrConfidence(),
          r.officialRunId() == null ? null : new RunId(r.officialRunId()),
          r.createdAt(),
          r.updatedAt());
    } catch (RuntimeException ex) {
      throw PersistenceLog.decodeFailed("application", r.id(), DomainJson.STORE_CORRUPT);
    }
  }
}
