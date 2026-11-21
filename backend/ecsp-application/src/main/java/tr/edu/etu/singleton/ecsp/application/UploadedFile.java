package tr.edu.etu.singleton.ecsp.application;

import java.util.Arrays;
import java.util.Objects;

/**
 * One multipart part, in memory only (FR-01.5). filename: the neutral part name (16.4.5), used ONLY for the extension check
 * in UploadChecks (8.2.3); never stored, logged or returned. The array is NOT copied (10 MB); the importer
 * owns it and wipes it in a finally block.
 */
public record UploadedFile(
    byte[] content, String filename /* nullable */, String contentType /* nullable */) {
  public UploadedFile {
    Objects.requireNonNull(content, "content");
  }

  /** Best-effort wipe of the part bytes; called by ApplicationImporter exactly once per file. */
  public void wipe() {
    Arrays.fill(content, (byte) 0);
  }

  @Override
  public String toString() {
    return "UploadedFile[" + content.length + " bytes]";
  } // J-12: no file name
}
