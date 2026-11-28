package tr.edu.etu.singleton.ecsp.e2e.support;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.OcrHints;
import tr.edu.etu.singleton.ecsp.port.OcrResult;

/**
 * Slow RealSubject behind {@code GuardedOcrEngine} for the OCR guard scenario (PAT-17 evidence, {@code OcrGuardTest}):
 * always available, every page sleeps {@code delay} (interruptible) and yields no text. Not pattern code.
 */
public final class SleepingOcrEngine implements OcrEngine {
  private final Duration delay;

  public SleepingOcrEngine(Duration delay) {
    this.delay = Objects.requireNonNull(delay);
  }

  @Override
  public boolean isAvailable() {
    return true;
  }

  @Override
  public OcrResult recognize(BufferedImage page, OcrHints hints) {
    try {
      Thread.sleep(delay);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); // the guard cancelled the page; keep the flag for it
    }
    return new OcrResult("", 0, 0, 0);
  }
}
