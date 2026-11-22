package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipFile;
import org.apache.tika.exception.TikaException;
import org.apache.tika.exception.WriteLimitReachedException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.Office;
import org.apache.tika.metadata.Property;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.parser.microsoft.ooxml.OOXMLParser;
import org.apache.tika.parser.odf.OpenDocumentParser;
import org.apache.tika.sax.BodyContentHandler;
import org.apache.tika.sax.ContentHandlerDecorator;
import org.apache.tika.sax.WriteOutContentHandler;
import org.xml.sax.Attributes;
import org.xml.sax.ContentHandler;
import org.xml.sax.SAXException;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;
import tr.edu.etu.singleton.ecsp.port.TextExtractor;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;
import tr.edu.etu.singleton.ecsp.profile.ExtractedText;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/**
 * Pattern: Adapter (Adapter) - PAT-07. Target: port.TextExtractor. Adaptees: Apache Tika 4.1.0 OOXMLParser (DOCX) and
 * OpenDocumentParser (ODT), instantiated directly (never AutoDetectParser, no OCR module). Body text only, as ONE page
 * (method OFFICE_TEXT): headers and footers, tables cell by cell and text-box text once, in document order. Document
 * metadata (creator, last author, title) and hyperlink targets are read into DocumentHints as anonymization seeds and
 * are never part of the text. Embedded images are never decoded; their count is the number of media parts. The zip
 * pre-guard (OfficeZipGuard) already accepted these bytes at intake. Every library failure, the text cap and the
 * wall-clock bound leave as ERR-DOCUMENT-UNREADABLE.
 */
public final class TikaOfficeTextExtractor implements TextExtractor {

  /** Twice the anonymizer cap (DEC-ANON-06): a longer document is not a CV and is refused as unreadable. */
  static final int MAX_EXTRACT_CHARS = 400_000;

