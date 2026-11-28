package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIRequest;
import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Playwright;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.EcspApi;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Postings;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.e2e.support.StandaloneApp;
import tr.edu.etu.singleton.ecsp.e2e.support.TestNames;

/**
 * Purge P2 of 17.10.4 / 14.11 (E2E-90, DB-AC-10): the committed script {@code docs/ops/purge-posting.sql} removes one
 * posting and everything derived from it from a stopped application's database and leaves every other posting alone.
 */
class PurgePostingScriptTest extends E2ETestBase {

  private static final String DATABASE = "ecsp-purge";
  private static final String URL = "jdbc:h2:mem:" + DATABASE + ";DB_CLOSE_DELAY=-1";

  /** The twelve tables of 14.3; the first ten are derived from a posting, the last two are the LLM stores. */
  private static final List<String> TABLES =
      List.of(
          "job_posting",
          "posting_requirement",
          "application",
          "screening_run",
          "run_entry",
          "profile_snapshot",
          "stage_record",
          "candidate_profile",
          "screening_job",
          "screening_job_item",
          "llm_request_log",
          "llm_response_cache");

  @TempDir Path tmp;

  @Test
  void purgeRemovesOnlyThatPosting() throws IOException, SQLException {
    long purged;
    long kept;
    Map<String, Long> keptCounts;
    Map<String, Long> purgedCounts;
    List<Long> purgedApplications;
    try (Playwright pw = Playwright.create();
        StandaloneApp app = StandaloneApp.start(DATABASE, claude.baseUrl(), Map.of())) {
      EcspApi a = app.api(pw);
      try {
        // one CV in each of two postings, screened to SCORED (the fake Claude answers every stage)
        purged = a.createPosting(Postings.load("P01").withUniqueTitle(TestNames.unique()));
        kept = a.createPosting(Postings.load("P02").withUniqueTitle(TestNames.unique()));
        screened(a, purged, Samples.cv("CV01"));
        screened(a, kept, Samples.cv("CV03"));
      } finally {
        a.dispose();
      }
    } // StandaloneApp 1 is stopped: the script runs against a database no application uses

    JdbcClient jdbc = jdbc();
    purgedApplications =
        jdbc.sql("SELECT id FROM application WHERE posting_id = ?")
            .params(purged)
            .query(Long.class)
            .list();
    assertThat(purgedApplications).hasSize(1);
    purgedCounts = scopedCounts(jdbc, purged);
    keptCounts = scopedCounts(jdbc, kept);
    // not vacuous: the purged posting owns rows in every table the script has to reach
    assertThat(purgedCounts).hasSize(TABLES.size());
    purgedCounts.forEach((table, rows) -> assertThat(rows).as("rows of %s", table).isPositive());
    keptCounts.forEach((table, rows) -> assertThat(rows).as("kept rows of %s", table).isPositive());
    assertThat(jdbc.sql("SELECT COUNT(*) FROM llm_response_cache").query(Long.class).single())
        .isPositive();

    Path script = tmp.resolve("purge-posting-" + purged + ".sql");
    Files.writeString(script, withPostingId(purged), StandardCharsets.UTF_8);
    org.h2.tools.RunScript.execute(URL, "sa", "", script.toString(), StandardCharsets.UTF_8, false);

    // zero rows for the purged posting's applications and jobs in all twelve tables
    assertThat(scopedCounts(jdbc, purged, purgedApplications).values())
        .as("rows left of the purged posting")
        .containsOnly(0L);
    // the other posting's rows and its request-log rows are unchanged, the cache is empty
    Map<String, Long> after = totals(jdbc);
    for (String table : TABLES) {
      long expected = table.equals("llm_response_cache") ? 0 : keptCounts.get(table);
      assertThat(after.get(table)).as("rows of %s after the purge", table).isEqualTo(expected);
    }

    // StandaloneApp 2 on the same database lists exactly the surviving posting
    try (Playwright pw = Playwright.create();
        StandaloneApp app = StandaloneApp.start(DATABASE, claude.baseUrl(), Map.of())) {
      APIRequestContext request =
          pw.request()
              .newContext(
                  new APIRequest.NewContextOptions()
                      .setBaseURL(app.baseUrl())
                      .setExtraHTTPHeaders(Map.of("Authorization", "Bearer " + TOKEN)));
      try {
        APIResponse response = request.get("/api/postings");
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode postings = JsonMapper.builder().build().readTree(response.text());
        assertThat(postings.isArray()).isTrue();
        assertThat(ids(postings)).containsExactly(kept);
      } finally {
        request.dispose();
      }
    }
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** The committed script with its {@code SET @POSTING_ID = 0;} line replaced (17.10.4: "edit: SET @POSTING_ID = 3;"). */
  private static String withPostingId(long postingId) throws IOException {
    Path file = Path.of("../../docs/ops/purge-posting.sql");
    String script = Files.readString(file, StandardCharsets.UTF_8);
    String placeholder = "SET @POSTING_ID = 0;";
    assertThat(script).as("the script of 17.10.4 P2").contains(placeholder);
    return script.replace(placeholder, "SET @POSTING_ID = " + postingId + ";");
  }

  /** Imports one CV, confirms a pending review (E2E-03 step 3) and screens it to SCORED. */
  private static void screened(EcspApi a, long postingId, Path cv) {
    ImportResponse imported = a.upload(postingId, cv);
    assertThat(imported.status()).isEqualTo(200);
    JsonNode item = imported.body().path("items").get(0);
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
      int status =
          a.review(
                  id,
                  "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":["
                      + keys
                      + "]}")
              .status();
      assertThat(status).as("CONFIRM of %d", id).isEqualTo(200);
    }
    JobRef ref = a.screen(postingId, id);
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(a, ref.jobId());
    assertThat(a.application(id).path("status").asString()).isEqualTo("SCORED");
  }

  private static JdbcClient jdbc() {
    SimpleDriverDataSource ds = new SimpleDriverDataSource();
    ds.setDriverClass(org.h2.Driver.class);
    ds.setUrl(URL);
    ds.setUsername("sa");
    ds.setPassword("");
    return JdbcClient.create(ds);
  }

  private static List<Long> ids(JsonNode postings) {
    return postings.valueStream().map(p -> p.path("id").asLong()).toList();
  }

  private static Map<String, Long> totals(JdbcClient jdbc) {
    Map<String, Long> m = new LinkedHashMap<>();
    for (String table : TABLES)
      m.put(table, jdbc.sql("SELECT COUNT(*) FROM " + table).query(Long.class).single());
    return m;
  }

  private static Map<String, Long> scopedCounts(JdbcClient jdbc, long postingId) {
    List<Long> applications =
        jdbc.sql("SELECT id FROM application WHERE posting_id = ?")
            .params(postingId)
            .query(Long.class)
            .list();
    return scopedCounts(jdbc, postingId, applications);
  }

  /**
   * Rows derived from one posting, table by table: through {@code posting_id}, through its application ids (also for
   * the log rows, which have no foreign key), through its runs and its jobs. {@code llm_response_cache} carries no link
   * (DEC-DB-11): its total is reported.
   */
  private static Map<String, Long> scopedCounts(
      JdbcClient jdbc, long postingId, List<Long> applications) {
    String apps = applications.isEmpty() ? "NULL" : join(applications);
    String runs = "SELECT id FROM screening_run WHERE application_id IN (" + apps + ")";
    String jobs = "SELECT id FROM screening_job WHERE posting_id = " + postingId;
    Map<String, String> where = new LinkedHashMap<>();
    where.put("job_posting", "id = " + postingId);
    where.put("posting_requirement", "posting_id = " + postingId);
    where.put("application", "posting_id = " + postingId);
    where.put("screening_run", "application_id IN (" + apps + ")");
    where.put("run_entry", "run_id IN (" + runs + ")");
    where.put("profile_snapshot", "application_id IN (" + apps + ")");
    where.put("stage_record", "application_id IN (" + apps + ")");
    where.put("candidate_profile", "application_id IN (" + apps + ")");
    where.put("screening_job", "posting_id = " + postingId);
    where.put("screening_job_item", "job_id IN (" + jobs + ")");
    where.put("llm_request_log", "application_id IN (" + apps + ")");
    where.put("llm_response_cache", "1 = 1");
    Map<String, Long> m = new LinkedHashMap<>();
    where.forEach(
        (table, condition) ->
            m.put(
                table,
                jdbc.sql("SELECT COUNT(*) FROM " + table + " WHERE " + condition)
                    .query(Long.class)
                    .single()));
    return m;
  }

  private static String join(List<Long> ids) {
    return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
  }
}
