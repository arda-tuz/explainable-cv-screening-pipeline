package tr.edu.etu.singleton.ecsp.application;

import java.util.Arrays;
import java.util.Objects;

/**
 * One multipart part, in memory only (FR-01.5). filename: the part's file name as sent (16.4.5), used ONLY as an
 * anonymization seed (UploadChecks.seedName, 8.2.3, 9.22.3; the type comes from the content); never stored, logged or returned. The array is NOT copied (10 MB); the importer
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
