package tr.edu.etu.singleton.ecsp.extraction;

import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.OcrHints;
import tr.edu.etu.singleton.ecsp.port.OcrResult;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/** Pattern: Chain of Responsibility (ConcreteHandler) - PAT-16; Proxy (Client) - PAT-17. */
public final class OcrPageReader extends PageReader {
  private final OcrEngine engine; // GuardedOcrEngine -> TesseractOcrAdapter
  private final OcrHints hints;

  public OcrPageReader(OcrEngine engine, OcrHints hints, PageReader next) {
    super(next);
    this.engine = Objects.requireNonNull(engine);
    this.hints = Objects.requireNonNull(hints);
  }

  @Override
  protected Optional<PageText> tryRead(PageInput page) {
    OcrResult r = engine.recognize(page.image().get(), hints); // rendered or decoded only now
    return r.characters() == 0
        ? Optional.empty() // nothing recognised: pass on to the terminal
        : Optional.of(
            new PageText(page.pageNumber(), r.text(), ExtractionMethod.OCR, r.confidence()));
  }
}
