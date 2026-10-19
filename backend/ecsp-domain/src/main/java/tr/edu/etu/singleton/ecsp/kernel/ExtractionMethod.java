package tr.edu.etu.singleton.ecsp.kernel;

import java.util.Collection;
import java.util.EnumSet;

public enum ExtractionMethod {
  OFFICE_TEXT,
  PDF_TEXT_LAYER,
  OCR,
  MIXED;

  /**
   * Document-level method from the page methods (FR-01.2). Rules, in order:
   * empty -> error; any page MIXED -> error (a page has one method); OFFICE_TEXT -> only valid as the single page of a
   * DOCX/ODT document; all pages the same method -> that method; otherwise (PDF_TEXT_LAYER and OCR pages) -> MIXED.
   */
  public static ExtractionMethod summarize(Collection<ExtractionMethod> pageMethods) {
    Invariants.notNull(pageMethods, "ExtractionMethod.summarize");
    Invariants.check(
        !pageMethods.isEmpty(), "ExtractionMethod.summarize", "needs at least one page");
    EnumSet<ExtractionMethod> distinct = EnumSet.copyOf(pageMethods);
    Invariants.check(
        !distinct.contains(MIXED), "ExtractionMethod.summarize", "a page is never MIXED");
    if (distinct.contains(OFFICE_TEXT)) {
      Invariants.check(
          pageMethods.size() == 1,
          "ExtractionMethod.summarize",
          "OFFICE_TEXT documents have exactly one page");
      return OFFICE_TEXT;
    }
    return distinct.size() == 1 ? distinct.iterator().next() : MIXED;
  }

  /** True iff OCR produced at least part of the text (OCR or MIXED). */
  public boolean usedOcr() {
    return this == OCR || this == MIXED;
  }
}
