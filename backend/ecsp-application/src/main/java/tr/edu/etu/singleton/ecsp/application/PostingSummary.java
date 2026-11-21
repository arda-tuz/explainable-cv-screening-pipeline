package tr.edu.etu.singleton.ecsp.application;

import java.time.Instant;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

/** One row of GET /api/postings. Counts per CountBucket (13.12). */
public record PostingSummary(
    PostingId id,
    String title,
    String strategyName,
    String strategyLabel,
    int requirementCount,
    int requiredCount,
    int preferredCount,
    int applicationCount,
    int scoredCount,
    int pendingCount,
    int needsReviewCount,
    int failedCount,
    Instant updatedAt) {}
