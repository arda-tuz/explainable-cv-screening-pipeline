package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import java.time.Instant;

/** JPQL constructor-expression target of the ranking query (DEC-DB-13); profile columns are null for unscored rows. Public: Hibernate instantiates it. */
public record RankingProjection(Long id, Long postingId, String status, String failedStage, String failureCode, String reviewReasons,
                         boolean screeningAttempted, String extractionMethod, Double ocrConfidence,
                         Long officialRunId, Instant createdAt, Instant updatedAt,
                         Long profileRunId, Double scoreValue, String strategyName, Boolean knockedOut, String summary,
                         Integer runNumber, String runStrategyConfigJson, Instant runFinishedAt) { }
