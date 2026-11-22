package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.io.IOException;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import tr.edu.etu.singleton.ecsp.port.DocumentFacts;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;
import tr.edu.etu.singleton.ecsp.port.DocumentProbe;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;

/**
 * Pattern: Adapter (Adapter) - PAT-07. Target: port.DocumentProbe. Adaptee: PDFBox 3 Loader (PDF structure).
 * PDFs only (DOCX/ODT: OfficeZipGuard). Translates every library failure into DocumentFacts; never throws for bad
 * content; logs exception class names only.
 */
public final class PdfBoxDocumentProbe implements DocumentProbe {

  private static final System.Logger LOG = System.getLogger(PdfBoxDocumentProbe.class.getName());

  /** Above this many pages the tree is not walked (max-pages is at most 10, 17.1.3): the count alone rejects it. */
  private static final int PAGE_WALK_LIMIT = 64;

  public PdfBoxDocumentProbe() {
    ImageIO.setUseCache(false); // DEC-EXT-15: PDF images are never cached on disk
  }

  @Override
  public DocumentFacts probe(SourceDocument document) {
    if (document.kind() != DocumentKind.PDF)
      throw new IllegalArgumentException("PdfBoxDocumentProbe reads PDF only");
    try (PDDocument pdf =
        Loader.loadPDF(document.content(), "", null, null, IOUtils.createMemoryOnlyStreamCache())) {
      int declared = pdf.getNumberOfPages();
      if (declared < 1) return DocumentFacts.unreadable();
      if (declared > PAGE_WALK_LIMIT) return DocumentFacts.pdf(declared);
      int walked = 0;
      for (PDPage page : pdf.getPages()) { // forces every page dictionary to resolve
        PDRectangle box = page.getCropBox();
        if (box == null || box.getWidth() <= 0 || box.getHeight() <= 0)
          return DocumentFacts.unreadable();
        walked++;
      }
      return walked == declared ? DocumentFacts.pdf(declared) : DocumentFacts.unreadable();
    } catch (InvalidPasswordException e) { // a user password is required (empty password was tried)
      return DocumentFacts.passwordProtected();
    } catch (IOException | RuntimeException e) { // truncated, not a PDF body, broken xref/page tree
      LOG.log(
          System.Logger.Level.INFO,
          "event=intake.probe.unreadable kind=PDF exception={0}",
          e.getClass().getName());
      return DocumentFacts.unreadable();
    }
  }
}
