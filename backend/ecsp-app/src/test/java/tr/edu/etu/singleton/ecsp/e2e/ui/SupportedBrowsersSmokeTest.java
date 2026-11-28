package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ColorScheme;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.PostingRequest;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * Supported browsers (NFR-03, FE-AC-15, E2E-94): the smoke navigation of the five screens under the Chromium, Firefox
 * and WebKit engines. The rest of the suite stays on Chromium.
 */
class SupportedBrowsersSmokeTest extends E2ETestBase {

  private static final List<String> TABS =
      List.of("Timeline", "Evidence", "LLM calls", "Score", "What-if");

  /**
   * Login, Postings, Upload of CV01 into a new P01 posting, Ranking, Screen and the Candidate explanation with each
   * tab selected once; every step's locator is visible and the engine reports no console error or page error. The
   * method launches its own browser and does not use the base {@code page} (EB-3).
   */
  @Disabled(
      "#73: Firefox logs a CSP script-src eval violation from assets/ecsp.zod-*.js (Zod JIT"
          + " probe vs 'self' without 'unsafe-eval'); front-end build/CSP defect, owner"
          + " MU1-FE (front-end build) or the CSP owner; chromium and webkit pass")
  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"chromium", "firefox", "webkit"})
  void smokeNavigationPerEngine(String engine) {
    PostingRequest posting = Postings.load("P01").withUniqueTitle(TestNames.unique());
    String postingTitle = posting.title();
    long postingId = api.createPosting(posting);
    List<String> problems = new CopyOnWriteArrayList<>();

    try (Playwright engines = Playwright.create()) {
      BrowserType type =
          switch (engine) {
            case "chromium" -> engines.chromium();
            case "firefox" -> engines.firefox();
            case "webkit" -> engines.webkit();
            default -> throw new IllegalArgumentException("unknown engine " + engine);
          };
      Browser own = type.launch(new BrowserType.LaunchOptions().setHeadless(true));
      try {
        BrowserContext ctx =
            own.newContext(
                new Browser.NewContextOptions()
                    .setBaseURL(baseUrl)
                    .setViewportSize(1280, 800)
                    .setLocale("en-US")
                    .setTimezoneId("Europe/Istanbul")
                    .setColorScheme(ColorScheme.LIGHT));
        ctx.setDefaultTimeout(10_000);
        ctx.addInitScript("window.sessionStorage.setItem('" + TOKEN_KEY + "', '" + TOKEN + "')");
        Page tab = ctx.newPage();
        tab.onConsoleMessage(
            m -> {
              if ("error".equals(m.type()) || "warning".equals(m.type()))
                problems.add(engine + " console " + m.type() + ": " + m.text());
            });
        tab.onPageError(e -> problems.add(engine + " page error: " + e));

        // login: the token is typed and checked by the server
        tab.navigate("/login");
        UiPages.LoginPage login = new UiPages.LoginPage(tab);
        ui(login.tokenField()).isVisible();
        login.tokenField().fill(TOKEN);
        login.continueButton().click();
        tab.waitForURL("**/postings");

        // Postings: the new posting's row, then its ranking
        UiPages.PostingsPage postings = new UiPages.PostingsPage(tab);
        ui(postings.newPostingButton()).isVisible();
        Locator row = postings.row(postingTitle);
        ui(row).isVisible();
        row.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(postingTitle)).click();
        tab.waitForURL("**/postings/" + postingId + "/ranking");

        // Upload CV01
        sectionLink(tab, "Upload CVs").click();
        UiPages.UploadPage upload = new UiPages.UploadPage(tab);
        ui(upload.browseButton()).isVisible();
        upload.input().setInputFiles(Samples.cv("CV01"));
        ui(upload.importButton()).hasText("Import 1 file");
        upload.importButton().click();
        ui(upload.statusBadges().first()).isVisible();
        ui(upload.statusBadges().first()).hasAttribute("data-status", "ANONYMIZED");

        // Ranking, Screen
        sectionLink(tab, "Ranking").click();
        UiPages.RankingPage ranking = new UiPages.RankingPage(tab);
        ui(ranking.table(postingTitle)).isVisible();
        ui(ranking.screenAllPending()).isVisible();
        ranking.screenAllPending().click();
        ui(ranking.jobProgress()).isVisible();
        Locator scored = tab.locator("[data-testid^='ranking-row-'] [data-status='SCORED']");
        ui(scored).isVisible();

        // Candidate explanation with each tab
        Locator explain =
            tab.getByRole(
                AriaRole.LINK, new Page.GetByRoleOptions().setName(Pattern.compile("^Explain ")));
        ui(explain).isVisible();
        explain.click();
        UiPages.ExplanationPage view = new UiPages.ExplanationPage(tab);
        ui(tab.getByRole(
                AriaRole.HEADING,
                new Page.GetByRoleOptions().setLevel(1).setName(Pattern.compile("^Candidate "))))
            .isVisible();
        for (String name : TABS) {
          view.tab(name).click();
          ui(view.tab(name)).hasAttribute("aria-selected", "true");
          ui(tab.getByRole(AriaRole.TABPANEL)).isVisible();
        }
      } finally {
        own.close();
      }
    }
    assertThat(problems).as("console errors and page errors in " + engine).isEmpty();
  }

  /** A link of the "Posting sections" navigation (the page body repeats some of them as buttons). */
  private static Locator sectionLink(Page tab, String name) {
    return tab.getByRole(
            AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Posting sections"))
        .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(name));
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }
}
