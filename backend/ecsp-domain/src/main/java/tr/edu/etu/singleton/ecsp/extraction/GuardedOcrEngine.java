package tr.edu.etu.singleton.ecsp.extraction;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.OcrFailedException;
import tr.edu.etu.singleton.ecsp.port.OcrHints;
import tr.edu.etu.singleton.ecsp.port.OcrResult;

/**
 * Pattern: Proxy (Proxy: synchronization + counting) - PAT-17. Same interface and same failure type as the RealSubject.
 *
 * <p>This is a smart reference in the synchronization and counting variants: it limits how many pages reach the native
 * engine at once, bounds every call in time and counts calls for the system info page. It is not a protection proxy,
 * because no caller has different access rights. The structure is the same as a Decorator (PAT-08), but there is exactly
 * one proxy and it is never stacked or reordered; it guards the real subject instead of adding a feature. Pitfalls we
 * avoid: holding a permit on an exception path (acquire() throws before it takes one, finally releases once) and a fixed
 * pool that hung native calls could use up (the assembly passes a cached pool of daemon threads).
 */
public final class GuardedOcrEngine implements OcrEngine {

  private final OcrEngine real; // TesseractOcrAdapter (RealSubject)
  private final Semaphore permits;
  private final Duration pageTimeout;
  private final ExecutorService worker; // daemon threads: a timed-out native call is abandoned
  private final AtomicLong inFlight = new AtomicLong();
  private final AtomicLong total = new AtomicLong();
  private final AtomicLong timeouts = new AtomicLong();

  public GuardedOcrEngine(
      OcrEngine real, int maxConcurrency, Duration pageTimeout, ExecutorService worker) {
    if (maxConcurrency < 1)
      throw new IllegalArgumentException("ecsp.ocr.max-concurrency must be >= 1");
    this.real = Objects.requireNonNull(real);
    this.permits = new Semaphore(maxConcurrency, true);
    this.pageTimeout = Objects.requireNonNull(pageTimeout);
    this.worker = Objects.requireNonNull(worker);
  }

  @Override
  public boolean isAvailable() {
    return real.isAvailable();
  }

  @Override
  public OcrResult recognize(BufferedImage page, OcrHints hints) {
    acquire(); // throws OcrFailedException without holding a permit
    inFlight.incrementAndGet();
    total.incrementAndGet();
    Future<OcrResult> f = null;
    try {
      // inside try: a RejectedExecutionException releases the permit
      f = worker.submit(() -> real.recognize(page, hints));
      return f.get(pageTimeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      timeouts.incrementAndGet();
      throw new OcrFailedException("ERR-OCR-TIMEOUT");
    } catch (ExecutionException e) {
      // UnsatisfiedLinkError, OutOfMemoryError: stop the job (PAT-01 pitfall 2)
      if (e.getCause() instanceof Error error) throw error;
      throw e.getCause() instanceof OcrFailedException o
          ? o
          : new OcrFailedException("ERR-OCR-FAILED");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new OcrFailedException("ERR-OCR-INTERRUPTED");
    } catch (RuntimeException e) { // RejectedExecutionException (worker shut down)
      throw new OcrFailedException("ERR-OCR-FAILED");
    } finally {
      if (f != null && !f.isDone()) f.cancel(true); // timeout and interrupt paths
      inFlight.decrementAndGet();
      permits.release();
    }
  }

  public OcrStats stats() {
    return new OcrStats(inFlight.get(), total.get(), timeouts.get(), real.isAvailable());
  }

  private void acquire() {
    try {
      if (!permits.tryAcquire(pageTimeout.toMillis(), TimeUnit.MILLISECONDS))
        throw new OcrFailedException("ERR-OCR-TIMEOUT");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new OcrFailedException("ERR-OCR-INTERRUPTED");
    }
  }
}
