package tr.edu.etu.singleton.ecsp.port;

import java.awt.image.BufferedImage;

/** Pattern: Adapter (Target) - PAT-07; Proxy (Subject) - PAT-17. Page-level OCR contract; JDK types only (DEC-PAT-35). */
public interface OcrEngine {
  /** tessdata files present and native libraries loadable (startup fail-fast G7, health indicator 17.4). */
  boolean isAvailable();

  /** Text + character-weighted confidence 0-100 of one page image. Throws only OcrFailedException. */
  OcrResult recognize(BufferedImage page, OcrHints hints);
}
