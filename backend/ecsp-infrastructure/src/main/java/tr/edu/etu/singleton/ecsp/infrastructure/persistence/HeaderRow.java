package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import java.time.Instant;

/** JPQL constructor-expression target (DEC-DB-13): the scalar columns of one application row. Public: Hibernate instantiates it. */
public record HeaderRow(
    Long id,
    Long postingId,
    String status,
    String failedStage,
    String failureCode,
    String reviewReasons,
    boolean screeningAttempted,
    String extractionMethod,
    Double ocrConfidence,
    Long officialRunId,
    Instant createdAt,
    Instant updatedAt) {}
