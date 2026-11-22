package tr.edu.etu.singleton.ecsp.application.intake;

import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.port.DocumentFacts;
import tr.edu.etu.singleton.ecsp.port.DocumentKind;
import tr.edu.etu.singleton.ecsp.port.DocumentProbe;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;

/**
 * UC-01 step 2 / alternative flow 2a: ordered, cheap-first upload checks. Deliberately a list idiom and NOT a second
 * Chain of Responsibility placement (DEC-PAT-34). Never throws for bad content: every rejection is a Rejected result,
 * so one bad file never stops the batch (FR-01.6). The duplicate check (same SHA-256 already imported for the posting,
 * DEC-APP-15) is the importer's (13), after these checks.
 */
public final class UploadChecks {

  /** Upper bounds of the two configuration keys (17.1.3, FR-01.1); 10 pages = profile.ExtractedText.MAX_PAGES. */
  public static final long MAX_FILE_BYTES_LIMIT = 10_485_760L;

  public static final int MAX_PAGES_LIMIT = 10;

  private final long maxFileBytes; // ecsp.upload.max-file-bytes (10485760)
  private final int maxPages; // ecsp.upload.max-pages (10)
  private final DocumentProbe probe; // PdfBoxDocumentProbe (Adapter, 8.2.4): PDFs only
  static final int MAX_FILE_NAME_CHARS = 255; // DocumentHints.fileName

  private final FileTypeDetector types = new FileTypeDetector();
  private final OfficeZipGuard zipGuard = new OfficeZipGuard();

  public UploadChecks(long maxFileBytes, int maxPages, DocumentProbe probe) {
    if (maxFileBytes < 1 || maxFileBytes > MAX_FILE_BYTES_LIMIT)
      throw new IllegalArgumentException("ecsp.upload.max-file-bytes must be 1..10485760");
    if (maxPages < 1
        || maxPages > MAX_PAGES_LIMIT) // ExtractedText rejects more than 10 pages (5.5.1)
    throw new IllegalArgumentException("ecsp.upload.max-pages must be 1..10");
    this.maxFileBytes = maxFileBytes;
    this.maxPages = maxPages;
    this.probe = Objects.requireNonNull(probe);
  }

  /** Outcome of the checks for one file. */
  public sealed interface Result {}

  /** The file may enter the pipeline; the importer owns (and later discards) the document. */
  public record Accepted(SourceDocument document, DocumentFacts facts) implements Result {
    public Accepted {
      Objects.requireNonNull(document);
      Objects.requireNonNull(facts);
    }
  }

  /** UC-01 2a: no application is created; errorCode is one of the ERR-UPLOAD-* codes of 8.2.5. */
  public record Rejected(String errorCode) implements Result {
    public Rejected {
      Objects.requireNonNull(errorCode);
    }
  }

  /**
   * bytes: the part content; filename: the part's file name as sent (nullable), kept in memory as an anonymization seed
   * only (SourceDocument.fileName, 9.22.3); contentType: nullable, not used for detection (DEC-EXT-01).
   */
  public Result check(byte[] bytes, String filename, String contentType) {
    if (bytes == null || bytes.length == 0) return new Rejected("ERR-UPLOAD-EMPTY"); // 1
    if (bytes.length > maxFileBytes) return new Rejected("ERR-UPLOAD-TOO-LARGE"); // 2
    Optional<DocumentKind> kind = types.detect(bytes); // 3
    if (kind.isEmpty()) return new Rejected("ERR-UPLOAD-UNSUPPORTED-TYPE");
    SourceDocument document = new SourceDocument(kind.get(), bytes, seedName(filename));
    DocumentFacts facts = switch (kind.get()) { // 4
          case PDF -> probe.probe(document); // 4a library side
          case DOCX, ODT ->
              switch (zipGuard.check(bytes, kind.get())) { // 4b zip pre-guard
                case SAFE -> DocumentFacts.officePackage();
                case ENCRYPTED -> DocumentFacts.passwordProtected();
                case UNSAFE -> DocumentFacts.unreadable();
              };
        };
    if (facts.encrypted()) return reject(document, "ERR-UPLOAD-ENCRYPTED"); // 5
    if (!facts.readable() || facts.pageCount() < 1)
      return reject(document, "ERR-UPLOAD-CORRUPT"); // 6
    if (facts.pageCount() > maxPages) return reject(document, "ERR-UPLOAD-TOO-MANY-PAGES"); // 7
    return new Accepted(document, facts);
  }

  private static Rejected reject(SourceDocument document, String code) {
    document.discard();
    return new Rejected(code);
  }

  /**
   * The client's file name is only a seed of the anonymizer (9.22.3), so a name DocumentHints cannot hold (blank, longer
   * than 255 characters, a control character such as a line break) is dropped instead of failing a valid CV later.
   */
  static String seedName(String filename) {
    if (filename == null || filename.isBlank() || filename.length() > MAX_FILE_NAME_CHARS)
      return null;
    return filename.chars().anyMatch(Character::isISOControl) ? null : filename;
  }
}
