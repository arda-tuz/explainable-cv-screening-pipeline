package tr.edu.etu.singleton.ecsp.port;

import java.util.Objects;

/**
 * Result value of OcrEngine.recognize (vocabulary of the PAT-07 Target and the PAT-17 Subject; not a participant, 3.4.1).
 * text: recognised text, lines separated by "\n", paragraphs by one blank line, stripped.
 * confidence: 0-100, character-weighted mean of the line confidences (0.0 when nothing was recognised).
 * characters: non-whitespace code points of text. words: maximal letter-or-digit runs containing a letter (PageText.wordCount).
 */
public record OcrResult(String text, double confidence, int characters, int words) {
  public OcrResult {
    Objects.requireNonNull(text);
    if (confidence < 0 || confidence > 100)
      throw new IllegalArgumentException("0 <= confidence <= 100");
    if (characters < 0 || words < 0)
      throw new IllegalArgumentException("counts must not be negative");
  }

  @Override
  public String toString() {
    return "OcrResult[chars=" + characters + ", words=" + words + ", conf=" + confidence + "]";
  }
}
