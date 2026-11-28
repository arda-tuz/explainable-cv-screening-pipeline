package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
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
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * No personal data and no CV text in the raw log events (18.5.6 E2E-68; NFR-06, LOG-AC-01, AC-13-20): the E2E-03
 * import, review and screening flow over the 20 sample CVs and ADV01 runs again in this class at DEBUG, then every
 * event captured by {@link LogCapture} (message, arguments, MDC, throwable) is swept.
 */
class LogLeakTest extends E2ETestBase {

  private static final String ADV01 = "ADV01";

  /** The files of E2E-03 by primary posting (18.10.1); ADV01 is the adversarial file of P01. */
  private static final Map<String, List<String>> PRIMARY_POSTINGS = primaryPostings();

  private static final int CV_COUNT = 20;

  /** Shortest CV text fragment that counts as a leak (E2E-68). */
  private static final int FRAGMENT = 30;

  /** 17.3 L5: {@code event=<dotted.name> key=value ...}, values without spaces or quoted, one line. */
  private static final Pattern L5 =
      Pattern.compile(
          "^event=[a-z0-9]+(?:[._-][a-z0-9]+)*" // the dotted event name
              + "(?: [A-Za-z][A-Za-z0-9_.-]*=(?:\"[^\"\\v]*\"|[^\\s\"]+))*$"); // key=value pairs

  /** Loggers of the product; L5 is the message format of project code (17.3.1). */
  private static final String PROJECT_LOGGERS = "tr.edu.etu.singleton.ecsp.";

  private static final Pattern WHITESPACE = Pattern.compile("\\s+");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired LogCapture logs;

  @TempDir Path tmp;

  // ---- E2E-68 -------------------------------------------------------------------------------

  @Test
  @Timeout(600) // the E2E-03 flow, like SC02_NoPiiReachesLlmTest (EB-4, change request #185)
  void noPiiInRawLogEvents() {
    CanaryRegistry registry = CanaryRegistry.load();
    positiveControl(registry);
    String fileName = fileNameCanary();
    List<Canary> canaries = new ArrayList<>(registry.failClass());
    canaries.add(new Canary("CV03", Canary.Kind.FILENAME, fileName, Canary.Match.FOLD, true));
    Set<String> fragments = cvTextFragments();
    assertThat(fragments).as("CV text fragments to look for").isNotEmpty();

    // The E2E-03 flow (steps 2-4) with a clean capture
    logs.clear();
    Map<Long, List<Long>> applications = importPerPosting(fileName);
    assertThat(applications.values().stream().mapToInt(List::size).sum())
        .as("20 CVs, ADV01 and the FILENAME re-upload")
        .isEqualTo(22);
    applications.values().forEach(ids -> ids.forEach(this::confirmIfNeedsReview));
    for (long postingId : applications.keySet()) {
      JobRef ref = api.screen(postingId);
      assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
      JsonNode job = JobAwaiter.awaitTerminal(api, ref.jobId());
      assertThat(job.path("status").asString())
          .as("screening job of %d", postingId)
          .isEqualTo("COMPLETED");
    }

    List<String> lines = logs.rawLines().toList();
    assertThat(lines)
        .as("captured log events (a sweep over nothing proves nothing)")
        .anyMatch(l -> l.contains("event=http.request"))
        .anyMatch(l -> l.contains("event=stage.finished"));

    // A1: no FAIL-class canary of any of the 21 people, nor the upload file name
    List<String> canaryHits = new ArrayList<>();
    for (String line : lines)
      for (Hit h : PiiAssertions.leaks(line, canaries, 0))
        if (h.canary().failOnLeak())
          canaryHits.add(
              origin(line)
                  + ": "
                  + h.canary().cvId()
                  + " "
                  + h.canary().kind()
                  + " ..."
                  + h.maskedContext()
                  + "...");
    assertThat(canaryHits).as("FAIL-class canaries in raw log events").isEmpty();

    // A2: no CV text fragment of 30 or more characters (whitespace runs compared as one space)
    List<String> fragmentHits = new ArrayList<>();
    for (String line : lines) {
      String text = collapse(line);
      for (int i = 0; i + FRAGMENT <= text.length(); i++)
        if (fragments.contains(text.substring(i, i + FRAGMENT))) {
          fragmentHits.add(origin(line) + ": CV text at offset " + i); // never the text itself
          break;
        }
    }
    assertThat(fragmentHits).as("CV text fragments in raw log events").isEmpty();

    // A3: every line of project code has the 17.3 L5 shape
    List<String> shapeViolations = new ArrayList<>();
    for (String line : lines) {
      String[] head = line.split(" ", 3);
      if (head.length < 3 || !head[1].startsWith(PROJECT_LOGGERS)) continue;
      String message = head[2];
      int arguments = message.indexOf(" | ");
      if (arguments >= 0) message = message.substring(0, arguments);
      if (!L5.matcher(message).matches())
        shapeViolations.add(origin(line) + ": " + message.split(" ", 2)[0]);
    }
    assertThat(shapeViolations).as("log lines of project code that do not match 17.3 L5").isEmpty();
  }

  // ---- helpers ------------------------------------------------------------------------------

