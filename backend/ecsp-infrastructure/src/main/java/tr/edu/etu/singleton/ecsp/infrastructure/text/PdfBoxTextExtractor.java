package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import tr.edu.etu.singleton.ecsp.extraction.PageInput;
import tr.edu.etu.singleton.ecsp.extraction.PageReader;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;
import tr.edu.etu.singleton.ecsp.port.TextExtractor;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/**
 * Pattern: Adapter (Adapter) - PAT-07. Target: port.TextExtractor. Adaptee: PDFBox 3 (Loader, PDFTextStripper, PDFRenderer,
 * PDFStreamEngine). Pattern: Chain of Responsibility (Client) - PAT-16: one PageInput per page; the chain decides.
 * Document information (Author, Title, Subject) and link-annotation URIs go into DocumentHints only (seeds, DEC-EXT-05).
 */
public final class PdfBoxTextExtractor implements TextExtractor {

  /** DEC-EXT-11: a rendered page never exceeds 26 MP (about 26 MB as 8-bit gray); DPI floor when clamping. */
  static final double MAX_RENDER_PIXELS = 26_000_000d;

  static final int MIN_RENDER_DPI = 72;
  private static final String UNREADABLE = "ERR-DOCUMENT-UNREADABLE";
  private static final System.Logger LOG = System.getLogger(PdfBoxTextExtractor.class.getName());

  private final PageReader pages; // PageReaders.forPdf(gate, guardedOcr, ocrEnabled) (PAT-16)
  private final ImagePreprocessor preprocessor; // deskew of rendered pages (8.9.2)
  static final int MAX_LINKS = 50;
  static final int MAX_METADATA_VALUE_CHARS = 200;
  private final SectionSplitter sections; // assembly and sections (8.10)
  private final int dpi; // ecsp.ocr.dpi (300)

  public PdfBoxTextExtractor(
      PageReader pages, ImagePreprocessor preprocessor, SectionSplitter sections, int dpi) {
    if (dpi < 150 || dpi > 600) throw new IllegalArgumentException("ecsp.ocr.dpi must be 150..600");
    this.pages = Objects.requireNonNull(pages);
    this.preprocessor = Objects.requireNonNull(preprocessor);
    this.sections = Objects.requireNonNull(sections);
    this.dpi = dpi;
    ImageIO.setUseCache(false); // DEC-EXT-15: before any image decoding
  }

  @Override
  public ExtractedText extract(SourceDocument document) {
    if (document.kind() != DocumentKind.PDF)
      throw new IllegalArgumentException("PdfBoxTextExtractor reads PDF only");
    List<PageText> texts = new ArrayList<>();
    List<String> links = new ArrayList<>();
    List<String> metadata;
    int images = 0;
    long chars = 0;
    PDDocument pdf = open(document);
    try {
      metadata = pdfbox(() -> metadataValues(pdf));
      PDFTextStripper stripper = pdfbox(PdfBoxTextExtractor::newStripper);
      PDFRenderer renderer = pdfbox(() -> newRenderer(pdf));
      int count = pdfbox(pdf::getNumberOfPages);
      for (int index = 0; index < count; index++) {
        PDPage page = pageAt(pdf, index);
        pdfbox(() -> linkTargets(page, links));
        PageImageScanner.Stats stats = PageImageScanner.scan(page);
        images += stats.drawnImages();
        PageInput input =
            new PageInput(
                index + 1,
                layerText(stripper, pdf, index + 1),
                stats.maxCoverage(),
                renderLazily(renderer, page, index));
        // OcrFailedException, UncheckedIOException propagate
        PageText text = PageTextNormalizer.normalize(pages.read(input));
        chars += text.text().length();
        if (chars > TikaOfficeTextExtractor.MAX_EXTRACT_CHARS)
          throw TikaOfficeTextExtractor.textTooLong("PDF"); // same cap for every type
        texts.add(text);
      }
    } catch (IOException e) {
      throw unreadable(e);
    } finally {
      closeQuietly(pdf);
    }
    // outside the translation
    return sections.assemble(
        texts, images, new DocumentHints(document.fileName(), metadata, links));
  }

  /** A PDFBox call whose RuntimeException is translated like an IOException (PAT-07 pitfall 3). */
  @FunctionalInterface
  private interface PdfBoxCall<T> {
    T call() throws IOException;
  }

  /**
   * Runs one PDFBox call; its RuntimeException becomes an IOException and so ERR-DOCUMENT-UNREADABLE.
   * Only library calls go through here: the chain's OcrFailedException and UncheckedIOException and
   * invariant errors of ECSP records (bugs, STAGE_FAILED) are never translated.
   */
  private static <T> T pdfbox(PdfBoxCall<T> call) throws IOException {
    try {
      return call.call();
    } catch (RuntimeException e) {
      throw new IOException(UNREADABLE, e);
    }
  }

