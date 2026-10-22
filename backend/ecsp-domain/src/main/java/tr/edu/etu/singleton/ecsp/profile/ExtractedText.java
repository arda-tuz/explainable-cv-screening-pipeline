package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;

public record ExtractedText(
    String text,
    ExtractionMethod method,
    List<PageText> pages,
    Map<SectionType, String> sections,
    int imageCount,
    DocumentHints hints) {

  public static final String PAGE_SEPARATOR = "\n\n";
  public static final int MAX_PAGES = 10; // ecsp.upload.max-pages (default 10)

  public ExtractedText {
    notNull(text, "ExtractedText.text");
    pages = listCopy(pages, MAX_PAGES, "ExtractedText.pages");
    check(!pages.isEmpty(), "ExtractedText.pages", "must not be empty");
    for (int i = 0; i < pages.size(); i++)
      check(
          pages.get(i).pageNumber() == i + 1,
          "ExtractedText.pages",
          "page numbers must be 1..n in order");
    notNull(method, "ExtractedText.method");
    check(
        method == ExtractionMethod.summarize(pages.stream().map(PageText::method).toList()),
        "ExtractedText.method",
        "must summarize the page methods");
    check(
        text.equals(join(pages)),
        "ExtractedText.text",
        "must be the page texts joined with PAGE_SEPARATOR");
    sections = enumMapCopy(sections, SectionType.class, "ExtractedText.sections");
    atLeast(imageCount, 0, "ExtractedText.imageCount");
    notNull(hints, "ExtractedText.hints"); // DocumentHints.none() when the source has none
  }

  /** The factory section 8 uses: text and method are derived, never passed. */
  public static ExtractedText of(
      List<PageText> pages,
      Map<SectionType, String> sections,
      int imageCount,
      DocumentHints hints) {
    return new ExtractedText(
        join(pages),
        ExtractionMethod.summarize(pages.stream().map(PageText::method).toList()),
        pages,
        sections,
        imageCount,
        hints);
  }

  /** Same, without hints (tests and documents without metadata, links or file name). */
  public static ExtractedText of(
      List<PageText> pages, Map<SectionType, String> sections, int imageCount) {
    return of(pages, sections, imageCount, DocumentHints.none());
  }

  public static String join(List<PageText> pages) {
    return pages.stream().map(PageText::text).collect(Collectors.joining(PAGE_SEPARATOR));
  }

  /**
   * Character-weighted mean OCR confidence (DEC-OCR-GATE), null if no page was OCRed:
   *   O = OCR pages; W = sum of weight(p) over O;
   *   W > 0  -> sum(conf(p) * weight(p)) / W
   *   W == 0 -> arithmetic mean of conf(p) over O (all OCR pages empty)
   * Not rounded; the UI shows Math.round(value) + " %".
   */
  public Double ocrConfidence() {
    List<PageText> ocr = ocrPages();
    if (ocr.isEmpty()) return null;
    long w = ocr.stream().mapToLong(PageText::weight).sum();
    if (w == 0) return ocr.stream().mapToDouble(PageText::ocrConfidence).average().orElseThrow();
    return ocr.stream().mapToDouble(p -> p.ocrConfidence() * p.weight()).sum() / w;
  }

  public List<PageText> ocrPages() {
    return pages.stream().filter(p -> p.method() == ExtractionMethod.OCR).toList();
  }

  public int letterCount() {
    return pages.stream().mapToInt(PageText::letterCount).sum();
  }

  public int pageCount() {
    return pages.size();
  }

  @Override
  public String toString() {
    return "ExtractedText[pages="
        + pages.size()
        + ", chars="
        + text.length()
        + ", method="
        + method
        + "]";
  }
}
