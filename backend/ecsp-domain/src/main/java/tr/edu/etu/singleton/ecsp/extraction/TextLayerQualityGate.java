package tr.edu.etu.singleton.ecsp.extraction;

/** Decides whether a PDF page's text layer is usable or the page needs OCR. Not a pattern role (a helper of TextLayerPageReader). */
public final class TextLayerQualityGate {

  static final double MAX_BAD_CHAR_RATIO = 0.05; // fixed thresholds
  static final double MIN_LETTER_RATIO = 0.50;
  static final double MIN_VOWEL_RATIO = 0.15;
  static final double MAX_VOWEL_RATIO = 0.65;
  static final double BIG_IMAGE_COVERAGE = 0.80;
  static final int BIG_IMAGE_MAX_LETTERS = 150;

  /** Latin vowels incl. common accented forms (BMP code points only). */
  private static final String VOWELS = "aeiouyöüâêîôûéèëáàäíìïóòúùAEIOUYÖÜÂÊÎÔÛÉÈËÁÀÄÍÌÏÓÒÚÙ";

  private final int minLetters; // ecsp.ocr.min-text-chars-per-page (default 25)

  public TextLayerQualityGate(int minLetters) {
    if (minLetters < 1)
      throw new IllegalArgumentException("ecsp.ocr.min-text-chars-per-page must be >= 1");
    this.minLetters = minLetters;
  }

  public boolean accepts(String textLayer, double imageCoverage) {
    int letters = 0, nonSpace = 0, bad = 0, latin = 0, vowels = 0;
    for (int i = 0; i < textLayer.length(); ) {
      int cp = textLayer.codePointAt(i);
      i += Character.charCount(cp);
      if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) continue;
      nonSpace++;
      if (isBad(cp)) {
        bad++;
        continue;
      }
      if (Character.isLetter(cp)) {
        letters++;
        if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN) {
          latin++;
          if (VOWELS.indexOf(cp) >= 0) vowels++;
        }
      }
    }
    if (letters < minLetters || nonSpace == 0) return false; // G-1
    if ((double) bad / nonSpace > MAX_BAD_CHAR_RATIO) return false; // G-2
    if ((double) letters / nonSpace < MIN_LETTER_RATIO) return false; // G-3
    if (latin * 2 >= letters) { // G-4 only for mostly Latin text
      double vowelRatio = (double) vowels / latin;
      if (vowelRatio < MIN_VOWEL_RATIO || vowelRatio > MAX_VOWEL_RATIO) return false;
    }
    // G-5 full-page image with a tiny text layer
    return !(imageCoverage >= BIG_IMAGE_COVERAGE && letters < BIG_IMAGE_MAX_LETTERS);
  }

  /** U+FFFD, private use, unassigned, unpaired surrogates, C0/C1 controls except \n \r \t \f. */
  private static boolean isBad(int cp) {
    if (cp == 0xFFFD) return true;
    int type = Character.getType(cp);
    if (type == Character.PRIVATE_USE
        || type == Character.UNASSIGNED
        || type == Character.SURROGATE) return true;
    return type == Character.CONTROL && cp != '\n' && cp != '\r' && cp != '\t' && cp != '\f';
  }
}
