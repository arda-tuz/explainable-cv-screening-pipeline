package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import tr.edu.etu.singleton.ecsp.port.SourceDocument;

/**
 * The one temporary file of a DOCX/ODT upload (DEC-EXT-15 exception): owner-only permissions where the file system
 * supports POSIX, never a name derived from the upload, deleted in close() (try-with-resources), so the bytes exist on
 * disk only while the guard and the parser run. Never logs the path.
 */
final class OfficeTempFile implements AutoCloseable {

  private final Path path;

  private OfficeTempFile(Path path) {
    this.path = path;
  }

  static OfficeTempFile of(SourceDocument document) {
    try {
      Path p =
          FileSystems.getDefault().supportedFileAttributeViews().contains("posix")
              ? Files.createTempFile(
                  "ecsp-office-",
                  ".bin",
                  PosixFilePermissions.asFileAttribute(
                      PosixFilePermissions.fromString("rw-------")))
              : Files.createTempFile("ecsp-office-", ".bin");
      try (InputStream in = document.openStream()) {
        Files.copy(in, p, StandardCopyOption.REPLACE_EXISTING);
      }
      return new OfficeTempFile(p);
    } catch (IOException e) {
      throw new UncheckedIOException(
          "ERR-DOCUMENT-UNREADABLE", new IOException("ERR-DOCUMENT-UNREADABLE"));
    }
  }

  Path path() {
    return path;
  }

  @Override
  public void close() {
    try {
      Files.deleteIfExists(path);
    } catch (IOException e) {
      System.getLogger(OfficeTempFile.class.getName())
          .log(System.Logger.Level.WARNING, "event=extract.temp.delete.failed");
    }
  }
}
