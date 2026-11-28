package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * SC-3 regression signal of the merge gate (E2E-73, 18.11.3): the skill recall of the image-only CVs with the lexicon
 * fake, whose skill-extraction answer is the lexicon of {@code fake-llm/skills.tsv} applied to the anonymized text, so
 * the figure measures OCR and anonymization only. The text-layer CVs are the control and are reported, not gated.
 */
class SC03_OcrSkillRecallTest extends E2ETestBase {

  private static final List<String> IMAGE_ONLY = List.of("CV07", "CV08", "CV09", "CV10", "CV11");
  private static final List<String> CONTROL =
      List.of("CV01", "CV02", "CV03", "CV04", "CV05", "CV06");
  private static final double MICRO_RECALL_MIN = 0.85;
  private static final double CV_RECALL_MIN = 0.70;
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** One CV's result: truth skills found and missed (canonical names of the manifest). */
  private record Recall(String cv, List<String> hits, List<String> misses) {
    int truth() {
      return hits.size() + misses.size();
    }

    double value() {
      return truth() == 0 ? 1.0 : (double) hits.size() / truth();
    }
  }

  @Test
  @Timeout(value = 300, unit = TimeUnit.SECONDS)
  void ocrFidelityWithLexiconExtractor() throws Exception {
    long postingId = newPosting("P01");
    Map<String, Long> ids = new LinkedHashMap<>();
    for (String cv : IMAGE_ONLY) ids.put(cv, importOne(postingId, cv));
    for (String cv : CONTROL) ids.put(cv, importOne(postingId, cv));

    // every image-only CV is reviewed once because of its OCR origin, then confirmed
    for (String cv : IMAGE_ONLY) {
      JsonNode application = api.application(ids.get(cv));
      assertThat(application.path("status").asString()).as(cv).isEqualTo("NEEDS_REVIEW");
      assertThat(strings(application.path("reviewDetails"))).as(cv).contains("OCR_ORIGIN");
    }
    for (long id : ids.values()) confirmIfNeeded(id);

    JobRef job = api.screen(postingId, ids.values().toArray(Long[]::new));
    assertThat(job.status()).as(job.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, job.jobId());
    for (Map.Entry<String, Long> e : ids.entrySet())
      assertThat(api.application(e.getValue()).path("status").asString())
          .as(e.getKey())
          .isEqualTo("SCORED");

    List<Recall> gated = new ArrayList<>();
    for (String cv : IMAGE_ONLY) gated.add(recall(cv, ids.get(cv)));
    List<Recall> control = new ArrayList<>();
    for (String cv : CONTROL) control.add(recall(cv, ids.get(cv)));
    double micro = micro(gated);
    writeArtifact(gated, control, micro);

    for (Recall r : gated)
      assertThat(r.value())
          .as("recall of %s, missed %s", r.cv(), r.misses())
          .isGreaterThanOrEqualTo(CV_RECALL_MIN);
    assertThat(micro).as("micro recall over CV07..CV11").isGreaterThanOrEqualTo(MICRO_RECALL_MIN);
  }

  private long importOne(long postingId, String cv) {
    ImportResponse response = api.upload(postingId, Samples.cv(cv));
    assertThat(response.status()).as(cv).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as("%s: %s", cv, item).isTrue();
    return item.path("applicationId").asLong();
  }

  /** CONFIRM with every finding acknowledged (18.11.3 step 1). */
  private void confirmIfNeeded(long id) {
    JsonNode application = api.application(id);
    if (!"NEEDS_REVIEW".equals(application.path("status").asString())) return;
    ObjectNode body = JSON.createObjectNode();
    body.put("kind", "CONFIRM");
    body.putArray("extraTermsToRedact");
    ArrayNode keys = body.putArray("acknowledgedFindingKeys");
    application.path("piiFindings").forEach(f -> keys.add(f.path("key").asString()));
    APIResponse r = api.review(id, body.toString());
    assertThat(r.status()).as("CONFIRM: %s", r.text()).isEqualTo(200);
  }

  /** 18.11.3 steps 2-4: truth = the manifest's mustExtract skills, extracted = the stored skill names. */
  private Recall recall(String cv, long id) {
    Set<String> extracted = new LinkedHashSet<>();
    for (JsonNode s : api.explanation(id).path("evidence").path("skills"))
      extracted.add(canon(s.path("name").asString()));
    List<String> hits = new ArrayList<>();
    List<String> misses = new ArrayList<>();
    for (JsonNode skill : Samples.manifestEntry(cv).path("skills")) {
      if (!skill.path("mustExtract").asBoolean()) continue;
      Set<String> names = new LinkedHashSet<>();
      names.add(canon(skill.path("canonical").asString()));
      skill.path("aliases").forEach(a -> names.add(canon(a.asString())));
      names.retainAll(extracted);
      (names.isEmpty() ? misses : hits).add(skill.path("canonical").asString());
    }
    return new Recall(cv, hits, misses);
  }

  private static String canon(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFKC)
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^\\p{L}\\p{N}+#./]+", " ")
        .strip()
        .replaceAll("\\s+", " ");
  }

  private static double micro(List<Recall> recalls) {
    int hits = recalls.stream().mapToInt(r -> r.hits().size()).sum();
    int truth = recalls.stream().mapToInt(Recall::truth).sum();
    return truth == 0 ? 1.0 : (double) hits / truth;
  }

  /** The per-CV numbers for the test report next to the live SC-3 figure (18.11.3). */
  private static void writeArtifact(List<Recall> gated, List<Recall> control, double micro)
      throws Exception {
    ObjectNode root = JSON.createObjectNode();
    root.put("microRecall", micro);
    root.put("macroRecall", gated.stream().mapToDouble(Recall::value).average().orElse(1.0));
    root.put("controlMicroRecall", micro(control));
    put(root.putArray("imageOnly"), gated);
    put(root.putArray("control"), control);
    Path dir =
        Files.createDirectories(
            Path.of(System.getProperty("ecsp.e2e.artifacts-dir", "target/e2e-artifacts")));
    Files.writeString(
        dir.resolve("sc3-ci.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root));
  }

  private static void put(ArrayNode out, List<Recall> recalls) {
    for (Recall r : recalls) {
      ObjectNode n = out.addObject();
      n.put("cv", r.cv());
      n.put("recall", r.value());
      n.put("truth", r.truth());
      r.hits().forEach(n.withArray("hits")::add);
      r.misses().forEach(n.withArray("misses")::add);
    }
  }

  private static List<String> strings(JsonNode array) {
    List<String> values = new ArrayList<>();
    array.forEach(v -> values.add(v.asString()));
    return values;
  }
}
