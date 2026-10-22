package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;

public record PageText(
    int pageNumber,
    String text,
    ExtractionMethod method,
    Double ocrConfidence /* nullable, 0-100 */) {
  public PageText {
    atLeast(pageNumber, 1, "PageText.pageNumber");
    notNull(text, "PageText.text"); // may be empty (unreadable page)
    notNull(method, "PageText.method");
    check(method != ExtractionMethod.MIXED, "PageText.method", "a page is never MIXED");
    check(
        (method == ExtractionMethod.OCR) == (ocrConfidence != null),
        "PageText.ocrConfidence",
        "present iff method is OCR");
    inRangeOrNull(ocrConfidence, 0.0, 100.0, "PageText.ocrConfidence");
  }

  /** Code points with Character.isLetter (DEC-OCR-GATE "total letters", section 8). */
  public int letterCount() {
    return (int) text.codePoints().filter(Character::isLetter).count();
  }

  /**
   * Weight for the confidence mean: code points that are neither whitespace nor space separators
   * (NBSP excluded).
   */
  public int weight() {
    return (int)
        text.codePoints()
            .filter(cp -> !Character.isWhitespace(cp) && !Character.isSpaceChar(cp))
            .count();
  }

  /**
   * Words = maximal runs of Character.isLetterOrDigit code points that contain at least one letter.
   */
  public int wordCount() {
    int words = 0;
    boolean inRun = false, hasLetter = false;
    for (int i = 0; i < text.length(); ) {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      if (Character.isLetterOrDigit(cp)) {
        inRun = true;
        hasLetter |= Character.isLetter(cp);
      } else {
        if (inRun && hasLetter) words++;
        inRun = false;
        hasLetter = false;
      }
    }
    return (inRun && hasLetter) ? words + 1 : words;
  }

  @Override
  public String toString() {
    return "PageText[" + pageNumber + ", " + method + ", " + text.length() + " chars]";
  }
}
