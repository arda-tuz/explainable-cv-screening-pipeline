package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** tessdata auto-detection (17.5.3). Not a pattern participant. */
public final class TessdataLocator {

  static final List<String> CANDIDATES =
      List.of(
          "/usr/share/tesseract-ocr/5/tessdata",
          "/usr/share/tesseract-ocr/4.00/tessdata",
          "/opt/homebrew/share/tessdata",
          "/usr/local/share/tessdata");

  /** Last candidate of 17.5.3 (the executable JAR run outside the container); only read here, never passed on. */
  static final String PREFIX_VARIABLE = "TESSDATA_PREFIX";

  private TessdataLocator() {}

  /**
   * configured not blank -> that path as given (validity is reported by OcrEngine.isAvailable(), startup guard G7);
   * blank -> the first candidate holding {@code <lang>.traineddata} for every language and osd.traineddata; null if none.
   */
  public static Path locate(String configured /* blank = auto */, String languages) {
    if (configured != null && !configured.isBlank())
      return Path.of(configured.trim()).toAbsolutePath().normalize();
    List<String> candidates = new ArrayList<>(CANDIDATES);
    String prefix = System.getenv(PREFIX_VARIABLE);
    if (prefix != null && !prefix.isBlank()) candidates.add(prefix.trim());
    for (String candidate : candidates) {
      Path dir = Path.of(candidate).toAbsolutePath().normalize();
      if (qualifies(dir, languages)) return dir;
    }
    return null;
  }

  private static boolean qualifies(Path dir, String languages) {
    if (!Files.isDirectory(dir)) return false;
    for (String lang : (languages + "+osd").split("\\+"))
      if (!Files.isRegularFile(dir.resolve(lang + ".traineddata"))) return false;
    return true;
  }
}
