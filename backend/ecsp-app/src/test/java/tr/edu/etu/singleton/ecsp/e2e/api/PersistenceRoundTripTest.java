package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;
import tr.edu.etu.singleton.ecsp.infrastructure.json.DomainJson;
import tr.edu.etu.singleton.ecsp.infrastructure.json.MementoStateJson;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.profile.MementoState;

/**
 * The persisted JSON documents (14.5, 5.10): E2E-85 re-serializes every stored text of a real screening of the 20 sample
 * CVs unchanged (DB-AC-03, AC-DM-5, AC-DM-10, DEC-DB-01), E2E-86 checks the property order of every document against the
 * record components (DB-AC-04, JS-1, JS-8, M-10). A failure names table, column and row id, never the stored text.
 */
class PersistenceRoundTripTest extends E2ETestBase {

  /** 18.10.1: the primary posting of each sample CV. */
  private static final Map<String, List<String>> PRIMARY =
      Map.of(
          "P01", List.of("CV01", "CV07", "CV09", "CV11", "CV12", "CV13", "CV14", "CV18"),
          "P02", List.of("CV03", "CV04", "CV06", "CV10", "CV15", "CV19"),
          "P03", List.of("CV05", "CV08", "CV16"),
          "P04", List.of("CV02", "CV17"),
          "P05", List.of("CV20"));

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;
  @Autowired DomainJson domainJson;
  @Autowired MementoStateJson mementoJson;

  // ---- E2E-85 -------------------------------------------------------------------------------

  @Test
  @Timeout(600)
  void jsonColumnsRoundTripByteIdentically() {
    List<Long> postings = new ArrayList<>();
    List<Long> applications = new ArrayList<>();
    for (String posting : List.of("P01", "P02", "P03", "P04", "P05")) {
      long postingId = newPosting(posting);
      postings.add(postingId);
      applications.addAll(screened(postingId, PRIMARY.get(posting)));
    }
    assertThat(applications).hasSize(20);

    // every JSON column of 14.5.4 and profile_snapshot.state_json: write(read(text)) equals text
    for (Row row :
        rows("job_posting", "id", "strategy_config_json", "id IN (" + ids(postings) + ")"))
      same(row, domainJson.writeStrategyConfig(domainJson.readStrategyConfig(row.text())));
    for (Row row :
        rows(
            "screening_run",
            "id",
            "strategy_config_json",
            "application_id IN (" + ids(applications) + ")"))
      same(row, domainJson.writeStrategyConfig(domainJson.readStrategyConfig(row.text())));

    String own = "id IN (" + ids(applications) + ")";
    for (Row row : rows("application", "id", "acknowledged_pii_keys", own))
      same(row, domainJson.writeSortedStrings(domainJson.readSortedStrings(row.text())));
    for (Row row : rows("application", "id", "review_reasons", own))
      same(row, domainJson.writeReviewReasons(domainJson.readReviewReasons(row.text())));
    for (Row row :
        rows(
            "application", "id", "anonymized_cv_json", own + " AND anonymized_cv_json IS NOT NULL"))
      same(row, domainJson.writeAnonymizedCv(domainJson.readAnonymizedCv(row.text())));
    for (Row row :
        rows(
            "application",
            "id",
            "pii_fingerprints_json",
            own + " AND pii_fingerprints_json IS NOT NULL"))
      same(row, domainJson.writeSortedStrings(domainJson.readSortedStrings(row.text())));

    int spans = 0;
    for (long id : applications) spans += redactionsOf(id);
    assertThat(spans).as("redaction spans of the 20 CVs").isPositive();

    String ofApplications = "application_id IN (" + ids(applications) + ")";
    for (Row row : rows("profile_snapshot", "id", "state_json", ofApplications))
      same(row, mementoJson.write(mementoJson.read(row.text())));
    for (Row row : rows("stage_record", "id", "llm_calls_json", ofApplications))
      same(row, domainJson.writeLlmCalls(domainJson.readLlmCalls(row.text())));
    for (Row row : rows("stage_record", "id", "facts_json", ofApplications))
      same(row, domainJson.writeFacts(domainJson.readFacts(row.text())));
    for (Row row : rows("candidate_profile", "run_id", "profile_json", ofApplications))
      same(row, domainJson.writeProfile(domainJson.readProfile(row.text())));
    List<Row> metadata = rows("llm_response_cache", "cache_key", "metadata_json", "1 = 1");
    assertThat(metadata).as("rows of llm_response_cache").isNotEmpty();
    for (Row row : metadata) same(row, domainJson.writeLlmCall(domainJson.readLlmCall(row.text())));
  }

