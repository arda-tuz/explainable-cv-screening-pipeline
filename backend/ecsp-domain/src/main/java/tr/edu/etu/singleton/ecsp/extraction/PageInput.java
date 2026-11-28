package tr.edu.etu.singleton.ecsp.extraction;

import java.awt.image.BufferedImage;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Pattern: Chain of Responsibility (Request) - PAT-16. One PDF page as the chain sees it.
 * textLayer: the RAW stripper text of the PDF page (may be "", never null).
 * imageCoverage: largest drawn image / page area, 0..1.
 * image: lazy render, called at most once and only by OcrPageReader (rule C-3).
 */
public record PageInput(
    int pageNumber, String textLayer, double imageCoverage, Supplier<BufferedImage> image) {
  public PageInput {
    if (pageNumber < 1) throw new IllegalArgumentException("pages are numbered from 1");
    Objects.requireNonNull(textLayer);
    if (imageCoverage < 0 || imageCoverage > 1)
      throw new IllegalArgumentException("0 <= imageCoverage <= 1");
    Objects.requireNonNull(image);
  }

  @Override
  public String toString() {
    return "PageInput[page=" + pageNumber + ", layerChars=" + textLayer.length() + "]";
  }
}
