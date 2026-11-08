package tr.edu.etu.singleton.ecsp.application;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;

/**
 * Presentation grouping for the counts of 16.12.2 / 16.12.4. Not a permission: no action is derived from it (actions come
 * from ApplicationLifecycle.allowedActions()). PENDING == acceptsScreeningJob() (DEC-PAT-44, DEC-APP-04): exactly the
 * applications "Screen all pending" queues (AnonymizedState(false|true), RetryableFailureState). The question is asked of
 * the lifecycle, not of the status, because STAGE_FAILED is retryable at stage >= 3 but terminal at stages 1-2.
 */
enum CountBucket {
  SCORED,
  PENDING,
  NEEDS_REVIEW,
  FAILED,
  IN_PROGRESS;

  static CountBucket of(ApplicationLifecycle lifecycle) {
    if (lifecycle.acceptsScreeningJob())
      return PENDING; // SCREEN or RETRY: the State decides (PAT-12)
    return switch (lifecycle.status()) { // exhaustive: a new status breaks compilation
      case SCORED -> SCORED;
      case NEEDS_REVIEW -> NEEDS_REVIEW;
      case RECEIVED, SCREENING -> IN_PROGRESS;
      case ANONYMIZED,
          LLM_UNAVAILABLE,
          LLM_INVALID_OUTPUT, // never reached: these states accept a job
          STAGE_FAILED,
          REJECTED_UNPARSEABLE,
          REJECTED_BY_REVIEWER ->
          FAILED; // terminal: re-upload or nothing
    };
  }

  /** Every bucket present (0 when empty), so callers never null-check. */
  static Map<CountBucket, Integer> tally(List<ApplicationLifecycle> lifecycles) {
    EnumMap<CountBucket, Integer> m = new EnumMap<>(CountBucket.class);
    for (CountBucket b : values()) m.put(b, 0);
    lifecycles.forEach(lc -> m.merge(of(lc), 1, Integer::sum));
    return m;
  }

  static int total(Map<CountBucket, Integer> tally) {
    return tally.values().stream().mapToInt(Integer::intValue).sum();
  }
}
