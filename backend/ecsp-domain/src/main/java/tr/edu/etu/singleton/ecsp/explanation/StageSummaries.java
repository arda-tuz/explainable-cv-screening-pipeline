package tr.edu.etu.singleton.ecsp.explanation;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.history.StageChange;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;

/** One-sentence summary of what a stage changed (UC-04 step 3). Sealed switch instead of Visitor (4.29.1). */
public final class StageSummaries {
  private static final int MAX_LISTED_SKILLS = 10;

  private StageSummaries() {}

  public static String describe(StageChange change, ChangeDetails details) {
    Objects.requireNonNull(change);
    Objects.requireNonNull(details);
    return switch (change) { // no default: the compiler checks completeness
      case StageChange.Parsing p ->
          extractedBy(p.method())
              + (p.ocrConfidence() == null
                  ? ""
                  : ", OCR confidence " + Math.round(p.ocrConfidence()) + " %");
      case StageChange.Anonymization a ->
          count(a.replacements(), "personal-data item", "personal-data items")
              + " replaced, "
              + count(a.imagesRemoved(), "image", "images")
              + " removed";
      case StageChange.SkillExtraction s -> skills(s);
      case StageChange.Matching m -> matching(m, details);
      case StageChange.Scoring sc ->
          "Score " + String.format(Locale.ROOT, "%.1f", sc.value()) + " by " + sc.strategyName();
      case StageChange.Justification j -> j.summary();
    };
  }

  private static String extractedBy(ExtractionMethod m) {
    return switch (m) {
      case OFFICE_TEXT ->
          "Text extracted from the document (DOCX/ODT)"; // DEC-INPUT-FORMATS: never OCR, confidence
      // null
      case PDF_TEXT_LAYER -> "Text extracted via the PDF text layer";
      case OCR -> "Text extracted via OCR"; // image-only PDF
      case MIXED -> "Text extracted via the PDF text layer and OCR";
    };
  }

  private static String skills(StageChange.SkillExtraction s) {
    List<String> names = s.skillNames();
    String head =
        names.isEmpty()
            ? "No skills with evidence were found"
            : "Skills found: "
                + String.join(", ", names.subList(0, Math.min(MAX_LISTED_SKILLS, names.size())))
                + (names.size() > MAX_LISTED_SKILLS
                    ? " and " + (names.size() - MAX_LISTED_SKILLS) + " more"
                    : "");
    return head + (s.dropped() > 0 ? " (dropped without evidence: " + s.dropped() + ")" : "");
  }

  private static String matching(StageChange.Matching m, ChangeDetails d) {
    if (d.requiredTotal() == null) // defensive fallback
    return m.metIds().size()
          + " requirements met; not met: "
          + (m.notMetIds().isEmpty() ? "none" : String.join(", ", m.notMetIds()));
    return d.requiredMet()
        + " of "
        + d.requiredTotal()
        + (d.requiredTotal() == 1 ? " required requirement met" : " required requirements met")
        + (d.requiredPartial() > 0 ? ", " + d.requiredPartial() + " partially" : "")
        + (d.missingIds().isEmpty() ? "" : "; missing: " + String.join(", ", d.missingIds()));
  }

  private static String count(int n, String singular, String plural) {
    return n + " " + (n == 1 ? singular : plural);
  }
}