  /**
   * 18.11.2 step 2: the matcher finds the planted values of CV01 and CV05 (CV05 keeps them in the page header) in their
   * own text layers, so an empty sweep is not vacuous.
   */
  private static void positiveControl(CanaryRegistry registry) {
    for (String id : List.of("CV01", "CV05"))
      assertThat(PiiAssertions.leaks(Samples.text(id), registry.forCv(id), 0))
          .as("SC-2 scanner positive control failed (%s)", id)
          .anyMatch(h -> h.canary().failOnLeak());
  }

  /** E2E-03 step 2: the CV03 byte variant goes up once more under the name of its FILENAME canary (18.10.6). */
  private static String fileNameCanary() {
    List<String> parts = new ArrayList<>();
    Samples.manifestEntry("CV03")
        .path("pii")
        .path("nameParts")
        .forEach(p -> parts.add(p.asString()));
    assertThat(parts).as("CV03 name parts").hasSizeGreaterThanOrEqualTo(2);
    return parts.get(0) + "_" + parts.get(parts.size() - 1) + "_CV.pdf";
  }

  /**
   * Every window of {@value #FRAGMENT} characters of the text-layer CVs' text ({@code Samples.text}) and of every
   * manifest {@code readingOrderProbes} line, after whitespace runs are collapsed to one space.
   */
  private static Set<String> cvTextFragments() {
    Set<String> fragments = new HashSet<>();
    for (int n = 1; n <= CV_COUNT; n++) {
      String id = "CV%02d".formatted(n);
      JsonNode entry = Samples.manifestEntry(id);
      if ("yes".equals(entry.path("textLayer").asString("")))
        addWindows(fragments, Samples.text(id));
      for (JsonNode probe : entry.path("readingOrderProbes"))
        addWindows(fragments, probe.asString(""));
    }
    return fragments;
  }

  private static void addWindows(Set<String> fragments, String text) {
    String collapsed = collapse(text);
    for (int i = 0; i + FRAGMENT <= collapsed.length(); i++)
      fragments.add(collapsed.substring(i, i + FRAGMENT));
  }

  /** E2E-03 step 2: every CV of its primary posting (one request per file), then the FILENAME re-upload into P02; ids per posting. */
  private Map<Long, List<Long>> importPerPosting(String fileName) {
    Map<Long, List<Long>> applications = new LinkedHashMap<>();
    long p02 = 0;
    for (Map.Entry<String, List<String>> posting : PRIMARY_POSTINGS.entrySet()) {
      long postingId = newPosting(posting.getKey());
      if (posting.getKey().equals("P02")) p02 = postingId;
      List<Long> ids = new ArrayList<>();
      for (String cv :
          posting.getValue()) { // one request per file: a whole batch outlasts the 30 s
        ids.addAll(created(api.upload(postingId, fixture(cv)), 1)); // request timeout of the client
      }
      applications.put(postingId, ids);
    }
    ImportResponse again =
        api.uploadWithFileName(p02, Samples.byteVariant(Samples.cv("CV03"), tmp), fileName);
    applications.get(p02).addAll(created(again, 1));
    return applications;
  }

  /** E2E-03 step 3: NEEDS_REVIEW is confirmed with no extra terms, acknowledging every open finding. */
  private void confirmIfNeedsReview(long applicationId) {
    JsonNode application = api.application(applicationId);
    String status = application.path("status").asString("");
    assertThat(status)
        .as("status of %d after import", applicationId)
        .isIn("ANONYMIZED", "NEEDS_REVIEW");
    if (!status.equals("NEEDS_REVIEW")) return;
    ObjectNode body = JSON.createObjectNode();
    body.put("kind", "CONFIRM");
    body.putArray("extraTermsToRedact");
    ArrayNode keys = body.putArray("acknowledgedFindingKeys");
    for (JsonNode finding : application.path("piiFindings"))
      keys.add(finding.path("key").asString());
    APIResponse response = api.review(applicationId, body.toString());
    assertThat(response.status()).as("CONFIRM of %d", applicationId).isEqualTo(200);
  }

  private static List<Long> created(ImportResponse response, int files) {
    assertThat(response.status()).isEqualTo(200);
    List<Long> ids = new ArrayList<>();
    for (JsonNode item : response.body().path("items")) {
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      ids.add(item.path("applicationId").asLong());
    }
    assertThat(ids).hasSize(files);
    return ids;
  }

  private static Path fixture(String id) {
    return id.equals(ADV01) ? Samples.adversarial("ADV01-injection.pdf") : Samples.cv(id);
  }

  private static Map<String, List<String>> primaryPostings() {
    Map<String, List<String>> m = new LinkedHashMap<>();
    m.put("P01", List.of("CV01", "CV07", "CV09", "CV11", "CV12", "CV13", "CV14", "CV18", ADV01));
    m.put("P02", List.of("CV03", "CV04", "CV06", "CV10", "CV15", "CV19"));
    m.put("P03", List.of("CV05", "CV08", "CV16"));
    m.put("P04", List.of("CV02", "CV17"));
    m.put("P05", List.of("CV20"));
    return m;
  }

  /** Level and logger of a raw line: enough to find the log call, nothing of its content. */
  private static String origin(String line) {
    String[] head = line.split(" ", 3);
    return head.length < 2 ? "?" : head[0] + " " + head[1];
  }

  private static String collapse(String s) {
    return WHITESPACE.matcher(s).replaceAll(" ").strip();
  }
}
