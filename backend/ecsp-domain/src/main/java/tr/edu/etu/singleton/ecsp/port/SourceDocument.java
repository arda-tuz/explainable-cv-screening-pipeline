package tr.edu.etu.singleton.ecsp.port;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Objects;

/**
 * One accepted upload, held in memory only (FR-01.5): never persisted, never logged, never returned.
 * fileName: the multipart part's file name as sent by the client (nullable); used ONLY as an anonymization seed
 * (DocumentHints, 9.22.3) and never stored, logged or echoed. Created only by application.intake.UploadChecks;
 * wiped by ApplicationImporter in a finally block (section 13). Not a pattern participant. toString prints kind and
 * size only (J-12).
 */
public record SourceDocument(DocumentKind kind, byte[] content, String fileName /* nullable */) {

  public SourceDocument {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(content, "content");
    if (content.length == 0) throw new IllegalArgumentException("ERR-UPLOAD-EMPTY");
    content = content.clone(); // the caller's array is not shared
  }

  /** Defensive copy (at most ecsp.upload.max-file-bytes = 10 MB). */
  @Override
  public byte[] content() {
    return content.clone();
  }

  public int sizeBytes() {
    return content.length;
  }

  /** Stream over the internal copy (no second copy); used to write the private temp file of a DOCX/ODT (8.4.1). */
  public InputStream openStream() {
    return new ByteArrayInputStream(content);
  }

  /** Best-effort wipe of the in-memory copy; called exactly once, in ApplicationImporter's finally block or on rejection. */
  public void discard() {
    Arrays.fill(content, (byte) 0);
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof SourceDocument s
        && kind == s.kind
        && Arrays.equals(content, s.content)
        && Objects.equals(fileName, s.fileName);
  }

  @Override
  public int hashCode() {
    return 31 * kind.hashCode() + Arrays.hashCode(content);
  }

  @Override
  public String toString() {
    return "SourceDocument[" + kind + ", " + content.length + " bytes]";
  }
}
