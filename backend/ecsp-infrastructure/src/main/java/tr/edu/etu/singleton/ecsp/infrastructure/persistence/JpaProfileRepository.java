package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.ApplicationHeader;
import tr.edu.etu.singleton.ecsp.port.OfficialScore;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.port.RankingEntry;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.ProfileRepository; Adaptee: Jakarta Persistence / Hibernate. */
@Component
public final class JpaProfileRepository implements ProfileRepository {
  private static final String RANKING =
      "select new tr.edu.etu.singleton.ecsp.infrastructure.persistence.RankingProjection(a.id,"
          + " a.postingId, a.status, a.failedStage, a.failureCode, a.reviewReasons,"
          + " a.screeningAttempted, a.extractionMethod, a.ocrConfidence, a.officialRunId,"
          + " a.createdAt, a.updatedAt, cp.runId, cp.scoreValue, cp.strategyName, cp.knockedOut,"
          + " cp.summary, r.runNumber, r.strategyConfigJson, r.finishedAt) from ApplicationEntity a"
          + " left join CandidateProfileEntity cp on cp.runId = a.officialRunId left join"
          + " ScreeningRunEntity r on r.id = a.officialRunId where a.postingId = :p order by a.id";

  private final EntityManager em;
  private final DomainJson json;

  public JpaProfileRepository(EntityManager em, DomainJson json) {
    this.em = Objects.requireNonNull(em);
    this.json = Objects.requireNonNull(json);
  }

  @Override
  public void save(RunId runId, CandidateProfile profile) {
    ScreeningRunEntity run = em.find(ScreeningRunEntity.class, runId.value());
    if (run == null || run.applicationId != profile.id().value())
      throw new IllegalStateException(
          "ERR-INVARIANT ProfileRepository.save: run of another application");
    if (em.find(CandidateProfileEntity.class, runId.value()) != null)
      throw new IllegalStateException(
          "ERR-INVARIANT ProfileRepository.save: profile of run " + runId.value() + " exists");
    CandidateProfileEntity e = new CandidateProfileEntity();
    e.runId = runId.value();
    e.applicationId = profile.id().value();
    e.scoreValue = profile.score().value();
    e.strategyName = profile.score().strategyName();
    e.knockedOut = profile.score().knockedOut();
    e.summary = profile.justification().summary();
    e.profileJson = json.writeProfile(profile);
    em.persist(e);
  }

  @Override
  public Optional<CandidateProfile> profileOf(RunId runId) {
    CandidateProfileEntity e = em.find(CandidateProfileEntity.class, runId.value());
    if (e == null) return Optional.empty();
    CandidateProfile p;
    try {
      p = json.readProfile(e.profileJson); // ERR-PROFILE-CORRUPT on any defect
    } catch (IllegalStateException ex) {
      throw PersistenceLog.decodeFailed("candidate_profile", e.runId, DomainJson.PROFILE_CORRUPT);
    }
    if (p.id().value() != e.applicationId
        || p.score().value() != e.scoreValue) // denormalized columns must agree
    throw PersistenceLog.decodeFailed("candidate_profile", e.runId, DomainJson.PROFILE_CORRUPT);
    return Optional.of(p);
  }

  @Override
  public List<RankingEntry> rankingEntries(PostingId postingId) {
    return em
        .createQuery(RANKING, RankingProjection.class)
        .setParameter("p", postingId.value())
        .getResultList()
        .stream()
        .map(this::toEntry)
        .toList();
  }

  private RankingEntry toEntry(RankingProjection r) {
    try {
      ApplicationHeader h =
          new ApplicationHeader(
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
      OfficialScore score =
          r.profileRunId() == null
              ? null
              : new OfficialScore(
                  new RunId(r.profileRunId()),
                  r.runNumber(),
                  r.scoreValue(),
                  r.strategyName(),
                  json.readStrategyConfig(r.runStrategyConfigJson()),
                  r.summary(),
                  r.knockedOut(),
                  r.runFinishedAt());
      return new RankingEntry(h, score);
    } catch (RuntimeException ex) {
      throw PersistenceLog.decodeFailed("application", r.id(), DomainJson.STORE_CORRUPT);
    }
  }
}
