package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;

/**
 * Anonymization seeds that are NOT part of the CV text (DEC-INPUT-FORMATS, DEC-ANON-ENSEMBLE): the
 * upload file name as sent by the client, document metadata values (PDF Author/Title/Subject; DOCX
 * creator/lastModifiedBy/title; ODT initial-creator/creator/title) and hyperlink targets. Read by
 * stage 2 only to find names (9.22.3); never forwarded to an LLM, never persisted (ExtractedText is
 * memory only), never logged. toString prints counts only (J-12).
 */
public record DocumentHints(
    String fileName /* nullable */, List<String> metadataValues, List<String> linkTargets) {

  public static final int MAX_VALUES = 50;
  public static final int MAX_VALUE_CHARS = 2_000;

  public DocumentHints {
    if (fileName != null) singleLine(fileName, 255, "DocumentHints.fileName");
    metadataValues = listCopy(metadataValues, MAX_VALUES, "DocumentHints.metadataValues");
    linkTargets = listCopy(linkTargets, MAX_VALUES, "DocumentHints.linkTargets");
    for (String v : metadataValues) boundedText(v, MAX_VALUE_CHARS, "DocumentHints.metadataValues");
    for (String v : linkTargets) boundedText(v, MAX_VALUE_CHARS, "DocumentHints.linkTargets");
  }

  public static DocumentHints none() {
    return new DocumentHints(null, List.of(), List.of());
  }

  @Override
  public String toString() {
    return "DocumentHints[fileName="
        + (fileName != null)
        + ", metadata="
        + metadataValues.size()
        + ", links="
        + linkTargets.size()
        + "]";
  }
}
