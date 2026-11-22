package tr.edu.etu.singleton.ecsp.extraction;

import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/** Pattern: Chain of Responsibility (ConcreteHandler) - PAT-16. Never OCR a page whose text layer is good. */
public final class TextLayerPageReader extends PageReader {
  private final TextLayerQualityGate gate;

  public TextLayerPageReader(TextLayerQualityGate gate, PageReader next) {
    super(next);
    this.gate = Objects.requireNonNull(gate);
  }

  @Override
  protected Optional<PageText> tryRead(PageInput page) {
    return Optional.of(page.textLayer())
        .filter(text -> gate.accepts(text, page.imageCoverage()))
        .map(text -> new PageText(page.pageNumber(), text, ExtractionMethod.PDF_TEXT_LAYER, null));
  }
}
