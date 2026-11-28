package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * Extraction fidelity of the three document types (E2E-53, E2E-54, E2E-55, E2E-102; AC-8-02, AC-8-03, AC-8-07,
 * AC-8-15): accents and ligatures, reading order of sidebar layouts, the confidence of a multi-page OCR document and
 * the 40-letter minimum of the OCR gate.
 */
class TextExtractionFidelityTest extends E2ETestBase {

  /** Words of a neutral sentence that names nobody, for the letter boundary documents. */
  private static final String[] WORDS = {
    "Built", "reliable", "payment", "services", "for", "regional", "banks", "with", "small", "teams"
  };

  @TempDir Path tmp;

  // ---- E2E-53 -------------------------------------------------------------------------------

  @Test
  void accentsAndLigatures() {
    long postingId = newPosting("P02");
    for (String cv : List.of("CV04", "CV13", "CV17")) {
      String text = anonymizedText(importItem(postingId, Samples.cv(cv)));
      JsonNode accented = Samples.manifestEntry(cv).path("accentedWords");
      assertThat(accented).as("%s lists accented words", cv).isNotEmpty();
      for (JsonNode word : accented) assertThat(text).as(cv).contains(word.asString());
      assertThat(text.codePoints().filter(c -> c >= 0xFB00 && c <= 0xFB06).count())
          .as("%s: Latin ligatures U+FB00..U+FB06", cv)
          .isZero();
    }
  }

  // ---- E2E-54 -------------------------------------------------------------------------------

  @Test
  void sidebarReadingOrder() {
    long postingId = newPosting("P01");
    for (String cv : List.of("CV03", "CV04", "CV05")) {
      String text = anonymizedText(importItem(postingId, Samples.cv(cv)));
      List<String> lines = List.of(text.split("\\R", -1));
      int from = -1;
      int previousLine = -1;
      for (JsonNode probe : Samples.manifestEntry(cv).path("readingOrderProbes")) {
        int at = text.indexOf(probe.asString(), from + 1);
        assertThat(at).as("%s: %s after offset %d", cv, probe.asString(), from).isGreaterThan(from);
        int line = lineOf(text, at);
        // a sidebar line and a main-column line never share one line (no interleaving)
        assertThat(line)
            .as("%s: %s on its own line", cv, probe.asString())
            .isNotEqualTo(previousLine);
        assertThat(lines.get(line)).contains(probe.asString());
        from = at;
        previousLine = line;
      }
    }
  }

  // ---- E2E-55 -------------------------------------------------------------------------------

  @Test
  void multiPageOcrConfidence() {
    long postingId = newPosting("P01");
    long id = importItem(postingId, Samples.cv("CV11")).path("applicationId").asLong();

    JsonNode facts = parsingRecord(id).path("facts");
    assertThat(facts.path("pagesOcr").asString()).isEqualTo("2");
    assertThat(facts.path("pagesTextLayer").asString()).isEqualTo("0");
    double confidence = Double.parseDouble(facts.path("ocrConfidence").asString());
    assertThat(confidence).isBetween(0.0, 100.0);
    double view = api.application(id).path("ocrConfidence").asDouble();
    assertThat(String.format(Locale.ROOT, "%.1f", confidence))
        .isEqualTo(String.format(Locale.ROOT, "%.1f", view));
  }

  // ---- E2E-102 ------------------------------------------------------------------------------

  @Test
  void totalLetterBoundary() {
    long postingId = newPosting("P01");

    ImportResponse below =
        api.upload(postingId, Samples.textDocx(tmp, "letters-39", textWithLetters(39)));
    JsonNode belowItem = below.body().path("items").get(0);
    assertThat(belowItem.path("created").asBoolean()).as(belowItem.toString()).isTrue();
    assertThat(belowItem.path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
    assertThat(belowItem.path("errorCode").asString()).isEqualTo("ERR-NO-TEXT");

    JsonNode atItem =
        importItem(postingId, Samples.textDocx(tmp, "letters-40", textWithLetters(40)));
    long id = atItem.path("applicationId").asLong();
    assertThat(parsingRecord(id).path("status").asString()).isEqualTo("COMPLETED");
    JsonNode application = api.application(id);
    String status = application.path("status").asString();
    assertThat(status).isIn("ANONYMIZED", "NEEDS_REVIEW");
    if (status.equals("NEEDS_REVIEW"))
      assertThat(strings(application.path("reviewDetails"))).containsExactly("NAME_NOT_FOUND");
  }

  // ---- helpers ------------------------------------------------------------------------------

  private JsonNode importItem(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    return item;
  }

  private String anonymizedText(JsonNode item) {
    return api.application(item.path("applicationId").asLong()).path("anonymizedText").asString("");
  }

  private JsonNode parsingRecord(long id) {
    for (JsonNode s : api.explanation(id).path("stages"))
      if ("PARSING".equals(s.path("stage").asString())) return s.path("record");
    throw new AssertionError("no PARSING stage in the explanation");
  }

  private static int lineOf(String text, int offset) {
    int line = 0;
    for (int i = 0; i < offset; i++) if (text.charAt(i) == '\n') line++;
    return line;
  }

  /** A sentence with exactly {@code letters} letters (6.9.1 counts letters only); the last word is cut to fit. */
  static String textWithLetters(int letters) {
    StringBuilder out = new StringBuilder();
    int left = letters;
    for (int i = 0; left > 0; i++) {
      String word = WORDS[i % WORDS.length];
      if (out.length() > 0) out.append(' ');
      out.append(word, 0, Math.min(word.length(), left));
      left -= Math.min(word.length(), left);
    }
    return out.append(" 2019 - 2024.").toString();
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }
}
