package tr.edu.etu.singleton.ecsp.anonymization;

import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;

/**
 * The header zone (9.22.2): the lines before the first section heading in extraction order (where CVs put the name and
 * the contact block). Without a heading in the first MAX_SCAN_LINES non-empty lines it is the first FALLBACK_LINES
 * non-empty lines. A heading is a line of at most 60 characters whose folded words form an entry of
 * section-headings.txt or reference-headings.txt.
 */
public final class HeaderZone {

  static final int MAX_SCAN_LINES = 40;
  static final int FALLBACK_LINES = 12;
  static final int MAX_HEADING_CHARS = 60;

  private HeaderZone() {}

  /** End offset (exclusive) of the header zone in the normalized text. */
  public static int end(String text, Lexicon lexicon) {
    int offset = 0, nonEmpty = 0, fallbackEnd = text.length();
    for (String line : text.split("\n", -1)) {
      String key = TextFold.fold(line).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
      if (!key.isEmpty()) {
        if (line.strip().length() <= MAX_HEADING_CHARS && lexicon.isSectionHeading(key))
          return offset;
        nonEmpty++;
        if (nonEmpty == FALLBACK_LINES)
          fallbackEnd = Math.min(text.length(), offset + line.length());
        if (nonEmpty >= MAX_SCAN_LINES) break;
      }
      offset += line.length() + 1;
    }
    return Math.min(fallbackEnd, text.length());
  }
}
