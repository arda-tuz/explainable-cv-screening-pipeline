package tr.edu.etu.singleton.ecsp.pipeline.filters;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.ArrayList;
import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;

/** DEC-OCR-GATE: document-level decision after the page chain. Thresholds from ecsp.ocr.* (EcspAssembly, 3.5.2). Not a pattern participant. */
public record OcrGate(
    double confidenceThreshold, int minWordsPerPage, int minTotalLetters, boolean ocrEnabled) {

  public static final String CONFIDENCE_BELOW_THRESHOLD = "OCR_CONFIDENCE_BELOW_THRESHOLD";
  public static final String PAGE_TOO_FEW_WORDS = "OCR_PAGE_TOO_FEW_WORDS";

  public OcrGate {
    inRange(confidenceThreshold, 0.0, 100.0, "OcrGate.confidenceThreshold");
    atLeast(minWordsPerPage, 0, "OcrGate.minWordsPerPage");
    atLeast(minTotalLetters, 1, "OcrGate.minTotalLetters");
  }

  /** Pass (possibly with review details, UC-01 5a) or Reject (UC-01 5b). */
  public sealed interface Verdict {
    record Pass(List<String> reviewDetails) implements Verdict {
      public Pass {
        reviewDetails = List.copyOf(reviewDetails);
      }
    }

    record Reject(String errorCode) implements Verdict {}
  }

  public Verdict assess(ExtractedText text) {
    // Rule 1 (5b): too little text to evaluate anything
    if (text.letterCount() < minTotalLetters)
      return new Verdict.Reject(
          !ocrEnabled
                  && text.method() != ExtractionMethod.OFFICE_TEXT
                  && text.pages().stream().anyMatch(p -> p.text().isBlank())
              ? "ERR-OCR-UNAVAILABLE" // a page that needed OCR came back empty (OCR off)
              : "ERR-NO-TEXT");
    // Rule 2 (5a): OCR quality, only when OCR produced at least one page
    List<String> details = new ArrayList<>(2);
    Double confidence = text.ocrConfidence(); // character-weighted mean, unrounded (5.5.1)
    if (confidence != null && confidence < confidenceThreshold)
      details.add(CONFIDENCE_BELOW_THRESHOLD);
    if (text.ocrPages().stream().anyMatch(p -> p.wordCount() < minWordsPerPage))
      details.add(PAGE_TOO_FEW_WORDS);
    return new Verdict.Pass(details);
  }
}
