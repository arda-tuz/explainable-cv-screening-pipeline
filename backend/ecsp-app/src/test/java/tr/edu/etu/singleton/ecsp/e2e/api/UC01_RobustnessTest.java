package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * UC-01 robustness of anonymization and extraction on large and pathological input (18.5.1, E2E-76): a 10-page CV is
 * anonymized within its budget by every detector, a pathological text never fails the batch and an over-long
 * document is rejected with its own code (AC-ANON-10, FR-01.6, 9.18, 8.16).
 */
class UC01_RobustnessTest extends E2ETestBase {

  private static final int TEN_PAGES = 40_000; // about a 10-page CV (AC-ANON-10)
  private static final int ANONYMIZER_LIMIT = 200_000; // the 9.18 anonymizer input limit
  private static final int MAX_EXTRACT_CHARS = 400_000; // 8.16
  private static final long ANONYMIZATION_BUDGET_MS = 60_000; // AC-ANON-10, dev container
  private static final long IMPORT_BUDGET_MS = 5_000; // AC-ANON-10, generous bound (ST-4)

  @Autowired LogCapture logs;

  @TempDir Path tmp;

  // ---- E2E-76 (a) ---------------------------------------------------------------------------

  @Test
  void tenPageCvIsFast() {
    String tenPages = repeatedTo(Samples.text("CV06"), TEN_PAGES);
    // the first import warms the JIT; the second (other bytes, so no duplicate) is measured
    importOne(newPosting("P02"), Samples.textDocx(tmp, "warm.docx", tenPages));
    long measured =
        importOne(newPosting("P02"), Samples.textDocx(tmp, "ten-pages.docx", tenPages + "\nEnd"));

    JsonNode record = record(api.explanation(measured), "ANONYMIZATION");
    assertThat(record.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(record.path("durationMs").asLong()).isLessThan(ANONYMIZATION_BUDGET_MS);
    // every detector read all ten pages: the NER model did not run into its timeout
    assertThat(record.path("facts").path("detectors").asString("")).contains("NER");
    assertThat(record.path("facts").path("reviewDetail").asString("")) // absent without a flag
        .doesNotContain("DETECTOR_UNAVAILABLE", "ANONYMIZER_ERROR");
  }

  // ---- E2E-76 (b) and (c) -------------------------------------------------------------------

  @Test
  void pathologicalInputNeverFailsBatch() {
    logs.clear();
    long postingId = newPosting("P02");
    Path pathological = Samples.textDocx(tmp, "pathological.docx", pathologicalText());
    Path tooLong =
        Samples.textDocx(
            tmp,
            "too-long.docx",
            repeatedTo(Samples.text("CV06").replace('\n', ' '), MAX_EXTRACT_CHARS + 1));

    ImportResponse response = api.upload(postingId, pathological, Samples.cv("CV01"), tooLong);
    assertThat(response.status()).isEqualTo(200);
    JsonNode items = response.body().path("items");
    assertThat(items).hasSize(3);
    items.forEach(i -> assertThat(i.path("created").asBoolean()).as(i.toString()).isTrue());

    // (b) the pathological text is imported within the budget: its own PARSING and ANONYMIZATION
    // time, not the wall time of the batch, which also extracts the 400,001-character DOCX and
    // CV01 (change request #220)
    long oddId = items.get(0).path("applicationId").asLong();
    JsonNode explanation = api.explanation(oddId);
    long importMs =
        record(explanation, "PARSING").path("durationMs").asLong()
            + record(explanation, "ANONYMIZATION").path("durationMs").asLong();
    assertThat(importMs).as("import of the pathological text").isLessThan(IMPORT_BUDGET_MS);

    // (b) the pathological text is created and never STAGE_FAILED
    JsonNode odd = api.application(oddId);
    assertThat(odd.path("status").asString()).isIn("ANONYMIZED", "NEEDS_REVIEW");
    if (odd.path("status").asString().equals("NEEDS_REVIEW"))
      assertThat(strings(odd.path("reviewReasons"))).contains("ANONYMIZATION_UNCERTAIN");
    assertThat(
            api.application(items.get(1).path("applicationId").asLong()).path("status").asString())
        .isEqualTo("ANONYMIZED");
    assertThat(logs.rawLines().filter(l -> l.startsWith("ERROR")))
        .noneMatch(l -> l.contains("StackOverflowError") || l.contains("ERR-ANON-RULE-BUDGET"));

    // (c) above MAX_EXTRACT_CHARS: rejected in stage 1 with its own code
    JsonNode rejected = api.application(items.get(2).path("applicationId").asLong());
    assertThat(rejected.path("status").asString()).isEqualTo("REJECTED_UNPARSEABLE");
    assertThat(rejected.path("failure").path("errorCode").asString())
        .isEqualTo("ERR-UPLOAD-TEXT-TOO-LONG");
    assertThat(rejected.path("failure").path("stage").asString()).isEqualTo("PARSING");
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** `.` runs of 5,000, `+1` runs, `a@a@` repeats and nested `(` runs, in this order, exactly 200,000 characters. */
  private static String pathologicalText() {
    int part = ANONYMIZER_LIMIT / 4;
    StringBuilder b = new StringBuilder(ANONYMIZER_LIMIT);
    while (b.length() < part) b.append(".".repeat(5_000)).append(' ');
    b.setLength(part);
    b.append("+1".repeat(part / 2));
    b.append("a@a@".repeat(part / 4));
    b.append("(".repeat(part));
    b.setLength(ANONYMIZER_LIMIT);
    return b.toString();
  }

  private static String repeatedTo(String unit, int length) {
    StringBuilder b = new StringBuilder(length + unit.length());
    while (b.length() < length) b.append(unit);
    b.setLength(length);
    return b.toString();
  }

  private long importOne(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    return item.path("applicationId").asLong();
  }

  private static JsonNode record(JsonNode explanation, String stage) {
    for (JsonNode s : explanation.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s.path("record");
    throw new AssertionError("no stage " + stage + " in the explanation");
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }
}
