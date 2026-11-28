package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.http.HttpHeader;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.microsoft.playwright.APIRequest;
import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.Tracing;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ColorScheme;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.EcspApi;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Journal;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.StandaloneApp;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * The API key leaves the process only as the {@code x-api-key} header (18.5.8 E2E-108; DEC-SECRETS-APIKEY, DEC-GW-15,
 * AC-GW-16, SEC-AC-07): this own context reads a temporary marker key file (UTF-8 byte order mark, CRLF line end), a
 * full UI flow runs with trace and HAR recording, and the marker is searched in every channel; a missing or empty key
 * file lets the application start and fails only the real call.
 */
@Disabled("#55: pending S4 integration")
@TestPropertySource(
    properties = "spring.datasource.url=jdbc:h2:mem:ecsp-ApiKeyLeakTest;DB_CLOSE_DELAY=-1")
class ApiKeyLeakTest extends E2ETestBase {

  private static final String ALPHABET =
      "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

  /** 18.10.6: {@code sk-ant-e2e-marker-} + 32 random characters (matches the key pattern on purpose). */
  private static final String MARKER = marker();

  private static final String TAIL = MARKER.substring(MARKER.length() - 12);

  /** The temporary key file: byte order mark, the marker, CRLF. */
  private static final Path KEY_FILE = keyFile();

  private static final String KEY_MISSING_MESSAGE =
      "The AI service cannot be called because the API key file .apikey is missing or empty. Ask"
          + " the administrator to create it with the key on its first line, then use Retry.";

  /** EB-6: Chromium's line for a failed resource load, here for the two declared statuses. */
  private static final java.util.regex.Pattern DECLARED_LOAD_ERROR =
      java.util.regex.Pattern.compile(
          "^Failed to load resource: the server responded with a status of (404|422) ");

  @DynamicPropertySource
  static void keyFileProperty(DynamicPropertyRegistry r) {
    r.add("ecsp.llm.api-key-file", KEY_FILE::toString);
  }

  @Autowired LogCapture logs;

  @TempDir Path tmp;

  // ---- E2E-108 (b) --------------------------------------------------------------------------

  @Test
  void keyLeavesOnlyInTheApiKeyHeader() throws IOException {
    // the startup lines so far: no marker (an eager read that logged would show here)
    assertNoMarker("log events up to the start", String.join("\n", logs.rawLines().toList()));

    // (1) lazy read (DEC-GW-15): with the file moved away the first real call fails without a
    // request, so nothing was read at context start; a failed read is retried once it is back
    Path away = tmp.resolve("moved.apikey");
    Files.move(KEY_FILE, away);
    try {
      long probePosting = newPosting("P01");
      long probe = importOne(api, probePosting, Samples.cv("CV05"));
      awaitJob(api, api.screen(probePosting, probe));
      assertThat(api.application(probe).path("failure").path("errorCode").asString())
          .isEqualTo("ERR-LLM-KEY-MISSING");
      assertThat(Journal.calls(claude)).as("no request without a key").isEmpty();
    } finally {
      Files.move(away, KEY_FILE);
    }

    // the UI flow with trace and HAR recording
    expectHttpErrors(404, 422);
    Path har = tmp.resolve("run.har");
    Path trace = tmp.resolve("run.trace.zip");
    List<Path> screenshots = new ArrayList<>();
    List<String> responses = new CopyOnWriteArrayList<>();
    List<String> console = new CopyOnWriteArrayList<>();
    List<String> unreadable =
        new CopyOnWriteArrayList<>(); // responses whose body could not be read
    long postingId = newPosting("P01");
    List<String> apiBodies = new ArrayList<>(); // answers of the EcspApi calls of the run (A2)
    long id;
    String displayId;
    String rankingExport;
    String explanationExport;
    BrowserContext recorded = recordingContext(har);
    try {
      recorded.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));
      Page ui = recorded.newPage();
      ui.onConsoleMessage(
          m -> {
            if ("error".equals(m.type()) || "warning".equals(m.type()))
              console.add(m.text() + " @ " + (m.location() == null ? "" : m.location()));
          });
      ui.onPageError(e -> console.add("pageerror: " + e + " @ "));
      ui.onResponse(r -> responses.add(capture(r, unreadable)));

