package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PageAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.ColorScheme;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.api.ErrorTexts;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * The shared access token gate (18.5.8 E2E-69; criteria owned by 17.11): the 401 problem of {@code /api/**}
 * (SEC-AC-01), the public paths and the closed actuator endpoints (SEC-AC-02), {@code X-Request-Id} on every response
 * (LOG-AC-03) and the SPA's way through {@code /login?next=} (FE-AC-13).
 */
@Disabled("#61: pending S4 integration")
class AccessTokenGateTest extends E2ETestBase {

  private static final String WRONG_TOKEN = "wrong-token-0123456789abcdef0123456789abcdef";
  private static final String REJECTED = "The token was not accepted. Check it and try again.";

  /** The members of the API section's ProblemDetailDto, in the order of 17.2.3. */
  private static final List<String> PROBLEM_MEMBERS =
      List.of(
          "type", "title", "status", "detail", "instance", "errorCode", "fieldErrors", "requestId");

  private static final Pattern UUID =
      Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

  /** The Vite module bundle that index.html references (16.2.5). */
  private static final Pattern ASSET = Pattern.compile("/assets/[A-Za-z0-9._-]+\\.js");

  /** EB-6: Chromium's own line for a failed resource load, here only the declared 401. */
  private static final Pattern UNAUTHORIZED_LOAD =
      Pattern.compile("^Failed to load resource: the server responded with a status of 401 ");

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired ErrorTexts errorTexts;

  /** Every response the browser received in this test (LOG-AC-03). */
  private final List<Response> responses = new CopyOnWriteArrayList<>();

  /**
   * Console errors and page errors of the token-less tab that EB-6 does not excuse. The base class records only its own
   * page, so this tab applies the same rule itself (EB-1, EB-6, SEC-AC-04).
   */
  private final List<String> tabProblems = new CopyOnWriteArrayList<>();

  /** A browser context without the token init script of the base class: a new tab before sign-in. */
  private BrowserContext anonymous;

  /** EB-6: the SPA's requests without a valid token answer 401, and Chromium logs each one. */
  @BeforeEach
  void declareUnauthorizedAnswers() {
    expectHttpErrors(401);
    responses.clear();
    tabProblems.clear();
  }

  @AfterEach
  void closeAnonymousContext() {
    try {
      assertThat(tabProblems).as("browser console errors of the token-less tab").isEmpty();
    } finally {
      if (anonymous != null) anonymous.close();
      anonymous = null;
    }
  }

  // ---- E2E-69 -------------------------------------------------------------------------------

  /** SEC-AC-01: no token, a wrong token and the right token in another scheme get the 401 problem; the token, 200. */
  @Test
  void apiWithoutValidTokenAnswersTheProblem() {
    String detail = errorTexts.message("ERR-AUTH-REQUIRED");
    for (String authorization : Arrays.asList(null, "Bearer " + WRONG_TOKEN, "Token " + TOKEN)) {
      String label = authorization == null ? "no Authorization header" : "a rejected header";
      EntityExchangeResult<String> answer = get("/api/strategies", authorization, null);
      HttpHeaders headers = answer.getResponseHeaders();

      assertThat(answer.getStatus().value()).as(label).isEqualTo(401);
      assertThat(headers.getFirst(HttpHeaders.CONTENT_TYPE))
          .as(label)
          .startsWith("application/problem+json");
      assertThat(headers.getFirst(HttpHeaders.WWW_AUTHENTICATE)).as(label).isEqualTo("Bearer");
      JsonNode problem = JSON.readTree(answer.getResponseBody());
      assertThat(problem.propertyNames())
          .as(label)
          .containsExactlyInAnyOrderElementsOf(PROBLEM_MEMBERS);
      assertThat(problem.path("type").asString()).isEqualTo("about:blank");
      assertThat(problem.path("title").asString()).isEqualTo("Unauthorized");
      assertThat(problem.path("status").asInt()).isEqualTo(401);
      assertThat(problem.path("detail").asString()).as("the ErrorTexts sentence").isEqualTo(detail);
      assertThat(problem.path("instance").asString()).isEqualTo("/api/strategies");
      assertThat(problem.path("errorCode").asString()).isEqualTo("ERR-AUTH-REQUIRED");
      assertThat(problem.path("fieldErrors").isArray()).isTrue();
      assertThat(problem.path("fieldErrors")).isEmpty();
      assertThat(problem.path("requestId").asString())
          .as("requestId = the X-Request-Id header")
          .isNotBlank()
          .isEqualTo(headers.getFirst("X-Request-Id"));
      assertThat(answer.getResponseBody()).as("the token is never echoed").doesNotContain(TOKEN);
    }

    // 17.2.2: other /api paths, an unknown one included, are closed the same way
    for (String path : List.of("/api/system/info", "/api/postings", "/api/no-such-resource"))
      assertThat(get(path, null, null).getStatus().value()).as(path).isEqualTo(401);

    EntityExchangeResult<String> withToken = get("/api/strategies", "Bearer " + TOKEN, null);
    assertThat(withToken.getStatus().value()).isEqualTo(200);
    assertThat(withToken.getResponseHeaders().getFirst(HttpHeaders.CONTENT_TYPE))
        .startsWith("application/json");
  }

  /** SEC-AC-02: the SPA, its assets, readiness and info answer without a token; the other actuator endpoints do not. */
  @Test
  void publicPathsOpenAndActuatorDataClosedWithoutToken() {
    List<String> open =
        List.of(
            "/",
            "/login",
            "/postings/1/ranking",
            assetPath(),
            "/actuator/health/readiness",
            "/actuator/info");
    for (String path : open)
      assertThat(get(path, null, null).getStatus().value()).as(path).isEqualTo(200);

    for (String path : List.of("/actuator/env", "/actuator/configprops")) {
      EntityExchangeResult<String> answer = get(path, null, null);
      assertThat(answer.getStatus().value()).as(path).isEqualTo(401);
      assertThat(answer.getResponseBody())
          .as("%s exposes no data", path)
          .doesNotContain("propertySources", "activeProfiles", "\"contexts\"", TOKEN);
    }
  }

  /** LOG-AC-03: every response carries an id; a valid incoming id is echoed, an unsafe one replaced by a UUID. */
  @Test
  void everyResponseCarriesRequestIdAndAValidIdIsEchoed() {
    for (String path : List.of("/", assetPath(), "/actuator/health/readiness", "/api/strategies"))
      assertThat(get(path, null, null).getResponseHeaders().getFirst("X-Request-Id"))
          .as("X-Request-Id of %s", path)
          .isNotBlank();
    String first = requestId(get("/api/strategies", "Bearer " + TOKEN, null));
    String second = requestId(get("/api/strategies", "Bearer " + TOKEN, null));
    assertThat(first).matches(UUID);
    assertThat(second).matches(UUID).isNotEqualTo(first);

    String valid = "e2e-request.0001_A";
    assertThat(requestId(get("/api/strategies", "Bearer " + TOKEN, valid))).isEqualTo(valid);
    assertThat(requestId(get("/api/strategies", null, valid)))
        .as("the 401 answer echoes it too")
        .isEqualTo(valid);
    for (String unsafe : List.of("short", "has spaces in it", "x".repeat(65)))
      assertThat(requestId(get("/api/strategies", "Bearer " + TOKEN, unsafe)))
          .as("unsafe id replaced")
          .matches(UUID);
  }

  /** FE-AC-13: without a token the SPA lands on /login?next=, a wrong token is rejected, the right one returns. */
  @Test
  void signInWithoutTokenReturnsToNext() {
    long postingId = newPosting("P01");
    String path = "/postings/" + postingId + "/ranking";
    String loginUrl = baseUrl + "/login?next=" + URLEncoder.encode(path, StandardCharsets.UTF_8);
    Page tab = anonymousPage();
    UiPages.LoginPage login = new UiPages.LoginPage(tab);

    // (1) no token: the data calls answer 401 and the SPA shows /login with the path as next
    tab.navigate(path);
    on(tab).hasURL(loginUrl);
    ui(login.tokenField()).isVisible();
    List<Response> unauthorized =
        responses.stream()
            .filter(r -> r.url().startsWith(baseUrl + "/api/") && r.status() == 401)
            .toList();
    assertThat(unauthorized).as("401 answers of /api/** seen by the browser").isNotEmpty();
    for (Response r : unauthorized) {
      assertThat(r.headers().get("content-type"))
          .as(r.url())
          .startsWith("application/problem+json");
      assertThat(r.headers().get("www-authenticate")).as(r.url()).isEqualTo("Bearer");
    }
    assertThat(storedToken(tab)).as("no token stored").isNull();

    // (2) a wrong token is rejected and the page stays on /login
    login.tokenField().fill(WRONG_TOKEN);
    login.continueButton().click();
    ui(tab.getByText(REJECTED, new Page.GetByTextOptions().setExact(true))).isVisible();
    on(tab).hasURL(loginUrl);
    assertThat(storedToken(tab)).as("a rejected token is cleared").isNull();

    // (3) the right token proceeds to next, and the ranking data loads with it
    login.tokenField().fill(TOKEN);
    Response ranking =
        tab.waitForResponse(
            r -> r.url().contains("/api/postings/" + postingId + "/ranking"),
            () -> login.continueButton().click());
    assertThat(ranking.status()).isEqualTo(200);
    on(tab).hasURL(baseUrl + path);
    assertThat(storedToken(tab)).isEqualTo(TOKEN);

    assertEveryResponseHasRequestId();
  }

  /** FE-AC-13: an open-redirect next ({@code //evil}) lands on /postings after sign-in. */
  @Test
  void openRedirectNextLandsOnPostings() {
    Page tab = anonymousPage();
    UiPages.LoginPage login = new UiPages.LoginPage(tab);

    tab.navigate("/login?next=" + URLEncoder.encode("//evil", StandardCharsets.UTF_8));
    login.tokenField().fill(TOKEN);
    login.continueButton().click();

    on(tab).hasURL(baseUrl + "/postings");
    assertThat(responses).allSatisfy(r -> assertThat(r.url()).startsWith(baseUrl + "/"));
    assertEveryResponseHasRequestId();
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** A page in a new context with the base class's options and console listeners, but no stored token. */
  private Page anonymousPage() {
    anonymous =
        context
            .browser()
            .newContext(
                new Browser.NewContextOptions()
                    .setBaseURL(baseUrl)
                    .setViewportSize(1280, 800)
                    .setLocale("en-US")
                    .setTimezoneId("Europe/Istanbul")
                    .setColorScheme(ColorScheme.LIGHT));
    anonymous.setDefaultTimeout(10_000);
    Page tab = anonymous.newPage();
    tab.onConsoleMessage(
        m -> {
          if (!"error".equals(m.type()) && !"warning".equals(m.type())) return;
          String location = m.location() == null ? "" : m.location();
          if (!(UNAUTHORIZED_LOAD.matcher(m.text()).find()
              && location.startsWith(baseUrl + "/api/"))) tabProblems.add(m.text());
        });
    tab.onPageError(e -> tabProblems.add("pageerror: " + e));
    tab.onResponse(responses::add);
    return tab;
  }

  private void assertEveryResponseHasRequestId() {
    assertThat(responses).as("responses seen by the browser").isNotEmpty();
    List<String> missing = new ArrayList<>();
    for (Response r : responses) {
      String id = r.headers().get("x-request-id");
      if (id == null || id.isBlank()) missing.add(r.status() + " " + r.url());
    }
    assertThat(missing).as("responses without X-Request-Id").isEmpty();
  }

  private static String storedToken(Page tab) {
    return (String) tab.evaluate("key => window.sessionStorage.getItem(key)", TOKEN_KEY);
  }

  /** The hashed bundle path taken from the served index.html (the file name changes with every build). */
  private String assetPath() {
    String html = get("/", null, null).getResponseBody();
    assertThat(html).as("index.html").isNotNull();
    Matcher m = ASSET.matcher(html);
    assertThat(m.find()).as("index.html references a hashed bundle under /assets/").isTrue();
    return m.group();
  }

  private static String requestId(EntityExchangeResult<String> answer) {
    return answer.getResponseHeaders().getFirst("X-Request-Id");
  }

  /** GET without the base class's bearer preset; null leaves the header out. */
  private EntityExchangeResult<String> get(String path, String authorization, String requestId) {
    return http.get()
        .uri(path)
        .headers(
            h -> {
              if (authorization != null) h.set(HttpHeaders.AUTHORIZATION, authorization);
              if (requestId != null) h.set("X-Request-Id", requestId);
            })
        .exchange()
        .returnResult(String.class);
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }

  private static PageAssertions on(Page tab) {
    return PlaywrightAssertions.assertThat(tab);
  }
}