  // the default of ecsp.ocr.page-timeout (DEC-EXT-17)
  static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);
  static final int MAX_LINKS = 50;
  static final int MAX_METADATA_VALUE_CHARS = 200;
  private static final String UNREADABLE = "ERR-DOCUMENT-UNREADABLE";
  static final String TEXT_TOO_LONG = "ERR-UPLOAD-TEXT-TOO-LONG";
  private static final List<Property> SEED_PROPERTIES =
      List.of(
          TikaCoreProperties.CREATOR,
          TikaCoreProperties.MODIFIER,
          TikaCoreProperties.TITLE,
          Office.AUTHOR,
          Office.INITIAL_AUTHOR,
          Office.LAST_AUTHOR);
  private static final System.Logger LOG =
      System.getLogger(TikaOfficeTextExtractor.class.getName());

  private final SectionSplitter sections;
  private final Duration timeout;

  public TikaOfficeTextExtractor(SectionSplitter sections) {
    this(sections, DEFAULT_TIMEOUT);
  }

  /** timeout: the extraction bound; EcspAssembly passes ecsp.ocr.page-timeout (the one extraction timeout). */
  public TikaOfficeTextExtractor(SectionSplitter sections, Duration timeout) {
    this.sections = Objects.requireNonNull(sections);
    this.timeout = Objects.requireNonNull(timeout);
  }

  private record Parsed(String text, int mediaParts, List<String> metadata, List<String> links) {}

  @Override
  public ExtractedText extract(SourceDocument document) {
    if (!document.kind().isOfficePackage())
      throw new IllegalArgumentException("TikaOfficeTextExtractor reads DOCX/ODT only");
    Parsed parsed;
    try (OfficeTempFile file = OfficeTempFile.of(document)) {
      CompletableFuture<Parsed> f = new CompletableFuture<>();
      Thread worker =
          Thread.ofVirtual()
              .name("ecsp-office")
              .start(
                  () -> {
                    try {
                      f.complete(parse(file.path(), document));
                    } catch (Throwable t) {
                      f.completeExceptionally(t);
                    }
                  });
      try {
        parsed = f.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
      } catch (TimeoutException e) {
        worker.interrupt(); // the guard's caps bound how long it can still run
        throw unreadable("timeout");
      } catch (ExecutionException e) {
        // OutOfMemoryError stops the job (PAT-01 pitfall 2)
        if (e.getCause() instanceof Error error) throw error;
        if (e.getCause() instanceof UncheckedIOException u) throw u;
        throw unreadable(e.getCause().getClass().getName());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw unreadable("interrupted");
      }
    }
    String text = PageTextNormalizer.normalize(parsed.text());
    DocumentHints hints = new DocumentHints(document.fileName(), parsed.metadata(), parsed.links());
    return sections.assemble(
        List.of(new PageText(1, text, ExtractionMethod.OFFICE_TEXT, null)),
        parsed.mediaParts(),
        hints);
  }

  private static Parsed parse(Path file, SourceDocument document) {
    Parser parser =
        switch (document.kind()) {
          case DOCX -> new OOXMLParser();
          case ODT -> new OpenDocumentParser();
          case PDF -> throw new IllegalArgumentException("not an office package");
        };
    WriteOutContentHandler sink = new WriteOutContentHandler(MAX_EXTRACT_CHARS);
    LinkCollector links = new LinkCollector(sink);
    Metadata metadata = new Metadata();
    try (TikaInputStream in = TikaInputStream.get(file, metadata)) {
      parser.parse(in, new BodyContentHandler(links), metadata, new ParseContext());
    } catch (SAXException e) {
      if (WriteLimitReachedException.isWriteLimitReached(e)) throw textTooLong("OFFICE");
      throw unreadable(e.getClass().getName());
    } catch (TikaException
        | IOException
        | RuntimeException e) { // EncryptedDocumentException, broken XML, ...
      throw unreadable(e.getClass().getName());
    }
    return new Parsed(
        sink.toString(), mediaParts(file, document), seeds(metadata), links.targets());
  }

  /** Embedded images = entries under word/media/ (DOCX) or Pictures/ (ODT); counted from the central directory, never decoded. */
  private static int mediaParts(Path file, SourceDocument document) {
    String prefix =
        document.kind() == tr.edu.etu.singleton.ecsp.port.DocumentKind.DOCX
            ? "word/media/"
            : "Pictures/";
    try (ZipFile zip = new ZipFile(file.toFile())) {
      return (int)
          zip.stream().filter(e -> !e.isDirectory() && e.getName().startsWith(prefix)).count();
    } catch (IOException e) {
      return 0;
    }
  }

  /** Metadata values that may name the candidate (seeds only, 9.22.3); blank and over-long values are dropped. */
  private static List<String> seeds(Metadata metadata) {
    Set<String> out = new LinkedHashSet<>();
    for (Property p : SEED_PROPERTIES)
      for (String v : metadata.getValues(p))
        if (v != null && !v.isBlank() && v.length() <= MAX_METADATA_VALUE_CHARS) out.add(v.strip());
    return List.copyOf(out);
  }

  private static UncheckedIOException unreadable(String cause) {
    // class names and codes only (J-9)
    LOG.log(System.Logger.Level.WARNING, "event=extract.unreadable kind=OFFICE cause={0}", cause);
    return new UncheckedIOException(UNREADABLE, new IOException(UNREADABLE));
  }

  /** More than MAX_EXTRACT_CHARS characters of text (any document type; also used by PdfBoxTextExtractor). */
  static UncheckedIOException textTooLong(String kind) {
    LOG.log(
        System.Logger.Level.WARNING,
        "event=extract.too-long kind={0} limit={1}",
        kind,
        MAX_EXTRACT_CHARS);
    return new UncheckedIOException(TEXT_TOO_LONG, new IOException(TEXT_TOO_LONG));
  }

  /**
   * Collects hyperlink targets (XHTML a/@href that Tika emits for w:hyperlink and text:a). Text passes
   * through unchanged, with two separators Tika leaves out: a line break after h1..h6 (ODT text:h
   * would otherwise run into the next paragraph) and a space between two adjacent spans (ODT image
   * title and description).
   */
  private static final class LinkCollector extends ContentHandlerDecorator {
    private static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4", "h5", "h6");

    private final Set<String> targets = new LinkedHashSet<>(); // a DOCX hyperlink can appear twice
    private boolean afterSpan; // the last event was the end of a span

    LinkCollector(ContentHandler next) {
      super(next);
    }

    @Override
    public void startElement(String uri, String localName, String qName, Attributes atts)
        throws SAXException {
      if ("span".equals(localName) && afterSpan) super.characters(new char[] {' '}, 0, 1);
      afterSpan = false;
      if ("a".equals(localName) && targets.size() < MAX_LINKS) {
        String href = atts.getValue("href");
        // longer targets would break the DocumentHints invariant (MAX_VALUE_CHARS); such a link is
        // no useful seed
        if (href != null
            && !href.isBlank()
            && !href.startsWith("#")
            && href.strip().length() <= DocumentHints.MAX_VALUE_CHARS) targets.add(href.strip());
      }
      super.startElement(uri, localName, qName, atts);
    }

    @Override
    public void endElement(String uri, String localName, String qName) throws SAXException {
      super.endElement(uri, localName, qName);
      if (HEADINGS.contains(localName)) super.characters(new char[] {'\n'}, 0, 1);
      afterSpan = "span".equals(localName);
    }

    @Override
    public void characters(char[] ch, int start, int length) throws SAXException {
      afterSpan = false;
      super.characters(ch, start, length);
    }

    List<String> targets() {
      return List.copyOf(targets);
    }
  }
}