  /** AC-DM-10, DEC-ANON-25: the stored list decodes to an equal list, indexes placeholder tokens, NULL iff no CV. */
  private int redactionsOf(long applicationId) {
    String cvText =
        jdbc.sql("SELECT anonymized_cv_json FROM application WHERE id = ?")
            .params(applicationId)
            .query(String.class)
            .optional()
            .orElse(null);
    String spansText =
        jdbc.sql("SELECT redactions_json FROM application WHERE id = ?")
            .params(applicationId)
            .query(String.class)
            .optional()
            .orElse(null);
    String where = "application.redactions_json row " + applicationId;
    assertThat(spansText == null)
        .as("%s is NULL exactly when anonymized_cv_json is", where)
        .isEqualTo(cvText == null);
    if (spansText == null) return 0;
    List<RedactionSpan> spans = domainJson.readRedactions(spansText);
    assertThat(domainJson.readRedactions(spansText))
        .as("%s decodes twice to equal lists", where)
        .isEqualTo(spans);
    String text = domainJson.readAnonymizedCv(cvText).text();
    for (RedactionSpan span : spans) {
      assertThat(span.end())
          .as("%s: span end within the text", where)
          .isLessThanOrEqualTo(text.length());
      String placeholder =
          span.type()
              .placeholder()
              .orElseThrow(
                  () ->
                      new AssertionError(
                          where + ": span of type " + span.type() + " has no placeholder"));
      assertThat(text.substring(span.start(), span.end()))
          .as(
              "%s: span %d..%d indexes the placeholder of %s",
              where, span.start(), span.end(), span.type())
          .isEqualTo(placeholder);
    }
    return spans.size();
  }

  // ---- E2E-86 -------------------------------------------------------------------------------

  @Test
  void jsonPropertiesFollowComponentOrder() {
    long postingId = newPosting("P01");
    List<Long> applications = screened(postingId, List.of("CV01"));
    String ofApplications = "application_id IN (" + ids(applications) + ")";

    for (Row row : rows("job_posting", "id", "strategy_config_json", "id = " + postingId))
      order(row, row.text(), StrategyConfig.class, false);
    for (Row row : rows("screening_run", "id", "strategy_config_json", ofApplications))
      order(row, row.text(), StrategyConfig.class, false);
    for (Row row :
        rows("application", "id", "anonymized_cv_json", "id IN (" + ids(applications) + ")"))
      order(row, row.text(), AnonymizedCv.class, false);
    for (Row row :
        rows("application", "id", "redactions_json", "id IN (" + ids(applications) + ")"))
      order(row, row.text(), new TypeRef<List<RedactionSpan>>() {}.type(), false);
    for (Row row : rows("profile_snapshot", "id", "state_json", ofApplications))
      order(row, row.text(), MementoState.class, true);
    for (Row row : rows("stage_record", "id", "llm_calls_json", ofApplications))
      order(row, row.text(), new TypeRef<List<LlmCallMetadata>>() {}.type(), false);
    for (Row row : rows("candidate_profile", "run_id", "profile_json", ofApplications))
      order(row, row.text(), CandidateProfile.class, true);
    for (Row row : rows("llm_response_cache", "cache_key", "metadata_json", "1 = 1"))
      order(row, row.text(), LlmCallMetadata.class, false);
    // plain maps: stage_record.facts_json keys ascending (R-DM-6)
    for (Row row : rows("stage_record", "id", "facts_json", ofApplications)) {
      List<String> keys = names(parse(row, row.text()));
      assertThat(keys).as("%s property order", row).isSorted();
    }
    assertThat(rows("profile_snapshot", "id", "state_json", ofApplications))
        .as("snapshots written by the screening")
        .isNotEmpty();
  }

  /** One stored cell: where it is, and its text (never printed). */
  private record Row(String table, String column, String id, String text) {
    @Override
    public String toString() {
      return table + "." + column + " row " + id;
    }
  }

  /** Reflective capture of a generic type, as a class literal cannot name {@code List<X>}. */
  private abstract static class TypeRef<T> {
    Type type() {
      return ((ParameterizedType) getClass().getGenericSuperclass()).getActualTypeArguments()[0];
    }
  }

  private void order(Row row, String text, Type type, boolean enveloped) {
    JsonNode node = parse(row, text);
    if (enveloped) {
      List<String> names = names(node);
      assertThat(names).as("%s property order", row).startsWith("formatVersion");
      ObjectNode body = JSON.createObjectNode();
      node.properties().stream().skip(1).forEach(e -> body.set(e.getKey(), e.getValue()));
      node = body;
    }
    checkOrder(row.toString(), node, type);
  }