      // import CV01 through the upload page
      ui.navigate("/postings/" + postingId + "/upload");
      UiPages.UploadPage upload = new UiPages.UploadPage(ui);
      upload.input().setInputFiles(Samples.cv("CV01"));
      Response imported =
          ui.waitForResponse(
              r -> r.url().endsWith("/api/postings/" + postingId + "/applications"),
              () -> upload.importButton().click());
      assertThat(imported.status()).isEqualTo(200);
      id =
          tools.jackson.databind.json.JsonMapper.builder()
              .build()
              .readTree(imported.text())
              .path("items")
              .get(0)
              .path("applicationId")
              .asLong();
      JsonNode application = api.application(id);
      apiBodies.add(application.toString());
      assertThat(application.path("status").asString()).isEqualTo("ANONYMIZED");
      displayId = application.path("displayId").asString();

      // screen it from the ranking page
      ui.navigate("/postings/" + postingId + "/ranking");
      UiPages.RankingPage ranking = new UiPages.RankingPage(ui);
      ranking.screenButton(displayId).click();
      JobAwaiter.awaitStatus(api, id, "SCORED");
      rankingExport = download(ui, () -> ranking.exportMarkdown().click());
      screenshots.add(screenshot(ui, "ranking"));

      // the explanation and all five tabs
      ui.navigate("/applications/" + id);
      UiPages.ExplanationPage view = new UiPages.ExplanationPage(ui);
      PlaywrightAssertions.assertThat(view.heading(displayId)).isVisible();
      for (String tab : List.of("Timeline", "Evidence", "LLM calls", "Score", "What-if")) {
        view.tab(tab).click();
        PlaywrightAssertions.assertThat(view.tab(tab)).hasAttribute("aria-selected", "true");
      }
      explanationExport =
          download(
              ui,
              () ->
                  ui.getByRole(
                          AriaRole.BUTTON,
                          new Page.GetByRoleOptions().setName("Export Markdown").setExact(true))
                      .click());

      // a Weighted what-if
      view.whatIfStrategy().click();
      ui.getByRole(
              AriaRole.OPTION,
              new Page.GetByRoleOptions().setName("Weighted Skill Match").setExact(true))
          .click();
      view.runWhatIf().click();
      PlaywrightAssertions.assertThat(view.whatIfResult()).isVisible();
      screenshots.add(screenshot(ui, "what-if"));

