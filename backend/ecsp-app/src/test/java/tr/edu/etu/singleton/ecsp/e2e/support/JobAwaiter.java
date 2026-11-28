package tr.edu.etu.singleton.ecsp.e2e.support;

import java.time.Duration;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * DEC-TEST-15: API waits poll every 100 ms for at most 60 s and fail with the last view; tests themselves never sleep.
 * Not pattern code.
 */
public final class JobAwaiter {
  static final Duration POLL = Duration.ofMillis(100);
  static final Duration LIMIT = Duration.ofSeconds(60);
  static final Set<String> TERMINAL = Set.of("COMPLETED", "COMPLETED_WITH_FAILURES", "FAILED");

  private JobAwaiter() {}

  /** Polls {@code GET /api/jobs/{jobId}} until the job is COMPLETED, COMPLETED_WITH_FAILURES or FAILED. */
  public static JsonNode awaitTerminal(EcspApi api, String jobId) {
    long deadline = System.nanoTime() + LIMIT.toNanos();
    JsonNode last = api.job(jobId);
    while (!TERMINAL.contains(last.path("status").asString(""))) {
      if (System.nanoTime() > deadline)
        throw new AssertionError("job " + jobId + " not terminal after " + LIMIT + ": " + last);
      pause();
      last = api.job(jobId);
    }
    return last;
  }

  /** Polls {@code GET /api/applications/{id}} until its {@code status} equals {@code status}. */
  public static JsonNode awaitStatus(EcspApi api, long applicationId, String status) {
    long deadline = System.nanoTime() + LIMIT.toNanos();
    JsonNode last = api.application(applicationId);
    while (!status.equals(last.path("status").asString(""))) {
      if (System.nanoTime() > deadline)
        throw new AssertionError(
            "application " + applicationId + " not " + status + " after " + LIMIT + ": " + last);
      pause();
      last = api.application(applicationId);
    }
    return last;
  }

  private static void pause() {
    try {
      Thread.sleep(POLL.toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError("interrupted while waiting", e);
    }
  }
}
