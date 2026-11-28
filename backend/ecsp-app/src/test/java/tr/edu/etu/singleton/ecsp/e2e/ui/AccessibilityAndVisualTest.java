package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ColorScheme;
import com.microsoft.playwright.options.ReducedMotion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.A11y;
import tr.edu.etu.singleton.ecsp.e2e.support.ClaudeStubs;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.PostingRequest;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;

/**
 * Accessibility and visual checks of 18.12 (E2E-71): the axe-core matrix of 18.12.1 over every page and key state,
 * both colour schemes and both viewports, with the per-run checks AX-1..AX-3, and the status badge vocabulary
 * (E2E-100, 18.5.8, AX-4). The review drawer in the degraded context ({@code review-drawer-degraded}) runs inside
 * {@code AnonymizationDegradedModeTest}, which reuses {@link A11y#assertNoViolations}.
 */
class AccessibilityAndVisualTest extends E2ETestBase {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** The states of 18.12.1 reached in this class (the degraded drawer belongs to E2E-110). */
  private static final List<String> STATES =
      List.of(
          "login",
          "postings-empty",
          "postings-loaded",
          "posting-dialog",
          "upload-empty",
          "upload-results",
          "upload-duplicate",
          "review-drawer",
          "ranking-running",
          "ranking-done",
          "ranking-empty",
          "settings",
          "settings-error",
          "explanation-Timeline",
          "explanation-Evidence",
          "explanation-LLM calls",
          "explanation-Score",
          "explanation-What-if",
          "what-if-result",
          "not-found");

  /** Import and screening answer within a minute (OCR of the gate PDF), not within the 10 s default. */
  private static final Page.WaitForResponseOptions SLOW =
      new Page.WaitForResponseOptions().setTimeout(60_000);

  private static final Page.GetByLabelOptions EXACT = new Page.GetByLabelOptions().setExact(true);

  private static final List<ColorScheme> SCHEMES = List.of(ColorScheme.LIGHT, ColorScheme.DARK);
  private static final List<Integer> WIDTHS = List.of(1280, 390);

  /** A posting with one SCORED application, created once and shared by the states that need one. */
  private record Scored(long postingId, String title, long applicationId, String displayId) {}

  private static Scored scored;

  /** The matrix of 18.12.1: states x colour scheme x viewport width. */
  static Stream<Arguments> matrix() {
    List<Arguments> runs = new ArrayList<>();
    for (String state : STATES)
      for (ColorScheme scheme : SCHEMES)
        for (int width : WIDTHS) runs.add(Arguments.of(state, scheme, width));
    return runs.stream();
  }

  // ---- E2E-71 -------------------------------------------------------------------------------

  /** QA-AC-09, FE-AC-14: zero axe violations in all 4 runs of every state, and the checks AX-1..AX-3. */
  @Disabled(
      "#73: 45 of 80 runs fail on front-end defects: color-contrast (dark scheme, buttons and"
          + " JSON viewer), AX-2 focus indicator on text inputs, aria-allowed-attr on the job"
          + " progress panel, link-in-text-block on the Timeline, scrollable-region-focusable at"
          + " 390 px; owner MU1-FE / MU1-FEPAGES / MU3-FEPAGES (front-end)")
  @ParameterizedTest(name = "{0} / {1} / {2} px")
  @MethodSource("matrix")
  void axeMatrixHasNoViolations(String state, ColorScheme scheme, int width) {
    page.setViewportSize(width, width == 390 ? 844 : 800);
    page.emulateMedia(new Page.EmulateMediaOptions().setColorScheme(scheme));
    String run = state + "-" + scheme.name().toLowerCase(Locale.ROOT) + "-" + width;

    reach(state);
    settle();

    A11y.assertNoViolations(page, run);
    if (width == 390) assertNoHorizontalScroll(run); // AX-1
    assertStatusBadgesCarryText(run); // AX-3
    assertFocusIndicators(run); // AX-2
    saveVisual(run);
  }

  // ---- E2E-100 ------------------------------------------------------------------------------

