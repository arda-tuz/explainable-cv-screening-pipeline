package tr.edu.etu.singleton.ecsp.extraction;

import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.OcrHints;

/** Pattern: Chain of Responsibility (assembly) - PAT-16. The PDF chains (OCR on, OCR off) from the same handler classes. */
public final class PageReaders {
  private PageReaders() {}

  /** PDF: text layer first (never OCR a good page), then OCR if enabled, then the terminal. */
  public static PageReader forPdf(TextLayerQualityGate gate, OcrEngine ocr, boolean ocrEnabled) {
    PageReader tail =
        ocrEnabled
            ? new OcrPageReader(
                ocr, OcrHints.PDF_PAGE, new UnreadablePageReader(ExtractionMethod.OCR))
            : new UnreadablePageReader(ExtractionMethod.PDF_TEXT_LAYER);
    return new TextLayerPageReader(gate, tail);
  }
}
