package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.microsoft.playwright.APIResponse;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.ConcurrentUpdateException;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;

/** Optimistic lock of the application row (14.12 DB-AC-11, 18.5.9 E2E-87): the lost update is a conflict, not a silent overwrite. */
class ConcurrentReviewTest extends E2ETestBase {

  @Autowired TransactionRunner tx;
  @Autowired ApplicationRepository applications;

  // ---- E2E-87 -------------------------------------------------------------------------------

  @Test
  void lostUpdateIsConflict() throws Exception {
    long postingId = newPosting("P01");
    ImportResponse imported = api.upload(postingId, Samples.gate("gate-lowdpi-7pt.pdf"));
    assertThat(imported.status()).isEqualTo(200);
    long id = imported.body().path("items").get(0).path("applicationId").asLong();
    assertThat(api.application(id).path("status").asString()).isEqualTo("NEEDS_REVIEW");
    long versionBefore = Long.parseLong(db.applicationColumn(id, "version"));

    CountDownLatch loaded = new CountDownLatch(1);
    CountDownLatch confirmed = new CountDownLatch(1);
    ExecutorService threadA = Executors.newSingleThreadExecutor();
    try {
      // thread A: reads the row inside its unit, then waits for the CONFIRM to commit
      Future<Object> unitA =
          threadA.submit(
              () ->
                  tx.inTransaction(
                      () -> {
                        ApplicationRecord record =
                            applications.find(new ApplicationId(id)).orElseThrow();
                        ApplicationLifecycle lifecycle = record.lifecycle();
                        loaded.countDown();
                        await(confirmed);
                        lifecycle.reviewRejected();
                        applications.saveLifecycle(lifecycle, null);
                        return null;
                      }));
      assertThat(loaded.await(30, TimeUnit.SECONDS)).as("unit A loaded the row").isTrue();

      // meanwhile the reviewer's CONFIRM commits through the API
      APIResponse confirm = api.review(id, "{\"kind\":\"CONFIRM\"}");
      assertThat(confirm.status()).as(confirm.text()).isEqualTo(200);
      confirmed.countDown();

      assertThatThrownBy(() -> unitA.get(30, TimeUnit.SECONDS))
          .isInstanceOf(ExecutionException.class)
          .hasCauseInstanceOf(ConcurrentUpdateException.class)
          .cause()
          .hasMessage("ERR-CONCURRENT-UPDATE");
    } finally {
      confirmed.countDown();
      threadA.shutdownNow();
    }

    // the CONFIRM won: ANONYMIZED, and the version advanced exactly once (A's write rolled back)
    assertThat(api.application(id).path("status").asString()).isEqualTo("ANONYMIZED");
    assertThat(Long.parseLong(db.applicationColumn(id, "version"))).isEqualTo(versionBefore + 1);
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(30, TimeUnit.SECONDS)) throw new AssertionError("CONFIRM did not commit");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError("interrupted while waiting", e);
    }
  }
}