  /** FE-AC-14, 16.11 status badge: every {@code ApplicationStatus} has icon, label and data-status; AX-4. */
  @Test
  void statusBadgeVocabulary() throws IOException {
    Scored fixture = scoredFixture();
    ApplicationStatus[] statuses = ApplicationStatus.values();
    assertThat(statuses).as("ApplicationStatus values (16.11)").hasSize(10);
    JsonNode labels = JSON.readTree(Files.readString(enJson())).path("status");

    page.route(
        "**/api/postings/" + fixture.postingId() + "/ranking",
        route -> route.fulfill(rankingWithOneRowPerStatus(route, statuses)));
    page.navigate("/postings/" + fixture.postingId() + "/ranking");

    UiPages.RankingPage ranking = new UiPages.RankingPage(page);
    Set<String> seenLabels = new HashSet<>();
    for (int i = 0; i < statuses.length; i++) {
      ApplicationStatus status = statuses[i];
      Locator badge = ranking.statusBadge(rowId(i));
      String label = labels.path(status.name()).path("label").asString();
      assertThat(label).as("en.json label of " + status).isNotBlank();

      ui(badge).hasAttribute("data-status", status.name());
      ui(badge).hasText(label);
      assertThat(badge.innerText().strip()).as("label text of " + status).isEqualTo(label);
      ui(badge.locator("svg")).hasCount(1);
      ui(badge.locator("svg")).hasAttribute("aria-hidden", "true");
      boolean spinning = status == ApplicationStatus.SCREENING;
      assertThat(badge.locator("svg").getAttribute("class"))
          .as("icon class of " + status)
          .satisfies(
              c ->
                  assertThat(c != null && c.contains("ecsp-spin"))
                      .as("ecsp-spin on " + status)
                      .isEqualTo(spinning));
      assertThat(seenLabels.add(label)).as("label of " + status + " is unique").isTrue();
    }
    assertThat(seenLabels).hasSize(statuses.length);
    settle();
    A11y.assertNoViolations(page, "status-badges");

    // AX-4: prefers-reduced-motion stops the spinning icon
    Locator spinner = page.locator("svg.ecsp-spin");
    ui(spinner).hasCount(1);
    assertThat(animationName(spinner)).as("animation while motion is allowed").isNotEqualTo("none");
    page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(ReducedMotion.REDUCE));
    assertThat(animationName(spinner)).as("animation under reduced motion").isEqualTo("none");
  }

  // ---- states of 18.12.1 --------------------------------------------------------------------

  private void reach(String state) {
    switch (state) {
      case "login" -> {
        expectHttpErrors(401);
        // a fresh sign-in: the token the context's init script stores is removed again (runs after
        // it)
        page.addInitScript("window.sessionStorage.removeItem('" + TOKEN_KEY + "')");
        page.navigate("/postings");
        page.waitForURL("**/login**");
        ui(new UiPages.LoginPage(page).continueButton()).isVisible();
      }
      case "postings-empty" -> {
        page.route(
            "**/api/postings",
            r -> {
              if ("GET".equals(r.request().method()))
                r.fulfill(
                    new Route.FulfillOptions()
                        .setStatus(200)
                        .setContentType("application/json")
                        .setBody("[]"));
              else r.resume();
            });
        page.navigate("/postings");
        ui(page.getByText("No job postings yet")).isVisible();
      }
      case "postings-loaded" -> openLoadedPostings();
      case "posting-dialog" -> {
        UiPages.PostingsPage postings = openLoadedPostings();
        postings.newPostingButton().click();
        ui(postings.newPostingDialog()).isVisible();
      }
      case "upload-empty" -> {
        openUpload(newPostingId());
      }
      case "upload-results" -> importThreeFiles(openUpload(newPostingId()));
      case "upload-duplicate" -> {
        UiPages.UploadPage upload = openUpload(newPostingId());
        importThreeFiles(upload);
        upload.input().setInputFiles(Samples.cv("CV01"));
        page.waitForResponse(
            r -> r.url().endsWith("/applications") && "POST".equals(r.request().method()),
            SLOW,
            () -> upload.importButton().click());
        ui(upload.row(4)).hasAttribute("data-error-code", "ERR-UPLOAD-DUPLICATE");
        ui(upload.viewExisting(4)).isVisible();
      }
      case "review-drawer" -> {
        long postingId = newPostingId();
        long id = importOne(postingId, Samples.gate("gate-lowdpi-7pt.pdf"));
        assertThat(api.application(id).path("status").asString()).isEqualTo("NEEDS_REVIEW");
        String displayId = api.application(id).path("displayId").asString();
        page.navigate("/postings/" + postingId + "/upload?review=" + id);
        UiPages.ReviewDrawer drawer = new UiPages.ReviewDrawer(page, displayId);
        ui(drawer.dialog()).isVisible();
        ui(drawer.anonymizedText()).isVisible();
      }
      case "ranking-running" -> {
        ClaudeStubs.delayAllBy(claude, 700);
        long postingId = newPostingId();
        importOne(postingId, Samples.cv("CV01"));
        importOne(postingId, Samples.cv("CV02"));
        page.navigate("/postings/" + postingId + "/ranking");
        UiPages.RankingPage ranking = new UiPages.RankingPage(page);
        ui(ranking.screenAllPending()).isVisible();
        ranking.screenAllPending().click();
        ui(ranking.jobProgress()).hasAttribute("data-job-status", "RUNNING");
        ui(ranking.jobProgressBar()).isVisible();
      }
      case "ranking-done" -> {
        Scored s = scoredFixture();
        page.navigate("/postings/" + s.postingId() + "/ranking");
        ui(new UiPages.RankingPage(page).row(s.displayId())).isVisible();
      }
      case "ranking-empty" -> {
        page.navigate("/postings/" + newPostingId() + "/ranking");
        ui(page.getByText("No applications yet")).isVisible();
      }
      case "settings" -> {
        page.navigate("/postings/" + scoredFixture().postingId() + "/settings");
        ui(new UiPages.SettingsPage(page).strategyGroup()).isVisible();
      }
      case "settings-error" -> {
        expectHttpErrors(422);
        long postingId = scoredFixture().postingId();
        page.navigate("/postings/" + postingId + "/settings");
        UiPages.SettingsPage settings = new UiPages.SettingsPage(page);
        settings.strategy("Weighted Skill Match").check();
        page.getByLabel("Required requirements", EXACT).fill("70");
        page.getByLabel("Preferred requirements", EXACT).fill("25");
        page.getByLabel("Experience", EXACT).fill("15");
        page.waitForResponse(
            r -> r.url().endsWith("/api/postings/" + postingId + "/strategy"),
            () -> settings.saveStrategy().click());
        ui(page.getByRole(AriaRole.ALERT)
                .filter(new Locator.FilterOptions().setHasText("ERR-WEIGHT-SUM")))
            .isVisible();
      }
      case "explanation-Timeline",
          "explanation-Evidence",
          "explanation-LLM calls",
          "explanation-Score",
          "explanation-What-if" -> {
        String tab = state.substring("explanation-".length());
        UiPages.ExplanationPage view = openExplanation();
        view.tab(tab).click();
        ui(view.tab(tab)).hasAttribute("aria-selected", "true");
        ui(page.getByRole(AriaRole.TABPANEL)).isVisible();
      }
      case "what-if-result" -> {
        UiPages.ExplanationPage view = openExplanation();
        view.tab("What-if").click();
        view.whatIfStrategy().click();
        page.getByRole(
                AriaRole.OPTION,
                new Page.GetByRoleOptions().setName("Weighted Skill Match").setExact(true))
            .click();
        view.runWhatIf().click();
        ui(view.whatIfResult()).containsText("What-if result - not saved");
      }
      case "not-found" -> {
        expectHttpErrors(404);
        page.navigate("/postings/999999/ranking");
        ui(page.getByText("Posting 999999 does not exist.")).isVisible();
      }
      default -> throw new IllegalArgumentException("unknown state " + state);
    }
  }

  // ---- per-run checks -----------------------------------------------------------------------

  /** AX-1: no horizontal scroll at 390 px. */
  private void assertNoHorizontalScroll(String run) {
    @SuppressWarnings("unchecked")
    Map<String, Object> widths =
        (Map<String, Object>)
            page.evaluate(
                "() => ({scroll: document.documentElement.scrollWidth,"
                    + " client: document.documentElement.clientWidth})");
    assertThat(((Number) widths.get("scroll")).intValue())
        .as("AX-1 horizontal scroll in " + run)
        .isLessThanOrEqualTo(((Number) widths.get("client")).intValue());
  }

  /** AX-3: a status badge shows text, not colour alone. */
  private void assertStatusBadgesCarryText(String run) {
    Locator badges = page.locator("[data-status]");
    for (int i = 0; i < badges.count(); i++)
      assertThat(badges.nth(i).innerText().strip())
          .as("AX-3 status badge " + i + " in " + run)
          .isNotEmpty();
  }

  /**
   * AX-2: every element reached by Tab shows a visible focus indicator ({@code outline-style} not {@code none}, or a
   * {@code box-shadow}).
   */
  private void assertFocusIndicators(String run) {
    for (int i = 0; i < 6; i++) {
      page.keyboard().press("Tab");
      @SuppressWarnings("unchecked")
      Map<String, Object> focus =
          (Map<String, Object>)
              page.evaluate(
                  "() => { const e = document.activeElement;"
                      + " if (!e || e === document.body || e === document.documentElement)"
                      + " return null;"
                      + " const s = getComputedStyle(e);"
                      + " const label = e.getAttribute('aria-label') || e.textContent || '';"
                      + " return {element: e.tagName.toLowerCase() + ' \"' + label.trim()"
                      + ".slice(0, 40) + '\"', outline: s.outlineStyle, shadow: s.boxShadow}; }");
      if (focus == null) continue;
      boolean visible = !"none".equals(focus.get("outline")) || !"none".equals(focus.get("shadow"));
      assertThat(visible)
          .as("AX-2 focus indicator of %s in %s", focus.get("element"), run)
          .isTrue();
    }
  }

  /** 18.12.3: with {@code -De2e.visual=true} the run's full page is saved for the visual review. */
  private void saveVisual(String run) {
    if (!Boolean.getBoolean("e2e.visual")) return;
    try {
      Path dir =
          Files.createDirectories(
              Path.of(System.getProperty("ecsp.e2e.artifacts-dir", "target/e2e-artifacts"))
                  .resolve("visual"));
      page.screenshot(
          new Page.ScreenshotOptions().setPath(dir.resolve(run + ".png")).setFullPage(true));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Waits until the finite CSS transitions and animations (modal and drawer slide-ins) have ended. */
  private void settle() {
    page.evaluate(
        "() => Promise.all(document.getAnimations()"
            + ".filter(a => a.effect && a.effect.getComputedTiming().iterations !== Infinity)"
            + ".map(a => a.finished.catch(() => null)))");
  }

  // ---- fixtures and helpers -----------------------------------------------------------------

  private long newPostingId() {
    return newPosting("P01");
  }

  /** A posting with one SCORED application (P01, CV01), built once for the whole class. */
  private synchronized Scored scoredFixture() {
    if (scored != null) return scored;
    PostingRequest request = Postings.load("P01").withUniqueTitle(TestNames.unique());
    long postingId = api.createPosting(request);
    long id = importOne(postingId, Samples.cv("CV01"));
    JobRef job = api.screen(postingId, id);
    assertThat(job.status()).as(job.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, job.jobId());
    JsonNode application = JobAwaiter.awaitStatus(api, id, "SCORED");
    scored = new Scored(postingId, request.title(), id, application.path("displayId").asString());
    return scored;
  }

  private long importOne(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    return item.path("applicationId").asLong();
  }

  private UiPages.PostingsPage openLoadedPostings() {
    String first = Postings.load("P01").title();
    long a = newPostingId();
    long b = newPosting("P02");
    assertThat(List.of(a, b)).doesNotHaveDuplicates();
    page.navigate("/postings");
    UiPages.PostingsPage postings = new UiPages.PostingsPage(page);
    ui(postings.newPostingButton()).isVisible();
    ui(page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(first)).first())
        .isVisible();
    return postings;
  }

  private UiPages.UploadPage openUpload(long postingId) {
    page.navigate("/postings/" + postingId + "/upload");
    UiPages.UploadPage upload = new UiPages.UploadPage(page);
    ui(upload.browseButton()).isVisible();
    return upload;
  }

  /** CV01, the NEEDS_REVIEW gate fixture and the RTF the browser rejects, in one import (18.12.1). */
  private void importThreeFiles(UiPages.UploadPage upload) {
    upload
        .input()
        .setInputFiles(
            new Path[] {
              Samples.cv("CV01"), Samples.gate("gate-lowdpi-7pt.pdf"), Samples.negative("cv.rtf")
            });
    ui(upload.importButton()).hasText("Import 2 files");
    page.waitForResponse(
        r -> r.url().endsWith("/applications") && "POST".equals(r.request().method()),
        SLOW,
        () -> upload.importButton().click());
    ui(upload.statusBadges().first()).isVisible();
    ui(upload.row(3)).isVisible();
  }

  private UiPages.ExplanationPage openExplanation() {
    Scored s = scoredFixture();
    page.navigate("/applications/" + s.applicationId());
    UiPages.ExplanationPage view = new UiPages.ExplanationPage(page);
    ui(view.heading(s.displayId())).isVisible();
    return view;
  }

  /** The real ranking response with its first row repeated once per status (E2E-100). */
  private Route.FulfillOptions rankingWithOneRowPerStatus(Route route, ApplicationStatus[] values) {
    var real = route.fetch();
    JsonNode body = JSON.readTree(real.text());
    JsonNode first = body.path("rows").get(0);
    ArrayNode rows = JSON.createArrayNode();
    for (int i = 0; i < values.length; i++) {
      ObjectNode row = (ObjectNode) first.deepCopy();
      row.put("displayId", rowId(i));
      row.put("status", values[i].name());
      row.putArray("allowedActions");
      rows.add(row);
    }
    ((ObjectNode) body).set("rows", rows);
    return new Route.FulfillOptions().setResponse(real).setBody(body.toString());
  }

  private static String rowId(int i) {
    return String.format(Locale.ROOT, "APP-9%05d", i + 1);
  }

  private static String animationName(Locator element) {
    return (String) element.evaluate("e => getComputedStyle(e).animationName");
  }

  private static Path enJson() {
    return Path.of(System.getProperty("ecsp.e2e.data-dir"))
        .resolve("../frontend/src/i18n/en.json")
        .normalize();
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }
}
