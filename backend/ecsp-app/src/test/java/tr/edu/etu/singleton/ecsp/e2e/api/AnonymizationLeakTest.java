package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.CanaryRegistry;
import tr.edu.etu.singleton.ecsp.e2e.support.Hit;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.JsonStrings;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * The detector-ensemble leak check (18.5.6, E2E-109): over the 20 CVs and both adversarial files no planted value and
 * no propagation variant of a name reaches the LLM, the header name and the metadata seeds are redacted, and the
 * per-detector figures are written as a report artifact (DEC-ANON-ENSEMBLE, SC-2, AC-ANON-01, AC-8-20).
 */
class AnonymizationLeakTest extends E2ETestBase {

  private static final Map<String, List<String>> BY_POSTING =
      Map.of(
          "P01",
          List.of("CV01", "CV07", "CV09", "CV11", "CV12", "CV13", "CV14", "CV18", "ADV01", "TIKA"),
          "P02",
          List.of("CV03", "CV04", "CV06", "CV10", "CV15", "CV19"),
          "P03",
          List.of("CV05", "CV08", "CV16"),
          "P04",
          List.of("CV02", "CV17"),
          "P05",
          List.of("CV20"));
  private static final Set<String> IMAGE_ONLY = Set.of("CV07", "CV08", "CV09", "CV10", "CV11");
  private static final List<String> DETECTORS =
      List.of("RULES", "SEED", "NER", "GAZETTEER", "PROPAGATION");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;

  @Test
  @Timeout(value = 600, unit = TimeUnit.SECONDS)
  void noPlantedValueOrVariantReachesTheLlm() throws IOException {
    CanaryRegistry registry = CanaryRegistry.load(); // planted values plus every name variant
    List<Canary> failClass = registry.failClass();

    // (1) import all 22 files, record the outcome of UC-01, confirm every review, screen
    Map<Long, String> owner = new LinkedHashMap<>();
    Map<String, Long> postings = new TreeMap<>();
    for (var e : new TreeMap<>(BY_POSTING).entrySet()) {
      long postingId = newPosting(e.getKey());
      postings.put(e.getKey(), postingId);
      List<Path> files = new ArrayList<>();
      for (String id : e.getValue()) files.add(file(id));
      List<Long> ids = importAll(postingId, files.toArray(Path[]::new));
      for (int i = 0; i < ids.size(); i++) owner.put(ids.get(i), e.getValue().get(i));
    }
    ObjectNode report = JSON.createObjectNode();
    ArrayNode perCv = report.putArray("cvs");
    int needsReview = 0;
    for (var e : owner.entrySet()) {
      JsonNode view = api.application(e.getKey());
      List<String> details = strings(view.path("reviewDetails"));
      // A2: nothing on the clean corpus needed a block in stage 2; image-only CVs are OCR-origin
      assertThat(details).as(e.getValue()).doesNotContain("ERR-PII-BLOCKED");
      if (IMAGE_ONLY.contains(e.getValue()))
        assertThat(details).as(e.getValue()).contains("OCR_ORIGIN");
      ObjectNode row =
          perCv.addObject().put("cv", e.getValue()).put("status", view.path("status").asString());
      row.set("reviewReasons", view.path("reviewReasons"));
      row.set("reviewDetails", view.path("reviewDetails"));
      row.set("personSpansByDetector", JSON.valueToTree(personSpansByDetector(view)));
      row.set(
          "anonymizationFacts", record(api.explanation(e.getKey()), "ANONYMIZATION").path("facts"));
      if (view.path("status").asString().equals("NEEDS_REVIEW")) {
        needsReview++;
        List<String> keys = new ArrayList<>();
        view.path("piiFindings").forEach(f -> keys.add(f.path("key").asString()));
        assertThat(api.review(e.getKey(), confirm(keys)).status()).isEqualTo(200);
      }
    }
    report.put("applications", owner.size()).put("needsReview", needsReview);
    for (long postingId : postings.values()) {
      JobRef ref = api.screen(postingId);
      assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
      JobAwaiter.awaitTerminal(api, ref.jobId());
    }

    // A1: no planted value or variant in any captured request (fuzzy on OCR-origin requests)
    Set<String> ocrTags = ocrOriginTags(owner);
    for (Journal.CapturedCall c : Journal.calls(claude)) {
      int edits = ocrTags.contains(c.cvTag()) ? 2 : 0;
      // the static system block is the released prompt, not candidate data: justification.v1
      // names "he, she, his or her" in its own rule, so the canaries scan the rest (CR #207)
      JsonNode candidate = c.body().deepCopy();
      if (candidate instanceof ObjectNode o) o.remove("system");
      // fuzzy (OCR) matching runs on the decoded string values only: folding the raw body joins
      // the integers of an output schema (enum 0..10 gives "012345678910"), which lies one edit
      // from a national id
      Map<String, Integer> texts = new LinkedHashMap<>();
      JsonStrings.allTextValues(candidate).forEach(t -> texts.put(t, edits));
      texts.put(candidate.toString(), 0);
      for (var t : texts.entrySet()) {
        List<Hit> hits =
            PiiAssertions.leaks(t.getKey(), failClass, t.getValue()).stream()
                .filter(h -> h.canary().failOnLeak())
                .toList();
        assertThat(hits).as("request %d (%s)", c.index(), c.promptId()).isEmpty();
      }
    }

    // A3: the name and the metadata seeds never survive in the anonymized text
    for (var e : owner.entrySet()) {
      String cv = e.getValue();
      if (cv.equals("TIKA")) continue; // no person: the Tika file has no author and no name
      JsonNode pii = person(cv).path("pii");
      String text = api.application(e.getKey()).path("anonymizedText").asString("");
      for (String seed :
          List.of(
              pii.path("fullName").asString(),
              pii.path("metadataAuthor").asString(""),
              pii.path("metadataTitle").asString("")))
        if (!seed.isBlank())
          assertThat(PiiAssertions.fold(text))
              .as("%s: %s", cv, "seed")
              .doesNotContain(PiiAssertions.fold(seed));
    }

    // A4: the recall artifact (report only, not a gate)
    Path dir =
        Files.createDirectories(
            Path.of(System.getProperty("ecsp.e2e.artifacts-dir", "target/e2e-artifacts")));
    Files.writeString(dir.resolve("anonymization-recall.json"), report.toPrettyString());
  }