  private static PDFRenderer newRenderer(PDDocument pdf) {
    PDFRenderer renderer = new PDFRenderer(pdf);
    renderer.setSubsamplingAllowed(true); // PDFBox FAQ: bounded memory for huge embedded images
    return renderer;
  }

  /** Information dictionary Author, Title, Subject: anonymization seeds only (DEC-EXT-05), never text. */
  private static List<String> metadataValues(PDDocument pdf) {
    PDDocumentInformation info = pdf.getDocumentInformation();
    Set<String> out = new LinkedHashSet<>();
    for (String v : new String[] {info.getAuthor(), info.getTitle(), info.getSubject()})
      if (v != null && !v.isBlank() && v.length() <= MAX_METADATA_VALUE_CHARS) out.add(v.strip());
    return List.copyOf(out);
  }

  /** URI targets of the page's link annotations (seeds only; the visible link text is extracted as usual). */
  private static List<String> linkTargets(PDPage page, List<String> out) throws IOException {
    for (PDAnnotation a : page.getAnnotations())
      if (out.size() < MAX_LINKS
          && a instanceof PDAnnotationLink link
          && link.getAction() instanceof PDActionURI uri
          && uri.getURI() != null) {
        String target = uri.getURI().strip();
        // a blank or over-long URI would break the DocumentHints invariant outside the error
        // translation
        if (!target.isEmpty() && target.length() <= DocumentHints.MAX_VALUE_CHARS) out.add(target);
      }
    return out;
  }

  private static PDDocument open(SourceDocument document) {
    try {
      return Loader.loadPDF(
          document.content(), "", null, null, IOUtils.createMemoryOnlyStreamCache());
    } catch (IOException | RuntimeException e) {
      throw unreadable(e);
    }
  }

  private static PDFTextStripper newStripper() throws IOException {
    PDFTextStripper s = new PDFTextStripper();
    s.setSortByPosition(false); // DEC-EXT-07: keep sidebar columns apart
    s.setSuppressDuplicateOverlappingText(true);
    s.setLineSeparator("\n"); // portable (default is the platform separator)
    s.setWordSeparator(" ");
    s.setParagraphStart("");
    s.setParagraphEnd("\n");
    s.setPageStart("");
    s.setPageEnd("");
    s.setAddMoreFormatting(false);
    return s;
  }

  private static PDPage pageAt(PDDocument pdf, int index) throws IOException {
    try {
      return pdf.getPage(index);
    } catch (RuntimeException e) {
      throw new IOException(UNREADABLE, e);
    }
  }

  private static String layerText(PDFTextStripper stripper, PDDocument pdf, int pageNumber)
      throws IOException {
    try {
      stripper.setStartPage(pageNumber); // 1-based, inclusive
      stripper.setEndPage(pageNumber);
      return stripper.getText(pdf);
    } catch (RuntimeException e) {
      throw new IOException(UNREADABLE, e);
    }
  }

  /** Lazy: called at most once, only by OcrPageReader (PAT-16 rule C-3); text-layer pages are never rendered. */
  private Supplier<BufferedImage> renderLazily(PDFRenderer renderer, PDPage page, int index) {
    return () -> {
      BufferedImage gray;
      try {
        gray =
            renderer.renderImageWithDPI(index, renderDpi(page), ImageType.GRAY); // honours /Rotate
      } catch (IOException | RuntimeException e) {
        throw unreadable(e); // e.g. JPEG 2000 image without codec
      }
      return preprocessor.forPdfPage(gray);
    };
  }

  /** DEC-EXT-11: ecsp.ocr.dpi unless the page would exceed MAX_RENDER_PIXELS; then the largest DPI that fits (>= 72). */
  float renderDpi(PDPage page) {
    PDRectangle box = page.getCropBox();
    double squareInches = (box.getWidth() / 72.0) * (box.getHeight() / 72.0);
    if (squareInches <= 0 || squareInches * dpi * dpi <= MAX_RENDER_PIXELS) return dpi;
    return (float)
        Math.max(MIN_RENDER_DPI, Math.floor(Math.sqrt(MAX_RENDER_PIXELS / squareInches)));
  }

  private static UncheckedIOException unreadable(Exception e) {
    Throwable root = e;
    while (root.getCause() != null && root.getCause() != root) root = root.getCause();
    LOG.log(
        System.Logger.Level.WARNING,
        "event=extract.unreadable kind=PDF exception={0}",
        root.getClass().getName());
    return new UncheckedIOException(
        UNREADABLE, new IOException(UNREADABLE)); // no library message (J-9)
  }

  private static void closeQuietly(PDDocument pdf) {
    try {
      pdf.close();
    } catch (IOException e) {
      LOG.log(System.Logger.Level.DEBUG, "event=extract.close.failed kind=PDF");
    }
  }
}
