package tr.edu.etu.singleton.ecsp.e2e.support;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * JDBC helper of the E2E tests (18.2.4): counts, the LLM cache eviction of DEC-TEST-05, the quiescence wait, the text
 * column sweep of {@link DbPiiScanner} and the damage helpers of the gap scenarios (7.5.3, E2E-45, E2E-98), which act on
 * the official run's rows of 14.3. Not pattern code.
 */
public final class TestDb {
  private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,62}");

  /** E2E-45: the corrupt {@code state_json} of a snapshot. */
  static final String BROKEN_SNAPSHOT = "{\"formatVersion\":1,\"kind\":\"FULL\",\"broken\":";

  static final String BROKEN_RECORD = "{\"broken\":";
  static final String BROKEN_PROFILE = "{\"formatVersion\":1,\"id\":";

  private final JdbcClient jdbc;

  public TestDb(JdbcClient jdbc) {
    this.jdbc = Objects.requireNonNull(jdbc);
  }

  /** DEC-TEST-05: deletes every row of {@code llm_response_cache}. */
  public void clearLlmCache() {
    jdbc.sql("DELETE FROM llm_response_cache").update();
  }

  /** DEC-TEST-05: waits until no {@code screening_job} is QUEUED or RUNNING; fails after {@code timeout}. */
  public void awaitQuiescence(Duration timeout) {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (true) {
      long open =
          jdbc.sql("SELECT COUNT(*) FROM screening_job WHERE status IN ('QUEUED', 'RUNNING')")
              .query(Long.class)
              .single();
      if (open == 0) return;
      if (System.nanoTime() > deadline)
        throw new AssertionError(
            open + " screening job(s) still QUEUED or RUNNING after " + timeout);
      pause();
    }
  }

  public long count(String table) {
    return jdbc.sql("SELECT COUNT(*) FROM " + name(table)).query(Long.class).single();
  }

  public Map<String, Long> counts(String... tables) {
    Map<String, Long> m = new LinkedHashMap<>();
    for (String t : tables) m.put(t, count(t));
    return m;
  }

  /** G3 / G5: overwrites {@code state_json} of the snapshot labelled {@code beforeStage} ({@code "COMPLETED"} = final). */
  public void corruptSnapshotJson(long applicationId, String beforeStage) {
    long snapshot = snapshotId(applicationId, beforeStage);
    jdbc.sql("UPDATE profile_snapshot SET state_json = ? WHERE id = ?")
        .params(BROKEN_SNAPSHOT, snapshot)
        .update();
  }

  /** G1: overwrites {@code facts_json} of the record of {@code stage} with text that is not JSON. */
  public void corruptRecordJson(long applicationId, String stage) {
    long record = recordId(applicationId, stage);
    jdbc.sql("UPDATE stage_record SET facts_json = ? WHERE id = ?")
        .params(BROKEN_RECORD, record)
        .update();
  }

  /** G2: removes the official run's entry of {@code stage} (its record slot). */
  public void deleteRecordEntry(long applicationId, String stage) {
    if ("COMPLETED".equals(stage))
      throw new IllegalArgumentException("COMPLETED has no record; use deleteSnapshotEntry");
    expectOne(
        jdbc.sql("DELETE FROM run_entry WHERE run_id = ? AND stage = ?")
            .params(officialRun(applicationId), stage)
            .update(),
        "run_entry " + stage);
  }

  /** G4 / G6: removes the snapshot labelled {@code beforeStage} from the official run's trail. */
  public void deleteSnapshotEntry(long applicationId, String beforeStage) {
    long run = officialRun(applicationId);
    int n =
        "COMPLETED".equals(beforeStage)
            ? jdbc.sql("DELETE FROM run_entry WHERE run_id = ? AND stage = 'COMPLETED'")
                .params(run)
                .update()
            : jdbc.sql("UPDATE run_entry SET snapshot_id = NULL WHERE run_id = ? AND stage = ?")
                .params(run, beforeStage)
                .update();
    expectOne(n, "run_entry " + beforeStage);
  }

  /** G7: the official run's snapshot labelled {@code beforeStage} becomes the other application's snapshot. */
  public void pointSnapshotToOtherApplication(
      long applicationId, long otherApplicationId, String beforeStage) {
    long foreign = snapshotId(otherApplicationId, beforeStage);
    expectOne(
        jdbc.sql("UPDATE run_entry SET snapshot_id = ? WHERE run_id = ? AND stage = ?")
            .params(foreign, officialRun(applicationId), beforeStage)
            .update(),
        "run_entry " + beforeStage);
  }

  /** G8: deletes the official run's {@code candidate_profile} row. */
  public void deleteCandidateProfile(long applicationId) {
    expectOne(
        jdbc.sql("DELETE FROM candidate_profile WHERE run_id = ?")
            .params(officialRun(applicationId))
            .update(),
        "candidate_profile");
  }

  /** G9: overwrites the official profile's {@code profile_json} with text that cannot be decoded. */
  public void corruptProfileJson(long applicationId) {
    expectOne(
        jdbc.sql("UPDATE candidate_profile SET profile_json = ? WHERE run_id = ?")
            .params(BROKEN_PROFILE, officialRun(applicationId))
            .update(),
        "candidate_profile");
  }

  /** Every non-null value of every character or CLOB column of the application's schema (DbPiiScanner core). */
  public List<String> allTextColumnValues() {
    List<String[]> columns =
        jdbc.sql(
                "SELECT TABLE_NAME, COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA"
                    + " = 'PUBLIC' AND DATA_TYPE IN ('CHARACTER VARYING', 'CHARACTER', 'CHARACTER"
                    + " LARGE OBJECT') ORDER BY TABLE_NAME, ORDINAL_POSITION")
            .query((rs, i) -> new String[] {rs.getString(1), rs.getString(2)})
            .list();
    List<String> values = new ArrayList<>();
    for (String[] c : columns)
      values.addAll(
          jdbc.sql(
                  "SELECT \""
                      + c[1]
                      + "\" FROM \""
                      + c[0]
                      + "\" WHERE \""
                      + c[1]
                      + "\" IS NOT NULL")
              .query(String.class)
              .list());
    return values;
  }

  /** One column of one {@code application} row as text (null when SQL NULL). */
  public String applicationColumn(long id, String column) {
    return jdbc.sql(
            "SELECT CAST(" + name(column) + " AS CHARACTER VARYING) FROM application WHERE id = ?")
        .params(id)
        .query(String.class)
        .optional()
        .orElse(null);
  }

  // ---- helpers -------------------------------------------------------------------------------

  private long officialRun(long applicationId) {
    Long run =
        jdbc.sql("SELECT official_run_id FROM application WHERE id = ?")
            .params(applicationId)
            .query(Long.class)
            .optional()
            .orElse(null);
    if (run == null)
      throw new IllegalStateException("application " + applicationId + " has no official run");
    return run;
  }

  private long snapshotId(long applicationId, String label) {
    return jdbc.sql(
            "SELECT snapshot_id FROM run_entry WHERE run_id = ? AND stage = ? AND snapshot_id IS"
                + " NOT NULL")
        .params(officialRun(applicationId), label)
        .query(Long.class)
        .optional()
        .orElseThrow(
            () -> new IllegalStateException("no snapshot " + label + " for " + applicationId));
  }

  private long recordId(long applicationId, String stage) {
    return jdbc.sql(
            "SELECT record_id FROM run_entry WHERE run_id = ? AND stage = ? AND record_id IS NOT"
                + " NULL")
        .params(officialRun(applicationId), stage)
        .query(Long.class)
        .optional()
        .orElseThrow(
            () -> new IllegalStateException("no record " + stage + " for " + applicationId));
  }

  private static String name(String identifier) {
    if (identifier == null || !NAME.matcher(identifier).matches())
      throw new IllegalArgumentException("not a table or column name: " + identifier);
    return identifier;
  }

  private static void expectOne(int rows, String what) {
    if (rows != 1)
      throw new IllegalStateException(what + ": " + rows + " rows changed, expected 1");
  }

  private static void pause() {
    try {
      Thread.sleep(100);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError("interrupted while waiting", e);
    }
  }
}
