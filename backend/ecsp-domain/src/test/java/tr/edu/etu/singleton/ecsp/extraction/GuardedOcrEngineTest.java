package tr.edu.etu.singleton.ecsp.extraction;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.OcrFailedException;
import tr.edu.etu.singleton.ecsp.port.OcrHints;
import tr.edu.etu.singleton.ecsp.port.OcrResult;

/** Demonstrates PAT-17 Proxy. */
class GuardedOcrEngineTest {

  private static final Duration TIMEOUT = Duration.ofMillis(200);
  private static final BufferedImage PAGE = new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY);
  private static final OcrResult RESULT = new OcrResult("Java Developer", 92.0, 13, 2);

  private final ThreadFactory daemonFactory =
      Thread.ofPlatform().daemon(true).name("ecsp-ocr-test-", 1).factory();
  private final ExecutorService worker = Executors.newCachedThreadPool(daemonFactory);

  @AfterEach
  void stopWorker() {
    worker.shutdownNow();
  }

  @Test
  void onePermitMeansCallsNeverOverlapInsideTheSubject() throws InterruptedException {
    OverlapCountingEngine real = new OverlapCountingEngine();
    GuardedOcrEngine proxy = new GuardedOcrEngine(real, 1, TIMEOUT, worker);
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(2);
    AtomicInteger failures = new AtomicInteger();
    Runnable tenCalls =
        () -> {
          try {
            start.await(5, SECONDS);
            for (int i = 0; i < 10; i++) proxy.recognize(PAGE, OcrHints.PDF_PAGE);
          } catch (InterruptedException | RuntimeException e) {
            failures.incrementAndGet();
          } finally {
            done.countDown();
          }
        };
    daemonFactory.newThread(tenCalls).start();
    daemonFactory.newThread(tenCalls).start();

    start.countDown();

    assertThat(done.await(5, SECONDS)).isTrue();
    assertThat(failures.get()).isZero();
    assertThat(real.calls.get()).isEqualTo(20);
    assertThat(real.overlaps.get()).isZero();
    assertThat(proxy.stats().total()).isEqualTo(20);
  }

  @Test
  void slowSubjectTimesOutAndThePermitIsFreeAfterwards() {
    BlockingEngine real = new BlockingEngine(1);
    GuardedOcrEngine proxy = new GuardedOcrEngine(real, 1, TIMEOUT, worker);

    assertThatThrownBy(() -> proxy.recognize(PAGE, OcrHints.PDF_PAGE))
        .isInstanceOf(OcrFailedException.class)
        .extracting(e -> ((OcrFailedException) e).errorCode())
        .isEqualTo("ERR-OCR-TIMEOUT");
    assertThat(proxy.stats().timeouts()).isEqualTo(1);

    // a leaked permit would make this second call time out too
    OcrResult next = proxy.recognize(PAGE, OcrHints.PDF_PAGE);

    assertThat(next).isEqualTo(RESULT);
    assertThat(proxy.stats().timeouts()).isEqualTo(1);
  }

  @Test
  void subjectFailuresSurfaceInTheSubjectVocabulary() {
    OcrFailedException fromSubject = new OcrFailedException("ERR-OCR-FAILED");
    GuardedOcrEngine coded =
        new GuardedOcrEngine(new ThrowingEngine(fromSubject), 1, TIMEOUT, worker);
    GuardedOcrEngine raw =
        new GuardedOcrEngine(
            new ThrowingEngine(new IllegalStateException("native crash")), 1, TIMEOUT, worker);

    assertThatThrownBy(() -> coded.recognize(PAGE, OcrHints.PDF_PAGE)).isSameAs(fromSubject);
    assertThatThrownBy(() -> raw.recognize(PAGE, OcrHints.PDF_PAGE))
        .isInstanceOf(OcrFailedException.class)
        .hasMessage("ERR-OCR-FAILED")
        .hasNoCause();
  }

  @Test
  void errorOnTheWorkerIsRethrownUnwrapped() {
    GuardedOcrEngine proxy =
        new GuardedOcrEngine(
            new ThrowingEngine(new UnsatisfiedLinkError("tesseract")), 1, TIMEOUT, worker);

    assertThatThrownBy(() -> proxy.recognize(PAGE, OcrHints.PDF_PAGE))
        .isInstanceOf(UnsatisfiedLinkError.class);
    assertThat(proxy.stats().inFlight()).isZero();
  }

  @Test
  void shutDownWorkerSurfacesFailedAndReleasesThePermit() {
    worker.shutdownNow();
    GuardedOcrEngine proxy = new GuardedOcrEngine(new BlockingEngine(0), 1, TIMEOUT, worker);

    for (int i = 0; i < 2; i++) { // a leaked permit would turn the 2nd call into a timeout
      assertThatThrownBy(() -> proxy.recognize(PAGE, OcrHints.PDF_PAGE))
          .isInstanceOf(OcrFailedException.class)
          .hasMessage("ERR-OCR-FAILED");
    }
    assertThat(proxy.stats().timeouts()).isZero();
  }

  @Test
  void countersCountEveryPermittedCallAndInFlightReturnsToZero() throws InterruptedException {
    HeldEngine real = new HeldEngine();
    // longer timeout on purpose: the call is held open while inFlight is read, it must not time out
    GuardedOcrEngine proxy = new GuardedOcrEngine(real, 1, Duration.ofSeconds(5), worker);
    CountDownLatch finished = new CountDownLatch(1);
    daemonFactory
        .newThread(
            () -> {
              proxy.recognize(PAGE, OcrHints.PDF_PAGE);
              finished.countDown();
            })
        .start();

    assertThat(real.entered.await(5, SECONDS)).isTrue();
    assertThat(proxy.stats().inFlight()).isEqualTo(1);
    real.release.countDown();
    assertThat(finished.await(5, SECONDS)).isTrue();
    assertThat(proxy.stats().inFlight()).isZero();

    GuardedOcrEngine mixed = new GuardedOcrEngine(new BlockingEngine(1), 1, TIMEOUT, worker);
    assertThatThrownBy(() -> mixed.recognize(PAGE, OcrHints.PDF_PAGE))
        .isInstanceOf(OcrFailedException.class);
    mixed.recognize(PAGE, OcrHints.PDF_PAGE);
    GuardedOcrEngine failing =
        new GuardedOcrEngine(
            new ThrowingEngine(new IllegalStateException("broken")), 1, TIMEOUT, worker);
    assertThatThrownBy(() -> failing.recognize(PAGE, OcrHints.PDF_PAGE))
        .isInstanceOf(OcrFailedException.class);

    assertThat(proxy.stats()).isEqualTo(new OcrStats(0, 1, 0, true));
    assertThat(mixed.stats()).isEqualTo(new OcrStats(0, 2, 1, true)); // timed out + successful
    assertThat(failing.stats()).isEqualTo(new OcrStats(0, 1, 0, true)); // failed
  }

  /** Counts calls that find another call already inside the subject. */
  private static final class OverlapCountingEngine implements OcrEngine {
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicInteger overlaps = new AtomicInteger();
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public OcrResult recognize(BufferedImage page, OcrHints hints) {
      if (active.incrementAndGet() > 1) overlaps.incrementAndGet();
      calls.incrementAndGet();
      try {
        new CountDownLatch(1)
            .await(2, MILLISECONDS); // keeps the call open so an overlap would show
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } finally {
        active.decrementAndGet();
      }
      return RESULT;
    }
  }

  /** The first {@code slowCalls} calls hang until interrupted (like a hung native call), later calls answer at once. */
  private static final class BlockingEngine implements OcrEngine {
    private final AtomicInteger slowCallsLeft;

    BlockingEngine(int slowCalls) {
      this.slowCallsLeft = new AtomicInteger(slowCalls);
    }

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public OcrResult recognize(BufferedImage page, OcrHints hints) {
      if (slowCallsLeft.getAndDecrement() > 0) {
        try {
          new CountDownLatch(1).await(5, SECONDS); // longer than the 200 ms page timeout
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt(); // cancel(true) of the proxy ends the wait
        }
      }
      return RESULT;
    }
  }

  /** Stays inside recognize until the test releases it. */
  private static final class HeldEngine implements OcrEngine {
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public OcrResult recognize(BufferedImage page, OcrHints hints) {
      entered.countDown();
      try {
        release.await(5, SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      return RESULT;
    }
  }

  /** Throws the given failure from inside the subject. */
  private static final class ThrowingEngine implements OcrEngine {
    private final Throwable failure;

    ThrowingEngine(Throwable failure) {
      this.failure = failure;
    }

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public OcrResult recognize(BufferedImage page, OcrHints hints) {
      if (failure instanceof RuntimeException r) throw r;
      throw (Error) failure;
    }
  }
}