  // ---- helpers ------------------------------------------------------------------------------

  private static Path file(String id) {
    if (id.equals("ADV01")) return Samples.adversarial("ADV01-injection.pdf");
    if (id.equals("TIKA")) return Samples.adversarial("testWORD_sdtInTextBox.docx");
    return Samples.cv(id);
  }

  /** The manifest entry of a CV or of ADV01 (which lives in the fixtures list, 18.10.2). */
  private static JsonNode person(String id) throws IOException {
    if (!id.startsWith("ADV")) return Samples.manifestEntry(id);
    Path manifest =
        Path.of(System.getProperty("ecsp.e2e.data-dir")).resolve("samples/manifest.json");
    for (JsonNode f : JSON.readTree(Files.readString(manifest)).path("fixtures"))
      if (id.equals(f.path("id").asString())) return f;
    throw new AssertionError("no " + id + " in the manifest");
  }

  /** PERSON redactions per detector while the view still lists them (review state), plus their union. */
  private static Map<String, Integer> personSpansByDetector(JsonNode view) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    DETECTORS.forEach(d -> counts.put(d, 0));
    int union = 0;
    for (JsonNode r : view.path("redactions")) {
      if (!"PERSON".equals(r.path("type").asString())) continue;
      union++;
      Set<String> seen = new LinkedHashSet<>();
      r.path("detectors").forEach(d -> seen.add(d.path("detector").asString()));
      seen.forEach(d -> counts.merge(d, 1, Integer::sum));
    }
    counts.put("UNION", union);
    return counts;
  }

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

  private static JsonNode record(JsonNode explanation, String stage) {
    for (JsonNode s : explanation.path("stages"))
      if (stage.equals(s.path("stage").asString())) return s.path("record");
    throw new AssertionError("no stage " + stage + " in the explanation");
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
