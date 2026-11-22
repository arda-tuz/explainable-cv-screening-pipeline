package tr.edu.etu.singleton.ecsp.e2e;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.microsoft.playwright.*;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.ColorScheme;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;   // [verify at scaffold] Boot 4.1 package
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;                       // [verify at scaffold] Spring 7 package
import tr.edu.etu.singleton.ecsp.e2e.support.*;

/** Base of every E2E class: real application on a random port, strict fake Claude, one shared Chromium. Not pattern code. */
@Tag("e2e")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureRestTestClient
@Import(E2eSupportConfiguration.class)                             // TestDb, LogCapture, PriceTable (EB-5)
@Timeout(value = 90, unit = TimeUnit.SECONDS)                       // a class may raise it per method (SC-02 sweep: 600 s)
public abstract class E2ETestBase {

    /** Same value as ecsp.security.access-token in application-test.yml (17.1.7). */
    protected static final String TOKEN = "test-token-0123456789abcdef0123456789abcdef";
    /** sessionStorage key of the SPA token (section 16.6). */
    protected static final String TOKEN_KEY = "ecsp.accessToken";

    /** One fake Claude per test JVM. It is never restarted, so every cached Spring context keeps a valid base URL. */
    protected static final WireMockServer claude = startClaude();

    private static WireMockServer startClaude() {
        WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort().extensions(FakeClaudeTransformer.create()));
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "fake-claude-stop"));
        return server;
    }

    @DynamicPropertySource
    static void llmBaseUrl(DynamicPropertyRegistry r) {
        r.add("ecsp.llm.anthropic.base-url", claude::baseUrl);
    }

    static Playwright playwright;
    static Browser browser;

    @LocalServerPort protected int port;
    @Autowired protected RestTestClient http;           // API-level E2E; use EcspApi for bearer + JSON helpers
    @Autowired protected TestDb db;                     // JDBC helper bean, 18.2.4 (registered by E2eSupportConfiguration)

    /** EB-6: Chromium's own line for a failed resource load; group 1 = the HTTP status. */
    private static final Pattern FAILED_LOAD =
            Pattern.compile("^Failed to load resource: the server responded with a status of (4\\d\\d) ");

    protected BrowserContext context;
    protected Page page;
    protected EcspApi api;
    protected String baseUrl;
    /** One console error/warning or page error: its text and the location string Playwright reports (EB-1, EB-6). */
    protected record ConsoleProblem(String text, String location) { }
    protected final List<ConsoleProblem> consoleProblems = new ArrayList<>();
    private final Set<Integer> expectedHttpErrors = new HashSet<>();

    @BeforeAll
    static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setHeadless(!Boolean.getBoolean("e2e.headed")));
        PlaywrightAssertions.setDefaultAssertionTimeout(10_000);
    }

    @AfterAll
    static void closeBrowser() {
        browser.close();
        playwright.close();
    }

    @BeforeEach
    void openContext(TestInfo info) {
        claude.resetAll();
        ClaudeStubs.installDefaultFake(claude);            // priority 10: every request -> transformer "fake-claude"
        FakeClaudeTransformer.resetPromptCache();          // the fake's simulated prompt cache starts empty (18.3.2)
        db.clearLlmCache();                                // DEC-TEST-05
        consoleProblems.clear();
        expectedHttpErrors.clear();                        // EB-6: declarations never outlive one test
        baseUrl = "http://localhost:" + port;
        context = browser.newContext(new Browser.NewContextOptions()
                .setBaseURL(baseUrl).setViewportSize(1280, 800)
                .setLocale("en-US").setTimezoneId("Europe/Istanbul").setColorScheme(ColorScheme.LIGHT));
        context.setDefaultTimeout(10_000);
        context.addInitScript("window.sessionStorage.setItem('" + TOKEN_KEY + "', '" + TOKEN + "')");
        context.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));
        page = context.newPage();
        page.onConsoleMessage(m -> {                       // records everything; EB-6 filtering happens in globalAssertions
            if ("error".equals(m.type()) || "warning".equals(m.type()))
                consoleProblems.add(new ConsoleProblem(m.text(), m.location() == null ? "" : m.location()));   // [verify at scaffold] Java location() is a String "url:line:col"
        });
        page.onPageError(e -> consoleProblems.add(new ConsoleProblem("pageerror: " + e, "")));
        api = new EcspApi(playwright.request().newContext(new APIRequest.NewContextOptions()
                .setBaseURL(baseUrl).setExtraHTTPHeaders(Map.of("Authorization", "Bearer " + TOKEN))));
    }

    /** X-03: nothing reached WireMock that no stub matched; SEC-AC-04: no CSP violation or console error in the browser. */
    @AfterEach
    void globalAssertions() {
        db.awaitQuiescence(Duration.ofSeconds(60));     // DEC-TEST-05
        assertThat(claude.findUnmatchedRequests().getRequests()).as("unmatched LLM requests").isEmpty();
        List<String> unexpected = consoleProblems.stream().filter(p -> !isDeclaredHttpError(p)).map(ConsoleProblem::text).toList();
        assertThat(unexpected).as("browser console errors (incl. CSP violations)").isEmpty();
    }

    /** EB-6: the test expects these 4xx answers of /api/** (e.g. 422 on a rejected form); reset before every test. */
    protected void expectHttpErrors(int... statuses) {
        for (int status : statuses) {
            assertThat(status).as("only 4xx can be declared (EB-6)").isBetween(400, 499);
            expectedHttpErrors.add(status);
        }
    }

    private boolean isDeclaredHttpError(ConsoleProblem p) {
        Matcher m = FAILED_LOAD.matcher(p.text());
        return m.find()
                && p.location().startsWith(baseUrl + "/api/")
                && expectedHttpErrors.contains(Integer.parseInt(m.group(1)));
    }

    /** Runs after @AfterEach: failure artifacts, then close (closing earlier would lose the trace). */
    @RegisterExtension
    final AfterEachCallback failureArtifacts = ctx -> {
        Path dir = Files.createDirectories(Path.of(System.getProperty("ecsp.e2e.artifacts-dir", "target/e2e-artifacts")));
        String name = ctx.getRequiredTestClass().getSimpleName() + "-" + ctx.getRequiredTestMethod().getName();
        try {
            if (ctx.getExecutionException().isPresent()) {
                page.screenshot(new Page.ScreenshotOptions().setPath(dir.resolve(name + ".png")).setFullPage(true));
                context.tracing().stop(new Tracing.StopOptions().setPath(dir.resolve(name + ".trace.zip")));
                Files.writeString(dir.resolve(name + ".llm-journal.json"), Journal.redactedDump(claude));   // x-api-key removed
            } else {
                context.tracing().stop();
            }
        } finally {
            api.dispose();
            context.close();
        }
    };

    /** Creates a posting from {@code data/postings/<id>.json} with a unique title; returns its id. */
    protected long newPosting(String postingFileId) {
        return api.createPosting(Postings.load(postingFileId).withUniqueTitle(TestNames.unique()));
    }
}
