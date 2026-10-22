package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/** Pattern: Sanitized Channel (sanitizer output) - PAT-21 */
public record AnonymizedCv(
    String text,
    Map<SectionType, String> sections,
    ExtractionMethod method,
    Double ocrConfidence /* nullable */,
    Map<TokenType, Integer> replacementCounts,
    int imagesRemoved) {

  public AnonymizedCv {
    notNull(text, "AnonymizedCv.text");
    sections = enumMapCopy(sections, SectionType.class, "AnonymizedCv.sections");
    notNull(method, "AnonymizedCv.method");
    check(
        (ocrConfidence != null) == method.usedOcr(),
        "AnonymizedCv.ocrConfidence",
        "present iff OCR was used");
    inRangeOrNull(ocrConfidence, 0.0, 100.0, "AnonymizedCv.ocrConfidence");
    replacementCounts = positiveCounts(replacementCounts);
    atLeast(imagesRemoved, 0, "AnonymizedCv.imagesRemoved");
  }

  /**
   * Canonical form: EnumMap order, zero entries dropped, negatives and IMAGE rejected (images:
   * imagesRemoved).
   */
  private static Map<TokenType, Integer> positiveCounts(Map<TokenType, Integer> counts) {
    Map<TokenType, Integer> copy =
        enumMapCopy(counts, TokenType.class, "AnonymizedCv.replacementCounts");
    EnumMap<TokenType, Integer> out = new EnumMap<>(TokenType.class);
    copy.forEach(
        (type, n) -> {
          check(
              type != TokenType.IMAGE,
              "AnonymizedCv.replacementCounts",
              "IMAGE is counted in imagesRemoved");
          check(n >= 0, "AnonymizedCv.replacementCounts", "counts must be >= 0");
          if (n > 0) out.put(type, n);
        });
    return Collections.unmodifiableMap(out);
  }

  public int totalReplacements() {
    return replacementCounts.values().stream().mapToInt(Integer::intValue).sum();
  }

  /** Review CONFIRM with extra terms (DEC-PAT-32, section 9): new text, counts added per type. */
  public AnonymizedCv withAdditionalRedactions(
      String newText, Map<SectionType, String> newSections, Map<TokenType, Integer> added) {
    EnumMap<TokenType, Integer> sum = new EnumMap<>(TokenType.class);
    sum.putAll(replacementCounts);
    added.forEach((t, n) -> sum.merge(t, n, Integer::sum));
    return new AnonymizedCv(newText, newSections, method, ocrConfidence, sum, imagesRemoved);
  }

  @Override
  public String toString() {
    return "AnonymizedCv[chars="
        + text.length()
        + ", method="
        + method
        + ", replacements="
        + totalReplacements()
        + ", imagesRemoved="
        + imagesRemoved
        + "]";
  }
}