  /**
   * The property names of every object equal the component names of its record type in component order; a sealed type
   * starts with its discriminator ({@code type} or {@code kind}, JS-8) followed by the components of one permitted record.
   */
  private static void checkOrder(String where, JsonNode node, Type type) {
    Class<?> raw = rawClass(type);
    if (node.isArray()) {
      Type element = elementType(type);
      int i = 0;
      for (JsonNode child : node) checkOrder(where + "[" + i++ + "]", child, element);
    } else if (node.isObject()) {
      List<String> actual = names(node);
      if (Map.class.isAssignableFrom(raw)) {
        Type value = ((ParameterizedType) type).getActualTypeArguments()[1];
        node.properties().forEach(e -> checkOrder(where + "." + e.getKey(), e.getValue(), value));
      } else if (raw.isRecord()) {
        checkRecord(where, node, raw, actual);
      } else if (raw.isSealed()) {
        assertThat(actual.get(0)).as("%s discriminator", where).isIn("type", "kind");
        List<String> rest = actual.subList(1, actual.size());
        Class<?> chosen = null;
        for (Class<?> permitted : raw.getPermittedSubclasses())
          if (permitted.isRecord() && componentNames(permitted).equals(rest)) chosen = permitted;
        assertThat(chosen)
            .as(
                "%s: no permitted record of %s has the components %s",
                where, raw.getSimpleName(), rest)
            .isNotNull();
        checkComponents(where, node, chosen);
      } else {
        fail("%s: an object where %s is declared", where, type);
      }
    }
  }

  private static void checkRecord(
      String where, JsonNode node, Class<?> record, List<String> actual) {
    assertThat(actual)
        .as("%s property order of %s", where, record.getSimpleName())
        .isEqualTo(componentNames(record));
    checkComponents(where, node, record);
  }

  private static void checkComponents(String where, JsonNode node, Class<?> record) {
    for (RecordComponent c : record.getRecordComponents()) {
      JsonNode child = node.get(c.getName());
      if (child != null) checkOrder(where + "." + c.getName(), child, c.getGenericType());
    }
  }

  private static List<String> componentNames(Class<?> record) {
    List<String> names = new ArrayList<>();
    for (RecordComponent c : record.getRecordComponents()) names.add(c.getName());
    return names;
  }

  private static List<String> names(JsonNode node) {
    return node.properties().stream().map(Map.Entry::getKey).collect(Collectors.toList());
  }

  private static Class<?> rawClass(Type type) {
    if (type instanceof Class<?> c) return c;
    if (type instanceof ParameterizedType p) return (Class<?>) p.getRawType();
    return Object.class;
  }

  private static Type elementType(Type type) {
    if (type instanceof ParameterizedType p) return p.getActualTypeArguments()[0];
    if (type instanceof Class<?> c && c.isArray()) return c.getComponentType();
    return Object.class;
  }

  private static JsonNode parse(Row row, String text) {
    try {
      return JSON.readTree(text);
    } catch (RuntimeException e) {
      throw new AssertionError(row + " is not JSON (" + e.getClass().getSimpleName() + ")");
    }
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Imports the CVs into the posting, confirms every NEEDS_REVIEW (E2E-03 step 3) and screens them to SCORED. */
  private List<Long> screened(long postingId, List<String> cvs) {
    List<Long> ids = new ArrayList<>();
    for (String cv :
        cvs) { // one request per file: an OCR file takes seconds (the client waits 30 s)
      ImportResponse imported = api.upload(postingId, Samples.cv(cv));
      assertThat(imported.status()).as(cv).isEqualTo(200);
      for (JsonNode item : imported.body().path("items")) {
        assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
        ids.add(item.path("applicationId").asLong());
      }
    }
    assertThat(ids).hasSameSizeAs(cvs);
    for (long id : ids) {
      JsonNode application = api.application(id);
      if (!"NEEDS_REVIEW".equals(application.path("status").asString())) continue;
      ObjectNode body = JSON.createObjectNode();
      body.put("kind", "CONFIRM");
      body.putArray("extraTermsToRedact");
      var keys = body.putArray("acknowledgedFindingKeys");
      for (JsonNode finding : application.path("piiFindings"))
        keys.add(finding.path("key").asString());
      assertThat(api.review(id, body.toString()).status()).as("CONFIRM of %d", id).isEqualTo(200);
    }
    JobRef ref = api.screen(postingId, ids.toArray(Long[]::new));
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, ref.jobId());
    for (int i = 0; i < ids.size(); i++)
      assertThat(api.application(ids.get(i)).path("status").asString())
          .as("status of %s (%d)", cvs.get(i), ids.get(i))
          .isEqualTo("SCORED");
    return ids;
  }

  private List<Row> rows(String table, String idColumn, String column, String where) {
    return jdbc.sql(
            "SELECT "
                + idColumn
                + ", "
                + column
                + " FROM "
                + table
                + " WHERE "
                + where
                + " ORDER BY "
                + idColumn)
        .query((rs, i) -> new Row(table, column, rs.getString(1), rs.getString(2)))
        .list();
  }

  /** {@code write(read(text)).equals(text)}; the failure names the cell only. */
  private static void same(Row row, String rewritten) {
    assertThat(rewritten.equals(row.text())).as("%s re-serializes byte-identically", row).isTrue();
  }

  private static String ids(List<Long> ids) {
    return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
  }
}
