package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;
import tr.edu.etu.singleton.ecsp.port.TextExtractor;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;

/**
 * Selects the extractor by the detected DocumentKind and delegates (Simple Factory idiom, not counted as a GoF
 * placement, 4.29). It implements the port itself, so ParsingFilter sees a single TextExtractor.
 */
public final class TextExtractorFactory implements TextExtractor {

  private final PdfBoxTextExtractor pdf;
  private final TikaOfficeTextExtractor office;

  public TextExtractorFactory(PdfBoxTextExtractor pdf, TikaOfficeTextExtractor office) {
    this.pdf = Objects.requireNonNull(pdf);
    this.office = Objects.requireNonNull(office);
  }

  @Override
  public ExtractedText extract(SourceDocument document) {
    TextExtractor chosen =
        switch (document.kind()) { // exhaustive: a new DocumentKind breaks compilation
          case PDF -> pdf;
          case DOCX, ODT -> office;
        };
    return chosen.extract(document);
  }
}
