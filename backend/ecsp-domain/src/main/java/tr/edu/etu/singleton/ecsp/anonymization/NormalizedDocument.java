package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextNormalizer;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/**
 * Step 0 of the ensemble (9.22.1): the one normalized text of the document and its offset map. Every page is
 * normalized (TextNormalizer, 9.5.1) and stripped; non-empty pages are joined with one blank line, so the result is a
 * normalization fixed point and pageStarts maps every offset to its source page (provenance, OCR origin). The folded
 * view (TextFold: case fold + accent fold, one char to one char) has the identity offset map.
 * Memory only; toString prints sizes only.
 */
public record NormalizedDocument(
    String text, List<Integer> pageStarts, Set<Integer> ocrPages, boolean truncated) {

  public static final int MAX_CHARS = 200_000; // DEC-ANON-06
  public static final String PAGE_JOIN = "\n\n";

  public NormalizedDocument {
    pageStarts = List.copyOf(pageStarts);
    ocrPages = Collections.unmodifiableSet(new TreeSet<>(ocrPages));
  }

  public static NormalizedDocument of(ExtractedText extracted) {
    StringBuilder sb = new StringBuilder();
    List<Integer> starts = new ArrayList<>();
    Set<Integer> ocr = new TreeSet<>();
    for (PageText page : extracted.pages()) {
      String p = TextNormalizer.normalize(page.text()).strip();
      if (page.method() == ExtractionMethod.OCR && !p.isEmpty()) ocr.add(page.pageNumber());
      if (p.isEmpty()) {
        starts.add(-1);
        continue;
      }
      if (sb.length() > 0) sb.append(PAGE_JOIN);
      starts.add(sb.length());
      sb.append(p);
    }
    String t = sb.toString();
    boolean truncated = t.length() > MAX_CHARS;
    if (truncated) {
      int cut = t.lastIndexOf('\n', MAX_CHARS);
      t = t.substring(0, cut > 0 ? cut : MAX_CHARS);
    }
    return new NormalizedDocument(t, starts, ocr, truncated);
  }

  /** 1-based source page of a normalized offset (pages that normalized to nothing are skipped). */
  public int pageAt(int offset) {
    int page = 1;
    for (int i = 0; i < pageStarts.size(); i++)
      if (pageStarts.get(i) >= 0 && pageStarts.get(i) <= offset) page = i + 1;
    return page;
  }

  /** The matching view: same length, same offsets (identity offset map). */
  public String folded() {
    return TextFold.fold(text);
  }

  @Override
  public String toString() {
    return "NormalizedDocument[chars="
        + text.length()
        + ", pages="
        + pageStarts.size()
        + ", ocrPages="
        + ocrPages
        + ", truncated="
        + truncated
        + "]";
  }
}
