package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import net.sourceforge.lept4j.Pix;
import net.sourceforge.lept4j.util.LeptUtils;
import net.sourceforge.tess4j.ITessAPI;
import net.sourceforge.tess4j.TessAPI;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.Word;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.OcrFailedException;
import tr.edu.etu.singleton.ecsp.port.OcrHints;
import tr.edu.etu.singleton.ecsp.port.OcrResult;

/** Pattern: Adapter (Adapter) - PAT-07; Proxy (RealSubject) - PAT-17. Target: port.OcrEngine. Adaptee: Tess4J 5.20.0 (Tesseract 5 via JNA). */
public final class TesseractOcrAdapter implements OcrEngine {

  /** DEC-EXT-08: a page gets the Sauvola pass only below this pass-A confidence. */
  static final double SECOND_PASS_BELOW = 85.0;

  private static final System.Logger LOG = System.getLogger(TesseractOcrAdapter.class.getName());

  private enum Thresholding {
    OTSU("0"),
    SAUVOLA("2");
    final String value;

    Thresholding(String value) {
      this.value = value;
    }
  }

  private final Path tessdata; // nullable: TessdataLocator found nothing -> isAvailable() == false
  private final String languages; // ecsp.ocr.languages, "eng"
  private final int dpi; // ecsp.ocr.dpi, 300
  // null until first checked; native loading is checked once per process
  private volatile Boolean nativesLoaded;

  public TesseractOcrAdapter(
      Path tessdata /* nullable */, String languages, int dpi) { // loads no native library
    if (!Objects.requireNonNull(languages).matches("[a-z_]{3,8}(\\+[a-z_]{3,8})*"))
      throw new IllegalArgumentException("ecsp.ocr.languages must look like eng or eng+fra");
    if (dpi < 150 || dpi > 600) throw new IllegalArgumentException("ecsp.ocr.dpi must be 150..600");
    this.tessdata = tessdata;
    this.languages = languages;
    this.dpi = dpi;
  }

  /** Files are re-checked on every call (cheap, used by the health indicator 17.4); native loading only once. */
  @Override
  public boolean isAvailable() {
    if (tessdata == null || !traineddataPresent()) return false;
    Boolean loaded = nativesLoaded;
    if (loaded == null) {
      loaded = nativeLibrariesLoad();
      nativesLoaded = loaded; // benign race: every thread computes the same value
    }
    return loaded;
  }

  @Override
  public OcrResult recognize(BufferedImage page, OcrHints hints) {
    Objects.requireNonNull(page);
    Objects.requireNonNull(hints);
    if (tessdata == null)
      throw new OcrFailedException("ERR-OCR-FAILED"); // unreachable when startup check G7 passed
    try {
      OcrResult a =
          toResult(
              newTesseract(Thresholding.OTSU)
                  .getWords(page, ITessAPI.TessPageIteratorLevel.RIL_TEXTLINE));
      if (a.confidence() < SECOND_PASS_BELOW) {
        OcrResult b =
            toResult(
                newTesseract(Thresholding.SAUVOLA)
                    .getWords(page, ITessAPI.TessPageIteratorLevel.RIL_TEXTLINE));
        if (passYield(b) > passYield(a)) return b;
      }
      return a;
    } catch (
        RuntimeException
            e) { // library failures never leave the adapter untranslated (PAT-07 pitfall 3)
      LOG.log(
          System.Logger.Level.WARNING, "event=ocr.failed exception={0}", e.getClass().getName());
      throw new OcrFailedException("ERR-OCR-FAILED");
    } // an Error (e.g. UnsatisfiedLinkError) is NOT caught: it must stop the job
  }

  /** A NEW instance per pass: Tess4J objects are not thread-safe. */
  private Tesseract newTesseract(Thresholding thresholding) {
    Tesseract t = new Tesseract();
    t.setDatapath(tessdata.toString());
    t.setLanguage(languages);
    t.setOcrEngineMode(ITessAPI.TessOcrEngineMode.OEM_LSTM_ONLY);
    t.setPageSegMode(ITessAPI.TessPageSegMode.PSM_AUTO_OSD); // never the Tess4J default PSM 6
    t.setVariable("user_defined_dpi", Integer.toString(dpi));
    t.setVariable("thresholding_method", thresholding.value);
    return t;
  }

  /** Lines -> text (one line per line, blank line at paragraph ends) and the character-weighted mean confidence. */
  static OcrResult toResult(List<Word> lines) {
    StringBuilder text = new StringBuilder();
    double weighted = 0;
    int characters = 0;
    for (Word line : lines) {
      String raw = line.getText();
      if (raw == null) continue;
      int n = nonSpace(raw);
      if (n == 0) continue; // e.g. the "\f" page-separator pseudo-word
      text.append(raw.strip()).append('\n');
      if (raw.endsWith("\n\n")) text.append('\n'); // Tesseract paragraph end
      weighted += Math.max(0f, Math.min(100f, line.getConfidence())) * n;
      characters += n;
    }
    String t = text.toString().strip();
    return new OcrResult(t, characters == 0 ? 0.0 : weighted / characters, characters, words(t));
  }

  /** DEC-EXT-08 selector Y = confidence x characters (not named yield: a restricted identifier since Java 14). */
  private static double passYield(OcrResult r) {
    return r.confidence() * r.characters();
  }

  private static int nonSpace(String s) {
    return (int)
        s.codePoints()
            .filter(cp -> !Character.isWhitespace(cp) && !Character.isSpaceChar(cp))
            .count();
  }

  /** Same definition as PageText.wordCount (5.5.1). */
  private static int words(String s) {
    int words = 0;
    boolean inRun = false, hasLetter = false;
    for (int i = 0; i < s.length(); ) {
      int cp = s.codePointAt(i);
      i += Character.charCount(cp);
      if (Character.isLetterOrDigit(cp)) {
        inRun = true;
        hasLetter |= Character.isLetter(cp);
      } else {
        if (inRun && hasLetter) words++;
        inRun = false;
        hasLetter = false;
      }
    }
    return (inRun && hasLetter) ? words + 1 : words;
  }

  /** {@code <lang>.traineddata} for every configured language plus osd.traineddata, each a non-empty regular file. */
  private boolean traineddataPresent() {
    for (String lang : (languages + "+osd").split("\\+")) {
      Path file = tessdata.resolve(lang + ".traineddata");
      try {
        if (!Files.isRegularFile(file) || Files.size(file) == 0) return false;
      } catch (IOException e) {
        return false;
      }
    }
    return true;
  }

  /** Loads libtesseract (TessVersion) and libleptonica (a Pix round trip) through JNA. */
  private static boolean nativeLibrariesLoad() {
    try {
      String version = TessAPI.INSTANCE.TessVersion();
      Pix pix = LeptUtils.convertImageToPix(new BufferedImage(8, 8, BufferedImage.TYPE_BYTE_GRAY));
      LeptUtils.disposePix(pix);
      LOG.log(System.Logger.Level.INFO, "event=ocr.native.loaded tesseract={0}", version);
      return true;
    } catch (LinkageError
        | RuntimeException
        | IOException e) { // UnsatisfiedLinkError, NoClassDefFoundError, JNA errors
      LOG.log(
          System.Logger.Level.WARNING,
          "event=ocr.native.unavailable exception={0}",
          e.getClass().getName());
      return false;
    }
  }
}