      // one 422 (weights that do not sum to 100) and one 404
      ui.navigate("/postings/" + postingId + "/settings");
      UiPages.SettingsPage settings = new UiPages.SettingsPage(ui);
      settings.strategy("Weighted Skill Match").check();
      // located by label: this flow needs a 422, the weight-field contract is E2E-35's
      ui.getByLabel("Required requirements", new Page.GetByLabelOptions().setExact(true))
          .fill("70");
      com.microsoft.playwright.Response rejected =
          ui.waitForResponse(
              r -> r.url().endsWith("/strategy") && r.status() == 422,
              () -> settings.saveStrategy().click());
      assertThat(rejected.status()).isEqualTo(422);
      screenshots.add(screenshot(ui, "settings-422"));
      com.microsoft.playwright.Response missing =
          ui.waitForResponse(
              r -> r.url().contains("/api/applications/") && r.status() == 404,
              () -> ui.navigate("/applications/999999999"));
      assertThat(missing.status()).isEqualTo(404);
      screenshots.add(screenshot(ui, "not-found"));
    } finally {
      try {
        recorded.tracing().stop(new Tracing.StopOptions().setPath(trace));
      } finally {
        recorded.close(); // writes the HAR file
      }
    }

    // the recording page has the base class's console rule (EB-1, EB-6): only the declared 404 and
    // 422 of /api/
    assertThat(console)
        .as("browser console errors of the recording page")
        .allMatch(
            line ->
                DECLARED_LOAD_ERROR.matcher(line).find()
                    && line.contains(" @ " + baseUrl + "/api/"));

    // A1: the marker leaves only as the exact x-api-key value
    List<ServeEvent> events = claude.getAllServeEvents();
    assertThat(events).isNotEmpty();
    for (ServeEvent e : events) {
      LoggedRequest r = e.getRequest();
      HttpHeader key = r.getHeaders().getHeader("x-api-key");
      // boolean checks: a failure names the channel, never the marker or the payload
      assertThat(key.values().size() == 1 && key.values().get(0).equals(MARKER))
          .as("x-api-key of %s is exactly the marker (no BOM, no CR)", r.getUrl())
          .isTrue();
      for (HttpHeader h : r.getHeaders().all())
        if (!h.keyEquals("x-api-key"))
          assertThat(String.join(",", h.values()).contains(TAIL))
              .as("marker in header %s", h.key())
              .isFalse();
      assertThat(r.getBodyAsString().contains(TAIL)).as("marker in a request body").isFalse();
    }

    // A2: nowhere else
    assertNoMarker("log events", String.join("\n", logs.rawLines().toList()));
    assertNoMarker("API responses of the run", String.join("\n", responses));
    // a body the listener could not read (the page had moved on, a download, a binary asset) is in
    // the
    // HAR file, which embeds response content and is scanned below
    String harText = Files.readString(har, StandardCharsets.UTF_8);
    for (String u : unreadable)
      assertThat(harText.contains(u.substring(0, u.lastIndexOf(' ')).replace("\"", "\\\"")))
          .as("response %s recorded in the HAR file", u)
          .isTrue();
    for (String path :
        List.of(
            "/api/applications/" + id,
            "/api/applications/" + id + "/explanation",
            "/api/postings/" + postingId + "/ranking",
            "/api/system/info"))
      apiBodies.add(withHeaders(path)); // headers and body of the API answers of the run
    assertNoMarker("EcspApi answers", String.join("\n", apiBodies));
    assertNoMarker("ranking export", rankingExport + api.exportRanking(postingId));
    assertNoMarker("explanation export", explanationExport + api.exportExplanation(id));
    assertNoMarker("database text columns", String.join("\n", db.allTextColumnValues()));
    assertNoMarker("system info", api.systemInfo().toString());
    assertNoMarker("Playwright trace", zipText(trace));
    assertNoMarker("HAR file", harText);
    // the full-page screenshots are images; their text is in the trace (DOM snapshots, above)

    // A3: a line with the key pattern, logged through the application logger, is masked by the log
    // layout
    String planted = "sk-ant-" + random(20);
    ByteArrayOutputStream stdout = new ByteArrayOutputStream();
    PrintStream out = System.out;
    System.setOut(new PrintStream(stdout, true, StandardCharsets.UTF_8));
    try {
      LoggerFactory.getLogger("tr.edu.etu.singleton.ecsp.e2e.ApiKeyLeakTest")
          .info("event=test.key_mask value={}", planted);
    } finally {
      System.setOut(out);
    }
    String printed = stdout.toString(StandardCharsets.UTF_8);
    assertThat(printed)
        .contains("event=test.key_mask")
        .contains("sk-ant-***")
        .doesNotContain(planted);
  }

  // ---- E2E-108 (a) --------------------------------------------------------------------------

  @Test
  void missingKeyFailsOnlyTheRealCall() throws IOException {
    Path empty = Files.write(tmp.resolve("empty.apikey"), new byte[0]);
    Path absent = tmp.resolve("absent.apikey");
    // ecsp.data-dir of profile test (17.1.7) is only read by the disk-space health check, which
    // reports DOWN while
    // the directory does not exist
    Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "ecsp-test"));
    try (Playwright pw = Playwright.create()) {
      for (Path keyFile : List.of(empty, absent)) {
        String h2 = keyFile.equals(empty) ? "ecsp-key-empty" : "ecsp-key-absent";
        try (StandaloneApp app =
            StandaloneApp.start(
                h2, claude.baseUrl(), Map.of("ecsp.llm.api-key-file", keyFile.toString()))) {
          APIRequestContext anonymous =
              pw.request().newContext(new APIRequest.NewContextOptions().setBaseURL(app.baseUrl()));
          EcspApi a = app.api(pw);
          try {
            APIResponse health = anonymous.get("/actuator/health");
            assertThat(health.status()).as(health.text()).isEqualTo(200);
            assertThat(health.text()).contains("\"UP\"");
            long postingId =
                a.createPosting(Postings.load("P01").withUniqueTitle(TestNames.unique()));
            long id = importOne(a, postingId, Samples.cv("CV01"));
            awaitJob(a, a.screen(postingId, id));
            JsonNode application = a.application(id);
            assertThat(application.path("status").asString()).isEqualTo("LLM_UNAVAILABLE");
            JsonNode failure = application.path("failure");
            assertThat(failure.path("errorCode").asString()).isEqualTo("ERR-LLM-KEY-MISSING");
            assertThat(failure.path("stage").asString()).isEqualTo("SKILL_EXTRACTION");
            assertThat(failure.path("message").asString())
                .isEqualTo(KEY_MISSING_MESSAGE)
                .doesNotContain(keyFile.toString())
                .doesNotContain(tmp.toString());
            assertThat(Journal.calls(claude)).as("no request without a key (%s)", h2).isEmpty();
          } finally {
            a.dispose();
            anonymous.dispose();
          }
        }
      }
    }
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Status, every header and the body of {@code GET path}, with the bearer header. */
  private String withHeaders(String path) {
    APIResponse r =
        page.request()
            .get(
                path,
                com.microsoft.playwright.options.RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + TOKEN));
    assertThat(r.status()).as(path).isEqualTo(200);
    StringBuilder b = new StringBuilder(path).append(' ').append(r.status()).append('\n');
    r.headersArray().forEach(h -> b.append(h.name).append(": ").append(h.value).append('\n'));
    return b.append(r.text()).toString();
  }

  private static void assertNoMarker(String channel, String text) {
    assertThat(text.contains(MARKER) || text.contains(TAIL)).as("marker in " + channel).isFalse();
  }

  /** A browser context like the base one (18.2.3) that records a HAR file. */
  private BrowserContext recordingContext(Path har) {
    Browser browser = context.browser();
    BrowserContext c =
        browser.newContext(
            new Browser.NewContextOptions()
                .setBaseURL(baseUrl)
                .setViewportSize(1280, 800)
                .setLocale("en-US")
                .setTimezoneId("Europe/Istanbul")
                .setColorScheme(ColorScheme.LIGHT)
                .setRecordHarPath(har)
                .setRecordHarContent(com.microsoft.playwright.options.HarContentPolicy.EMBED));
    c.setDefaultTimeout(10_000);
    c.addInitScript("window.sessionStorage.setItem('" + TOKEN_KEY + "', '" + TOKEN + "')");
    return c;
  }

  /** Headers and body of one response (bodies of downloads and redirects may be unavailable). */
  private static String capture(Response r, List<String> unreadable) {
    StringBuilder b = new StringBuilder(r.url()).append(' ').append(r.status()).append('\n');
    r.allHeaders().forEach((k, v) -> b.append(k).append(": ").append(v).append('\n'));
    try {
      b.append(r.text());
    } catch (RuntimeException e) {
      unreadable.add(r.url() + " " + r.status());
    }
    return b.toString();
  }

  private String download(Page ui, Runnable trigger) throws IOException {
    Download d = ui.waitForDownload(trigger);
    Path file = tmp.resolve("download-" + System.nanoTime() + ".md");
    d.saveAs(file);
    return Files.readString(file, StandardCharsets.UTF_8);
  }

  private Path screenshot(Page ui, String name) {
    Path file = tmp.resolve(name + ".png");
    ui.screenshot(new Page.ScreenshotOptions().setPath(file).setFullPage(true));
    return file;
  }

  /** Every entry of the trace zip as text (snapshots, network bodies, screenshots). */
  private static String zipText(Path zip) throws IOException {
    StringBuilder b = new StringBuilder();
    try (InputStream in = Files.newInputStream(zip);
        ZipInputStream z = new ZipInputStream(in)) {
      for (ZipEntry entry = z.getNextEntry(); entry != null; entry = z.getNextEntry())
        b.append(new String(z.readAllBytes(), StandardCharsets.ISO_8859_1)).append('\n');
    }
    return b.toString();
  }

  private static long importOne(EcspApi a, long postingId, Path file) {
    ImportResponse response = a.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    long id = item.path("applicationId").asLong();
    JsonNode application = a.application(id);
    if ("NEEDS_REVIEW".equals(application.path("status").asString())) {
      StringBuilder keys = new StringBuilder();
      for (JsonNode finding : application.path("piiFindings"))
        keys.append(keys.isEmpty() ? "" : ",")
            .append('"')
            .append(finding.path("key").asString())
            .append('"');
      APIResponse r =
          a.review(
              id,
              "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":["
                  + keys
                  + "]}");
      assertThat(r.status()).as("CONFIRM: %s", r.text()).isEqualTo(200);
    }
    return id;
  }

  private static JsonNode awaitJob(EcspApi a, JobRef ref) {
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    return JobAwaiter.awaitTerminal(a, ref.jobId());
  }

  private static String marker() {
    return "sk-ant-e2e-marker-" + random(32);
  }

  private static String random(int n) {
    SecureRandom random = new SecureRandom();
    StringBuilder b = new StringBuilder(n);
    for (int i = 0; i < n; i++) b.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
    return b.toString();
  }

  private static Path keyFile() {
    try {
      Path file = Files.createTempFile("ecsp-e2e", ".apikey");
      Files.write(file, ("﻿" + MARKER + "\r\n").getBytes(StandardCharsets.UTF_8));
      file.toFile().deleteOnExit();
      return file;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
