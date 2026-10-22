package tr.edu.etu.singleton.ecsp.history;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;

/** Pattern: Memento (content of the redacted variant) - PAT-04. Facts about the raw text, never the text (FR-04.4, AT-10). */
public record RedactedSummary(
    List<SectionType> presentSections,
    ExtractionMethod method /* nullable */,
    Double ocrConfidence /* nullable */,
    String rawTextHmac /* nullable */,
    int pageCount,
    int imageCount) {

  private static final Pattern HMAC = Pattern.compile("[0-9a-f]{64}");
  private static final RedactedSummary NOTHING =
      new RedactedSummary(List.of(), null, null, null, 0, 0);

  public RedactedSummary {
    presentSections =
        List.copyOf(
            enumSetCopy(presentSections, SectionType.class, "RedactedSummary.presentSections"));
    atLeast(pageCount, 0, "RedactedSummary.pageCount");
    atLeast(imageCount, 0, "RedactedSummary.imageCount");
    if (method == null) {
      check(
          presentSections.isEmpty()
              && ocrConfidence == null
              && rawTextHmac == null
              && pageCount == 0
              && imageCount == 0,
          "RedactedSummary",
          "without a method nothing was extracted");
    } else {
      check(
          (ocrConfidence != null) == method.usedOcr(),
          "RedactedSummary.ocrConfidence",
          "present iff OCR was used");
      inRangeOrNull(ocrConfidence, 0.0, 100.0, "RedactedSummary.ocrConfidence");
      matches(
          rawTextHmac,
          HMAC,
          "RedactedSummary.rawTextHmac"); // Fingerprinter.hmacHex(ExtractedText.text)
      atLeast(pageCount, 1, "RedactedSummary.pageCount");
    }
  }

  /** The snapshot before PARSING: nothing has been read yet. */
  public static RedactedSummary nothingExtracted() {
    return NOTHING;
  }

  public boolean extractedNothing() {
    return method == null;
  }
}
