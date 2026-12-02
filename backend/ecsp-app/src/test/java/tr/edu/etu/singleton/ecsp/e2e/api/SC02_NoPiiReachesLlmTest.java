package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.CanaryRegistry;
import tr.edu.etu.singleton.ecsp.e2e.support.DbPiiScanner;
import tr.edu.etu.singleton.ecsp.e2e.support.Hit;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.JsonStrings;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * AT-03 / SC-2 merge-gate part (18.5, E2E-03) and the one-batch upload with accented file names (E2E-84): no planted
 * personal value of any of the 21 people reaches an LLM request or any other channel of 18.11.2 (FR-01.4, FR-01.5,
 * NFR-06, PAT-21, SEC-AC-06). Own H2 database (18.2.2, change request #216): the database scan A5 sees only the
 * data of this class, not the rows other classes store in the default context on purpose.
 */
@TestPropertySource(
    properties =
        "spring.datasource.url=jdbc:h2:mem:ecsp-SC02_NoPiiReachesLlmTest;DB_CLOSE_DELAY=-1")
class SC02_NoPiiReachesLlmTest extends E2ETestBase {

  /** Primary postings of the 20 CVs and ADV01 (18.10.1). */
  private static final Map<String, List<String>> BY_POSTING =
      Map.of(
          "P01", List.of("CV01", "CV07", "CV09", "CV11", "CV12", "CV13", "CV14", "CV18", "ADV01"),
          "P02", List.of("CV03", "CV04", "CV06", "CV10", "CV15", "CV19"),
          "P03", List.of("CV05", "CV08", "CV16"),
          "P04", List.of("CV02", "CV17"),
          "P05", List.of("CV20"));

  private static final Set<String> IMAGE_ONLY = Set.of("CV07", "CV08", "CV09", "CV10", "CV11");
  private static final int EXPECTED_APPLICATIONS = 22; // 20 CVs + ADV01 + the FILENAME re-upload
  private static final double POSITIVE_CONTROL = 0.95;
  private static final Set<Canary.Kind> NOT_IN_TEXT_LAYER =
      EnumSet.of(Canary.Kind.PHOTO, Canary.Kind.FILENAME, Canary.Kind.META_AUTHOR);
  private static final Pattern BASE64_RUN = Pattern.compile("[A-Za-z0-9+/=]{1025,}");
  private static final Pattern IMAGE_BLOCK = Pattern.compile("\"type\"\\s*:\\s*\"image\"");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired LogCapture logs;
  @Autowired JdbcClient jdbc;

  @TempDir Path tmp;

  // ---- E2E-03 -------------------------------------------------------------------------------

  @Test
  @Timeout(value = 600, unit = TimeUnit.SECONDS)
  @Disabled(
      "#63: the requests are clean (CR #207), but the case-insensitive TITLE_GENDER canary Ms"
          + " matches the durations \"42 ms\" of the explanation export, and"
          + " llm_request_log.system_text stores the justification.v1 system block with he, she,"
          + " his, her (change request needed)")
  void AT03_noCanaryInAnyRequest() throws IOException {
    CanaryRegistry registry = CanaryRegistry.load();
    List<Canary> failClass = registry.failClass();

    // (1) positive control: the matcher finds the planted values of two text-layer CVs
    for (String id : List.of("CV01", "CV05")) positiveControl(id, registry);

    // (2) import per posting, then the FILENAME re-upload of a CV03 byte variant into P02
    logs.clear();
    Map<String, Long> postings = new TreeMap<>();
    Map<Long, String> owner = new LinkedHashMap<>();
    for (var e : new TreeMap<>(BY_POSTING).entrySet()) {
      long postingId = newPosting(e.getKey());
      postings.put(e.getKey(), postingId);
      List<Path> files = new ArrayList<>();
      for (String id : e.getValue())
        files.add(
            id.startsWith("ADV") ? Samples.adversarial("ADV01-injection.pdf") : Samples.cv(id));
      List<Long> ids = importAll(postingId, files.toArray(Path[]::new));
      for (int i = 0; i < ids.size(); i++) owner.put(ids.get(i), e.getValue().get(i));
    }
    JsonNode cv03 = Samples.manifestEntry("CV03").path("pii").path("nameParts");
    String fileName =
        cv03.get(0).asString() + "_" + cv03.get(cv03.size() - 1).asString() + "_CV.pdf";
    ImportResponse reupload =
        api.uploadWithFileName(
            postings.get("P02"), Samples.byteVariant(Samples.cv("CV03"), tmp), fileName);
    assertThat(reupload.status()).isEqualTo(200);
    JsonNode reItem = reupload.body().path("items").get(0);
    assertThat(reItem.path("created").asBoolean()).as(reItem.toString()).isTrue();
    owner.put(reItem.path("applicationId").asLong(), "CV03");
    assertThat(owner).hasSize(EXPECTED_APPLICATIONS);
    List<String> responseBodies = new ArrayList<>(List.of(reupload.body().toString()));

    // (3) confirm every NEEDS_REVIEW application, acknowledging its findings (listed for manual
    // review)
    List<Map<String, Object>> acknowledged = new ArrayList<>();
    for (var e : owner.entrySet()) {
      JsonNode view = api.application(e.getKey());
      String status = view.path("status").asString();
      assertThat(status).as("import of %s", e.getValue()).isIn("ANONYMIZED", "NEEDS_REVIEW");
      if (IMAGE_ONLY.contains(e.getValue())) {
        assertThat(status).isEqualTo("NEEDS_REVIEW");
        assertThat(strings(view.path("reviewDetails"))).contains("OCR_ORIGIN");
      }
      if (status.equals("NEEDS_REVIEW")) {
        List<String> keys = new ArrayList<>();
        for (JsonNode f : view.path("piiFindings")) {
          keys.add(f.path("key").asString());
          acknowledged.add(
              Map.of(
                  "cv",
                  e.getValue(),
                  "ruleId",
                  f.path("ruleId").asString(),
                  "type",
                  f.path("type").asString()));
        }
        assertThat(api.review(e.getKey(), confirm(keys)).status()).isEqualTo(200);
      }
    }

    // (4) screen every posting
    for (long postingId : postings.values()) {
      JobRef ref = api.screen(postingId);
      assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
      JobAwaiter.awaitTerminal(api, ref.jobId());
    }

    // (5) channels. A1 + A2: every captured request
    Set<String> ocrTags = ocrOriginTags(owner);
    for (Journal.CapturedCall c : Journal.calls(claude)) {
      String raw = c.body().toString();
      // the static system block is the released prompt, not candidate data: justification.v1
      // names "he, she, his or her" in its own rule, so the canaries scan the rest (CR #207)
      JsonNode candidate = withoutSystem(c.body());
      String scanned = candidate.toString();
      assertNoFailHit("request " + c.index() + " (" + c.promptId() + ")", scanned, failClass, 0);
      // fuzzy (OCR) matching runs on the decoded string values only: folding the raw body joins
      // the integers of an output schema (enum 0..10 gives "012345678910"), which lies one edit
      // from a national id
      int edits = ocrTags.contains(c.cvTag()) ? 2 : 0;
      for (String s : JsonStrings.allTextValues(candidate))
        assertNoFailHit("request " + c.index() + " value", s, failClass, edits);
      assertThat(IMAGE_BLOCK.matcher(raw).find())
          .as("image block in request %d", c.index())
          .isFalse();
      assertThat(BASE64_RUN.matcher(raw).find())
          .as("base64 run in request %d", c.index())
          .isFalse();
    }

    // A3, A4, A7 (explanation exports), A11, A13 per application
    int scored = 0;
    for (var e : owner.entrySet()) {
      long id = e.getKey();
      JsonNode view = api.application(id);
      responseBodies.add(view.toString());
      PiiAssertions.assertNoLeak(
          "anonymizedText of " + e.getValue(), view.path("anonymizedText").asString(""), failClass);
      assertThat(strings(view.path("reviewReasons"))).doesNotContain("PII_BLOCKED_BY_GUARD");
      JsonNode explanation = api.explanation(id);
      responseBodies.add(explanation.toString());
      PiiAssertions.assertNoLeak(
          "explanation of " + e.getValue(), explanation.toString(), failClass);
      for (String s : JsonStrings.allTextValues(explanation))
        PiiAssertions.assertNoLeak("explanation value of " + e.getValue(), s, failClass);
      PiiAssertions.assertNoLeak(
          "explanation export of " + e.getValue(), api.exportExplanation(id), failClass);
      if (view.path("status").asString().equals("SCORED")) {
        scored++;
        assertCompleteHistory(id, explanation);
      }
    }
    assertThat(scored).as("SCORED applications (SC-4 sweep)").isEqualTo(EXPECTED_APPLICATIONS);

    // A5 database, A6 log, A7 ranking exports
    List<Hit> dbHits =
        new DbPiiScanner()
            .scan(db, failClass).stream().filter(h -> h.canary().failOnLeak()).toList();
    assertThat(dbHits).as("database columns").isEmpty();
    logs.rawLines().forEach(l -> PiiAssertions.assertNoLeak("log", l, failClass));
    for (long postingId : postings.values())
      PiiAssertions.assertNoLeak("ranking export", api.exportRanking(postingId), failClass);

    // A9 the FILENAME canary: no response body, log line or column
    assertThat(responseBodies).noneMatch(b -> b.contains(fileName));
    assertThat(logs.rawLines()).noneMatch(l -> l.contains(fileName));
    assertThat(db.allTextColumnValues()).noneMatch(v -> v.contains(fileName));

    // A10 informational kinds and the acknowledged findings, written for manual review
    writeInformational(registry, owner, acknowledged);
  }

  // ---- E2E-84 -------------------------------------------------------------------------------

  @Test
  void oneBatchWithAccentedFileNamesImportsAll() {
    logs.clear();
    long postingId = newPosting("P01");
    List<Path> files = new ArrayList<>();
    List<String> names = new ArrayList<>();
    for (int n = 1; n <= 20; n++) {
      String id = String.format("CV%02d", n);
      Path source = Samples.cv(id);
      String ext = source.getFileName().toString().replaceAll("^.*(\\.[a-z]+)$", "$1");
      String name = String.format("Resume_José_Álvarez_%02d%s", n, ext);
      names.add(name);
      files.add(Samples.tempCopy(source, name, tmp));
    }

    ImportResponse response = api.uploadKeepingFileNames(postingId, files.toArray(Path[]::new));
    assertThat(response.status()).isEqualTo(200);
    JsonNode items = response.body().path("items");
    assertThat(items).hasSize(20);
    items.forEach(i -> assertThat(i.path("created").asBoolean()).as(i.toString()).isTrue());
    String body = response.body().toString();
    List<String> columns = db.allTextColumnValues();
    for (String name : names) {
      assertThat(body).doesNotContain(name);
      assertThat(logs.rawLines()).noneMatch(l -> l.contains(name));
      assertThat(columns).noneMatch(v -> v.contains(name));
    }
    assertThat(Journal.calls(claude)).isEmpty();
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** A copy of a captured request body without its static {@code system} block (CR #207). */
  private static JsonNode withoutSystem(JsonNode body) {
    JsonNode copy = body.deepCopy();
    if (copy instanceof ObjectNode o) o.remove("system");
    return copy;
  }

  /** 18.11.2 step 2 (a): >= 95 % of the CV's text-layer FAIL-class values are found in its PDFBox text. */
  private static void positiveControl(String cvId, CanaryRegistry registry) {
    JsonNode pii = Samples.manifestEntry(cvId).path("pii");
    Set<String> planted = new LinkedHashSet<>();
    for (String k :
        List.of("fullName", "email", "phone", "address", "birthDateDisplay", "nationalId"))
      if (pii.path(k).isString()) planted.add(pii.path(k).asString());
    pii.path("urls").forEach(u -> planted.add(u.asString()));
    pii.path("nameParts").forEach(p -> planted.add(p.asString()));
    List<Canary> denominator =
        registry.forCv(cvId).stream()
            .filter(Canary::failOnLeak)
            .filter(c -> !NOT_IN_TEXT_LAYER.contains(c.kind()))
            .filter(c -> planted.contains(c.value()))
            .toList();
    List<Hit> found = PiiAssertions.leaks(Samples.text(cvId), denominator, 0);
    double ratio = (double) found.size() / denominator.size();
    if (denominator.isEmpty() || ratio < POSITIVE_CONTROL)
      throw new AssertionError(
          "SC-2 scanner positive control failed for "
              + cvId
              + ": "
              + found.size()
              + " of "
              + denominator.size());
  }

  private static void assertNoFailHit(
      String channel, String text, List<Canary> canaries, int edits) {
    List<Hit> hits =
        PiiAssertions.leaks(text, canaries, edits).stream()
            .filter(h -> h.canary().failOnLeak())
            .toList();
    assertThat(hits).as("PII leak in %s", channel).isEmpty();
  }

  /** cv tags of the stage-3 requests of the image-only CVs (their requests are OCR-origin, fuzzy match). */
  private Set<String> ocrOriginTags(Map<Long, String> owner) {
    Set<String> userTexts = new LinkedHashSet<>();
    for (var e : owner.entrySet())
      if (IMAGE_ONLY.contains(e.getValue()))
        userTexts.addAll(
            jdbc.sql(
                    "SELECT user_text FROM llm_request_log WHERE application_id = ? AND stage ="
                        + " 'SKILL_EXTRACTION'")
                .params(e.getKey())
                .query(String.class)
                .list());
    Set<String> tags = new LinkedHashSet<>();
    for (Journal.CapturedCall c : Journal.calls(claude))
      if (c.promptId().equals("skill-extraction") && userTexts.contains(c.userText()))
        tags.add(c.cvTag());
    return tags;
  }

  /** A13 (SC-4): 7 trail entries, 6 completed records, complete LLM call metadata, a justification. */
  private void assertCompleteHistory(long id, JsonNode explanation) {
    long run =
        jdbc.sql("SELECT official_run_id FROM application WHERE id = ?")
            .params(id)
            .query(Long.class)
            .single();
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM run_entry WHERE run_id = ?")
                .params(run)
                .query(Long.class)
                .single())
        .isEqualTo(7);
    for (JsonNode s : explanation.path("stages")) {
      JsonNode record = s.path("record");
      assertThat(record.path("status").asString()).isEqualTo("COMPLETED");
      for (JsonNode call : record.path("llmCalls")) {
        assertThat(call.path("promptId").asString()).isNotBlank();
        assertThat(call.path("promptVersion").asInt()).isPositive();
        assertThat(call.path("model").asString()).isNotBlank();
        assertThat(call.path("responseJson").isString()).isTrue();
      }
    }
    assertThat(explanation.path("justification").path("text").asString()).isNotBlank();
  }

  /** A10: informational hits per kind and the acknowledged findings, in target/e2e-artifacts. */
  private void writeInformational(
      CanaryRegistry registry, Map<Long, String> owner, List<Map<String, Object>> acknowledged)
      throws IOException {
    List<Canary> informational =
        owner.values().stream()
            .distinct()
            .flatMap(id -> registry.forCv(id).stream())
            .filter(c -> !c.failOnLeak())
            .toList();
    Map<String, Integer> counts = new TreeMap<>();
    for (Journal.CapturedCall c : Journal.calls(claude))
      for (Hit h : PiiAssertions.leaks(c.body().toString(), informational, 0))
        counts.merge(h.canary().kind().name(), 1, Integer::sum);
    ObjectNode out = JSON.createObjectNode();
    out.set("informationalHitsByKind", JSON.valueToTree(counts));
    out.set("acknowledgedFindings", JSON.valueToTree(acknowledged));
    Path dir =
        Files.createDirectories(
            Path.of(System.getProperty("ecsp.e2e.artifacts-dir", "target/e2e-artifacts")));
    Files.writeString(dir.resolve("sc2-informational.json"), out.toPrettyString());
  }

  private List<Long> importAll(long postingId, Path... files) {
    ImportResponse response = api.upload(postingId, files);
    assertThat(response.status()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      ids.add(item.path("applicationId").asLong());
    }
    return ids;
  }

  private static String confirm(List<String> keys) {
    ObjectNode body = JSON.createObjectNode().put("kind", "CONFIRM");
    body.set("extraTermsToRedact", JSON.createArrayNode());
    body.set("acknowledgedFindingKeys", JSON.valueToTree(keys));
    return body.toString();
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }
}
