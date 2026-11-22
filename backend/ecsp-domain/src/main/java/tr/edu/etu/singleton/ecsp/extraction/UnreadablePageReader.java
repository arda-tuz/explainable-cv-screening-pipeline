package tr.edu.etu.singleton.ecsp.extraction;

import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/** Pattern: Chain of Responsibility (ConcreteHandler, terminal) - PAT-16. Always handles: empty text, the method it was built with. */
public final class UnreadablePageReader extends PageReader {
  // OCR in OCR chains, PDF_TEXT_LAYER in the no-OCR PDF chain
  private final ExtractionMethod method;

  public UnreadablePageReader(ExtractionMethod method) {
    if (method != ExtractionMethod.OCR && method != ExtractionMethod.PDF_TEXT_LAYER)
      throw new IllegalArgumentException("terminal method is OCR or PDF_TEXT_LAYER");
    this.method = method;
  }

  @Override
  protected Optional<PageText> tryRead(PageInput page) {
    return Optional.of(
        new PageText(page.pageNumber(), "", method, method == ExtractionMethod.OCR ? 0.0 : null));
  }
}
