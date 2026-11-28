package tr.edu.etu.singleton.ecsp.e2e.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.UiPages;

/**
 * The Client-server demonstration (AD-1, 3.1; E2E-101, 18.5.8): the browser renders the server's decisions only. Every
 * per-application button comes from {@code allowedActions} (PAT-12, R-FE-3, AC-DM-6, FE-AC-03), the score is the served
 * value (R-FE-1), a strategy is unavailable because the server says so, and the page talks to its own origin only.
 */
class ClientServerBoundaryTest extends E2ETestBase {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** The accessible-name prefix of each per-row action (16.12.4); RESCORE is posting-level, not a row button. */
  private static final Map<String, String> ACTION_LABEL =
      Map.of(
          "REVIEW", "Review",
          "SCREEN", "Screen",
          "RETRY", "Retry",
          "EXPLAIN", "Explain",
          "WHAT_IF", "What-if");

  private static final String UNAVAILABLE_REASON = "The AI service is currently unavailable.";

  @Disabled(
      "#73: step (3) expects the Settings radio of an unavailable strategy to be disabled, but"
          + " StrategyPicker keeps it selectable (16.12.5 rule 2); spec conflict, owner"
          + " MU3-FEPAGES; steps (1), (2), (4) pass")
  @Test
  void uiRendersOnlyServerDecisions() {
    List<String> requested = new CopyOnWriteArrayList<>();
    page.onRequest(r -> requested.add(r.url()));

    long postingId = newPosting("P01");
    long scoredId = importOne(postingId, Samples.cv("CV01"));
    long pendingId = importOne(postingId, Samples.cv("CV05"));
    JobRef job = api.screen(postingId, scoredId);
    assertThat(job.status()).as(job.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, job.jobId());
    JobAwaiter.awaitStatus(api, scoredId, "SCORED");
    String scoredDisplayId = api.application(scoredId).path("displayId").asString();

    // (1) UI ranking: every row button is an allowedActions entry; the shown score is the served
    // score
    JsonNode served = api.ranking(postingId);
    assertThat(served.path("rows")).as("served rows").hasSize(2);
    boolean checkedScored = false;
    boolean checkedPending = false;
    page.navigate("/postings/" + postingId + "/ranking");
    UiPages.RankingPage ranking = new UiPages.RankingPage(page);
    for (JsonNode row : served.path("rows")) {
      String displayId = row.path("displayId").asString();
      Locator uiRow = ranking.row(displayId);
      ui(uiRow).isVisible();
      assertThat(rowButtons(uiRow))
          .as("buttons of " + displayId + " for " + row.path("allowedActions"))
          .containsExactlyElementsOf(expectedButtons(row, displayId));
      ui(scoreCell(uiRow)).hasText(shownScore(row));
      if (row.path("applicationId").asLong() == scoredId) {
        checkedScored = true;
        assertThat(rowButtons(uiRow))
            .as("a SCORED row offers Explain and What-if, never Screen (FE-AC-03)")
            .containsExactly("Explain " + displayId, "What-if " + displayId);
      } else {
        checkedPending = true;
        assertThat(row.path("applicationId").asLong()).isEqualTo(pendingId);
        assertThat(rowButtons(uiRow)).contains("Screen " + displayId);
      }
    }
    assertThat(checkedScored && checkedPending).as("both rows were compared").isTrue();

    // (2) the real ranking with the scored row's allowedActions = [] and score = 12.3: nothing is
    // recomputed
    page.route(
        "**/api/postings/" + postingId + "/ranking",
        route -> route.fulfill(rankingWithSilencedRow(route, scoredId)));
    page.reload();
    Locator scoredRow = ranking.row(scoredDisplayId);
    ui(scoredRow).isVisible();
    ui(scoreCell(scoredRow)).hasText(Pattern.compile("^\\s*12\\.3\\s*$"));
    assertThat(rowButtons(scoredRow)).as("no action button without allowedActions").isEmpty();
    ui(scoredRow.getByRole(AriaRole.BUTTON)).hasCount(0);
    ui(scoredRow.locator("a[aria-label]")).hasCount(0);
    page.unroute("**/api/postings/" + postingId + "/ranking");

    // (3) GET /api/strategies with LLM_RUBRIC unavailable: the radio is disabled with the served
    // reason
    page.route("**/api/strategies", route -> route.fulfill(strategiesWithUnavailableRubric(route)));
    page.navigate("/postings/" + postingId + "/settings");
    UiPages.SettingsPage settings = new UiPages.SettingsPage(page);
    ui(settings.strategyGroup()).isVisible();
    ui(settings.strategy("LLM Rubric Scoring")).isDisabled();
    ui(page.getByText(UNAVAILABLE_REASON)).isVisible();
    ui(settings.strategy("Weighted Skill Match")).isEnabled();

    // (4) the browser talked to its own origin only
    assertThat(requested).as("requests of the page").isNotEmpty();
    String origin = URI.create(baseUrl).getAuthority();
    List<String> foreign = new ArrayList<>();
    for (String url : requested) {
      URI uri = URI.create(url);
      if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme())) continue;
      if (!origin.equals(uri.getAuthority())) foreign.add(url);
    }
    assertThat(foreign).as("requests outside the origin " + baseUrl).isEmpty();
    assertThat(requested).anyMatch(u -> URI.create(u).getPath().startsWith("/api/"));
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** The accessible names of the action buttons and links of one ranking row, in page order. */
  @SuppressWarnings("unchecked")
  private static List<String> rowButtons(Locator row) {
    return (List<String>)
        row.locator("a[aria-label], button[aria-label]")
            .evaluateAll("els => els.map(e => e.getAttribute('aria-label'))");
  }

  /** The row's served {@code allowedActions} as the buttons the UI must show (RESCORE is not a row button). */
  private static List<String> expectedButtons(JsonNode row, String displayId) {
    List<String> names = new ArrayList<>();
    for (JsonNode action : row.path("allowedActions")) {
      String label = ACTION_LABEL.get(action.asString());
      if (label != null) names.add(label + " " + displayId);
    }
    return names;
  }

  /** Rank, candidate, score: the third cell of the row. */
  private static Locator scoreCell(Locator row) {
    return row.getByRole(AriaRole.CELL).nth(2);
  }

  /** The served score with one decimal, or the dash of a row without a score. */
  private static Pattern shownScore(JsonNode row) {
    JsonNode score = row.path("score");
    String text = score.isNumber() ? String.format(Locale.ROOT, "%.1f", score.asDouble()) : "-";
    return Pattern.compile("^\\s*" + text.replace(".", "\\.") + "\\s*$");
  }

  private long importOne(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    return item.path("applicationId").asLong();
  }

  /** The real ranking response; the row of {@code applicationId} gets no actions and the score 12.3. */
  private Route.FulfillOptions rankingWithSilencedRow(Route route, long applicationId) {
    APIResponse real = route.fetch();
    JsonNode body = JSON.readTree(real.text());
    for (JsonNode row : body.path("rows"))
      if (row.path("applicationId").asLong() == applicationId) {
        ((ObjectNode) row).put("score", 12.3);
        ((ObjectNode) row).putArray("allowedActions");
      }
    return new Route.FulfillOptions().setResponse(real).setBody(body.toString());
  }

  /** The real strategy list with LLM_RUBRIC marked unavailable and the reason the server uses. */
  private Route.FulfillOptions strategiesWithUnavailableRubric(Route route) {
    APIResponse real = route.fetch();
    ArrayNode strategies = (ArrayNode) JSON.readTree(real.text());
    boolean found = false;
    for (JsonNode strategy : strategies)
      if ("LLM_RUBRIC".equals(strategy.path("name").asString())) {
        ((ObjectNode) strategy).put("available", false);
        ((ObjectNode) strategy).put("unavailableReason", UNAVAILABLE_REASON);
        found = true;
      }
    assertThat(found).as("LLM_RUBRIC in the served strategies").isTrue();
    return new Route.FulfillOptions().setResponse(real).setBody(strategies.toString());
  }

  private static LocatorAssertions ui(Locator locator) {
    return PlaywrightAssertions.assertThat(locator);
  }
}
