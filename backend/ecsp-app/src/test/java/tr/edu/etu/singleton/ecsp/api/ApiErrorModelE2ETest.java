package tr.edu.etu.singleton.ecsp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * Section 15 error model over real HTTP (15.12 AC-15-02..05, 09, 12; 18.5.7 E2E-77): every answer under {@code /api/**}
 * that is not 2xx is a problem document with the eight members of 15.3.1 and the {@code ErrorTexts} sentence of its
 * code. Rows E4, E5, E8, E20, E22 and E23 of 15.3.2 cannot be provoked through HTTP in the {@code test} profile
 * (E4: {@code ConcurrentReviewTest}; E8: {@code UC04_ExplainCandidateScoreTest} and {@code LlmCircuitBreakerTest}).
 */
class ApiErrorModelE2ETest extends E2ETestBase {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final Set<String> MEMBERS =
      Set.of(
          "type", "title", "status", "detail", "instance", "errorCode", "fieldErrors", "requestId");
  private static final Map<Integer, String> REASONS =
      Map.of(
          400, "Bad Request",
          401, "Unauthorized",
          404, "Not Found",
          405, "Method Not Allowed",
          406, "Not Acceptable",
          409, "Conflict",
          413, "Content Too Large",
          415, "Unsupported Media Type",
          422, "Unprocessable Content",
          500, "Internal Server Error");
  private static final String WEIGHTED =
      "{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":{\"type\":\"WEIGHTED\","
          + "\"requiredWeightPct\":%d,\"preferredWeightPct\":%d,\"experienceWeightPct\":%d}}";

  @Autowired ErrorTexts texts;
  @Autowired LogCapture logs;

  @TempDir Path tmp;

  /** One provokable row of 15.3.2: the request, the answer and the sentence its code must carry. */
  record Row(
      String name,
      Function<ApiErrorModelE2ETest, APIResponse> request,
      int status,
      String errorCode,
      String detailCode, // the ErrorTexts code of detail (ERR-INTERNAL for the E21 rows)
      Map<String, String> args,
      List<String> fieldErrors) { // "field:code", in order
    @Override
    public String toString() {
      return name;
    }
  }

  private static Row row(
      String name,
      Function<ApiErrorModelE2ETest, APIResponse> request,
      int status,
      String code,
      String... fieldErrors) {
    return new Row(name, request, status, code, code, Map.of(), List.of(fieldErrors));
  }

  static Stream<Arguments> everyProvokableRow() {
    String longText = "x".repeat(301);
    return Stream.of(
            row(
                "401 no token",
                t -> t.send("GET", "/api/strategies", null, null, false),
                401,
                "ERR-AUTH-REQUIRED"),
            row(
                "401 wrong token",
                t ->
                    t.page
                        .request()
                        .get(
                            "/api/strategies",
                            RequestOptions.create().setHeader("Authorization", "Bearer nope")),
                401,
                "ERR-AUTH-REQUIRED"),
            row(
                "E1 posting",
                t -> t.send("GET", "/api/postings/999999", null, null, true),
                404,
                "ERR-POSTING-NOT-FOUND"),
            row(
                "E1 application",
                t -> t.send("GET", "/api/applications/999999", null, null, true),
                404,
                "ERR-APPLICATION-NOT-FOUND"),
            row(
                "E1 job",
                t -> t.send("GET", "/api/jobs/" + UUID.randomUUID(), null, null, true),
                404,
                "ERR-JOB-NOT-FOUND"),
            row("E2 second CONFIRM", ApiErrorModelE2ETest::confirmTwice, 409, "ERR-INVALID-STATE"),
            row(
                "E3 nothing to queue",
                t ->
                    t.send(
                        "POST",
                        t.screenings(t.newPosting("P01")),
                        "{\"applicationIds\":[]}",
                        "application/json",
                        true),
                409,
                "ERR-NOTHING-TO-QUEUE"),
            row(
                "E3 not screenable",
                ApiErrorModelE2ETest::screenNeedsReview,
                409,
                "ERR-NOT-SCREENABLE"),
            row(
                "E6 no required requirement",
                t ->
                    t.send(
                        "POST",
                        "/api/postings",
                        "{\"title\":\"t\",\"description\":\"d\",\"minYearsExperience\":0,"
                            + "\"requirements\":[{\"id\":null,\"text\":\"Some skill\","
                            + "\"kind\":\"PREFERRED\"}]}",
                        "application/json",
                        true),
                422,
                "ERR-POSTING-NO-REQUIRED",
                "requirements:ERR-POSTING-NO-REQUIRED"),
            row(
                "E9 bean validation",
                t ->
                    t.send(
                        "POST",
                        "/api/postings",
                        "{\"title\":\"\",\"description\":\"d\",\"minYearsExperience\":1,"
                            + "\"requirements\":[{\"id\":null,\"text\":\""
                            + longText
                            + "\",\"kind\":\"REQUIRED\"}]}",
                        "application/json",
                        true),
                422,
                "ERR-VALIDATION",
                "requirements[0].text:ERR-FIELD-TOO-LONG",
                "title:ERR-FIELD-REQUIRED"),
            row(
                "E10 malformed JSON",
                t -> t.send("POST", "/api/postings", "{\"title\":", "application/json", true),
                400,
                "ERR-MALFORMED-REQUEST"),
            new Row(
                "E11 invalid parameter",
                t -> t.send("GET", "/api/postings/abc", null, null, true),
                400,
                "ERR-INVALID-PARAMETER",
                "ERR-INVALID-PARAMETER",
                Map.of("field", "postingId"),
                List.of("postingId:ERR-INVALID-PARAMETER")),
            row(
                "E12/E13 no file part",
                t -> t.upload(t.newPosting("P01"), FormData.create().append("note", "x")),
                400,
                "ERR-UPLOAD-NO-FILES"),
            row(
                "E14 part above the container limit",
                t -> {
                  try {
                    return t.upload(
                        t.newPosting("P01"),
                        FormData.create()
                            .append(
                                "files",
                                new FilePayload(
                                    "file-1.pdf",
                                    "application/pdf",
                                    Files.readAllBytes(Samples.requestTooLarge(t.tmp)))));
                  } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                  }
                },
                413,
                "ERR-UPLOAD-REQUEST-TOO-LARGE"),
            row(
                "E15 multipart without boundary",
                t ->
                    t.send(
                        "POST",
                        "/api/postings/" + t.newPosting("P01") + "/applications",
                        "this is not a multipart body",
                        "multipart/form-data",
                        true),
                400,
                "ERR-UPLOAD-MALFORMED"),
            row(
                "E16 method not allowed",
                t -> t.send("DELETE", "/api/postings", null, null, true),
                405,
                "ERR-METHOD-NOT-ALLOWED"),
            row(
                "E17 unsupported media type",
                t -> t.send("POST", "/api/postings", "title=x", "text/plain", true),
                415,
                "ERR-UNSUPPORTED-MEDIA-TYPE"),
            row(
                "E18 not acceptable",
                t ->
                    t.page
                        .request()
                        .get(
                            "/api/postings",
                            RequestOptions.create()
                                .setHeader("Authorization", "Bearer " + TOKEN)
                                .setHeader("Accept", "application/xml")),
                406,
                "ERR-NOT-ACCEPTABLE"),
            row(
                "E19 unknown API path",
                t -> t.send("GET", "/api/nope", null, null, true),
                404,
                "ERR-NOT-FOUND"),
            new Row(
                "E21 vanished profile",
                ApiErrorModelE2ETest::whatIfWithoutProfile,
                500,
                "ERR-PROFILE-MISSING",
                "ERR-INTERNAL",
                Map.of(),
                List.of()))
        .map(Arguments::of);
  }

  // ---- AC-15-02, AC-15-09 --------------------------------------------------------------------

  @ParameterizedTest(name = "{0}")
  @MethodSource("everyProvokableRow")
  void everyErrorIsAProblemDocument(Row row) {
    APIResponse response = row.request().apply(this);
    String body = response.text();
    assertThat(response.status()).as(body).isEqualTo(row.status());
    assertThat(response.headers().get("content-type"))
        .as("Content-Type of %s", body)
        .startsWith("application/problem+json");
    String requestId = response.headers().get("x-request-id");
    assertThat(requestId).as("X-Request-Id").isNotBlank();

    JsonNode problem = parse(body);
    List<String> members = new ArrayList<>();
    problem.propertyNames().forEach(members::add);
    assertThat(members).as(body).containsExactlyInAnyOrderElementsOf(MEMBERS);
    assertThat(problem.path("type").asString()).isEqualTo("about:blank");
    assertThat(problem.path("title").asString()).isEqualTo(REASONS.get(row.status()));
    assertThat(problem.path("status").asInt()).isEqualTo(row.status());
    assertThat(problem.path("instance").asString()).isEqualTo(URI.create(response.url()).getPath());
    assertThat(problem.path("errorCode").asString()).isEqualTo(row.errorCode());
    assertThat(problem.path("requestId").asString()).isEqualTo(requestId);
    assertThat(problem.path("detail").asString())
        .as("detail is the ErrorTexts sentence of %s", row.detailCode())
        .isEqualTo(texts.message(row.detailCode(), row.args()));
    assertThat(fieldErrors(problem)).isEqualTo(row.fieldErrors());
    if (row.status() == 401) {
      assertThat(response.headers().get("www-authenticate")).startsWith("Bearer");
    }
    if (row.status() == 405) assertThat(response.headers().get("allow")).isNotBlank();
  }

  // ---- AC-15-03 ------------------------------------------------------------------------------

  @Test
  void strategyViolations() {
    long postingId = newPosting("P01");
    JsonNode before = posting(postingId).path("strategyConfig");

    APIResponse sum = putStrategy(postingId, WEIGHTED.formatted(70, 25, 15));
    JsonNode problem = problem(sum, 422, "ERR-WEIGHT-SUM");
    assertThat(fieldErrors(problem)).containsExactly("strategyConfig.parameters:ERR-WEIGHT-SUM");
    assertThat(posting(postingId).path("strategyConfig"))
        .as("stored strategy unchanged")
        .isEqualTo(before);

    APIResponse range = putStrategy(postingId, WEIGHTED.formatted(101, 0, 0));
    problem = problem(range, 422, "ERR-VALIDATION");
    assertThat(fieldErrors(problem))
        .containsExactly("strategyConfig.parameters.requiredWeightPct:ERR-FIELD-OUT-OF-RANGE");
    assertThat(posting(postingId).path("strategyConfig")).isEqualTo(before);

    APIResponse unknown =
        putStrategy(
            postingId,
            "{\"strategyName\":\"FOO\",\"parameters\":{\"type\":\"WEIGHTED\","
                + "\"requiredWeightPct\":60,\"preferredWeightPct\":30,\"experienceWeightPct\":10}}");
    problem = problem(unknown, 422, "ERR-UNKNOWN-STRATEGY");
    assertThat(fieldErrors(problem))
        .containsExactly("strategyConfig.strategyName:ERR-UNKNOWN-STRATEGY");
    List<String> names = new ArrayList<>();
    for (JsonNode s : parse(send("GET", "/api/strategies", null, null, true).text()))
      names.add(s.path("name").asString());
    assertThat(names).hasSize(3);
    for (String name : names) assertThat(problem.path("detail").asString()).contains(name);
    assertThat(problem.path("detail").asString())
        .isEqualTo(
            texts.message("ERR-UNKNOWN-STRATEGY", Map.of("validNames", String.join(", ", names))));
    assertThat(problem.toString()).as("the requested name is never echoed").doesNotContain("FOO");
    assertThat(posting(postingId).path("strategyConfig")).isEqualTo(before);
  }

  // ---- AC-15-04 ------------------------------------------------------------------------------

  @Test
  void identifiers() {
    for (String[] c :
        new String[][] {
          {"/api/postings/0", "postingId"},
          {"/api/postings/abc", "postingId"},
          {"/api/applications/APP-000042", "applicationId"},
          {"/api/jobs/" + UUID.randomUUID().toString().toUpperCase(), "jobId"}
        }) {
      JsonNode problem = problem(send("GET", c[0], null, null, true), 400, "ERR-INVALID-PARAMETER");
      assertThat(fieldErrors(problem)).as(c[0]).containsExactly(c[1] + ":ERR-INVALID-PARAMETER");
    }
    problem(send("GET", "/api/postings/999999", null, null, true), 404, "ERR-POSTING-NOT-FOUND");
    problem(send("GET", "/api/nope", null, null, true), 404, "ERR-NOT-FOUND");
    problem(send("GET", "/api/nope", null, null, false), 401, "ERR-AUTH-REQUIRED");
  }

  // ---- AC-15-05 ------------------------------------------------------------------------------

  @Test
  void strictJsonDoesNotEchoInput() {
    String canary = "ECSP-CANARY-" + UUID.randomUUID();
    long postingId = newPosting("P01");
    logs.clear();
    List<APIResponse> answers = new ArrayList<>();
    // unknown property, name and value both carry the canary
    answers.add(
        send(
            "POST",
            "/api/postings",
            "{\"title\":\"t\",\"description\":\"d\",\"minYearsExperience\":0,\""
                + canary
                + "\":\""
                + canary
                + "\",\"requirements\":[]}",
            "application/json",
            true));
    // a weight as a string, then 1e2 for an integer, then an unknown enum name
    answers.add(
        putStrategy(
            postingId,
            "{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":{\"type\":\"WEIGHTED\","
                + "\"requiredWeightPct\":\"60\",\"preferredWeightPct\":30,\"experienceWeightPct\":10,"
                + "\"note\":\""
                + canary
                + "\"}}"));
    answers.add(
        putStrategy(
            postingId,
            "{\"strategyName\":\"WEIGHTED_SKILL_MATCH\",\"parameters\":{\"type\":\"WEIGHTED\","
                + "\"requiredWeightPct\":1e2,\"preferredWeightPct\":0,\"experienceWeightPct\":0}}"));
    answers.add(
        send(
            "POST",
            "/api/postings",
            "{\"title\":\"t\",\"description\":\"d\",\"minYearsExperience\":0,\"requirements\":"
                + "[{\"id\":null,\"text\":\""
                + canary
                + "\",\"kind\":\""
                + canary
                + "\"}]}",
            "application/json",
            true));
    for (APIResponse r : answers) {
      JsonNode problem = problem(r, 400, "ERR-MALFORMED-REQUEST");
      assertThat(fieldErrors(problem)).isEmpty();
      assertThat(r.text()).as("response must not echo the input").doesNotContain(canary);
    }
    assertThat(logs.rawLines().filter(l -> l.contains(canary)))
        .as("no log line carries the rejected input")
        .isEmpty();
  }

  // ---- AC-15-12 ------------------------------------------------------------------------------

  @Test
  void review() {
    long postingId = newPosting("P01");
    long id = importNeedsReview(postingId);
    JsonNode stored = api.application(id);
    logs.clear();
    List<String> terms = new ArrayList<>();
    List<String> bodies = new ArrayList<>();

    // 21 distinct valid terms: exactly one field error, at the 21st
    List<String> many = new ArrayList<>();
    for (char c = 'A'; c <= 'U'; c++) many.add("Quillfeather " + c);
    terms.addAll(many);
    APIResponse tooMany = review(id, "CONFIRM", many, List.of());
    JsonNode problem = problem(tooMany, 422, "ERR-REVIEW-TERM-INVALID");
    bodies.add(tooMany.text());
    assertThat(fieldErrors(problem))
        .containsExactly("extraTermsToRedact[20]:ERR-REVIEW-TERM-INVALID");

    // near-duplicate: the second spelling repeats the first
    List<String> pair = List.of("Zoë Wright", "zoe  wright");
    terms.addAll(pair);
    APIResponse duplicate = review(id, "CONFIRM", pair, List.of());
    problem = problem(duplicate, 422, "ERR-REVIEW-TERM-INVALID");
    bodies.add(duplicate.text());
    assertThat(fieldErrors(problem))
        .containsExactly("extraTermsToRedact[1]:ERR-REVIEW-TERM-INVALID");

    // a well formed key that is not an open finding
    String key = "email:" + "0".repeat(64);
    APIResponse unknownKey = review(id, "CONFIRM", List.of(), List.of(key));
    problem = problem(unknownKey, 422, "ERR-REVIEW-FINDING-UNKNOWN");
    bodies.add(unknownKey.text());
    assertThat(fieldErrors(problem))
        .containsExactly("acknowledgedFindingKeys[0]:ERR-REVIEW-FINDING-UNKNOWN");

    // REJECT carries no terms
    terms.add("Quillfeather R");
    APIResponse rejectWithTerm = review(id, "REJECT", List.of("Quillfeather R"), List.of());
    problem = problem(rejectWithTerm, 422, "ERR-REVIEW-TERM-INVALID");
    bodies.add(rejectWithTerm.text());
    assertThat(fieldErrors(problem)).containsExactly("extraTermsToRedact:ERR-REVIEW-TERM-INVALID");

    assertThat(api.application(id))
        .as("every refusal left the stored CV unchanged")
        .isEqualTo(stored);
    for (String body : bodies)
      for (String term : terms)
        assertThat(body.toLowerCase())
            .as("terms are never returned")
            .doesNotContain(term.toLowerCase());
    for (String term : terms)
      assertThat(logs.rawLines().filter(l -> l.toLowerCase().contains(term.toLowerCase())))
          .as("term %s in no log line", term)
          .isEmpty();

    // CONFIRM twice: the second one finds the application no longer in NEEDS_REVIEW
    APIResponse first = review(id, "CONFIRM", List.of(), List.of());
    assertThat(first.status()).as(first.text()).isEqualTo(200);
    problem(review(id, "CONFIRM", List.of(), List.of()), 409, "ERR-INVALID-STATE");
  }

  // ---- row requests --------------------------------------------------------------------------

  private APIResponse confirmTwice() {
    long id = importNeedsReview(newPosting("P01"));
    APIResponse first = review(id, "CONFIRM", List.of(), List.of());
    assertThat(first.status()).as(first.text()).isEqualTo(200);
    return review(id, "CONFIRM", List.of(), List.of());
  }

  private APIResponse screenNeedsReview() {
    long postingId = newPosting("P01");
    long id = importNeedsReview(postingId);
    return send(
        "POST",
        screenings(postingId),
        "{\"applicationIds\":[" + id + "]}",
        "application/json",
        true);
  }

  private APIResponse whatIfWithoutProfile() {
    long postingId = newPosting("P01");
    ImportResponse imported = api.upload(postingId, Samples.cv("CV01"));
    assertThat(imported.status()).isEqualTo(200);
    long id = imported.body().path("items").get(0).path("applicationId").asLong();
    JobRef job = api.screen(postingId, id);
    assertThat(job.status()).as(job.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, job.jobId());
    db.deleteCandidateProfile(id);
    return send(
        "POST",
        "/api/applications/" + id + "/what-if",
        "{\"strategyConfig\":" + WEIGHTED.formatted(60, 30, 10) + "}",
        "application/json",
        true);
  }

  // ---- helpers -------------------------------------------------------------------------------

  private long importNeedsReview(long postingId) {
    ImportResponse imported = api.upload(postingId, Samples.gate("gate-lowdpi-7pt.pdf"));
    assertThat(imported.status()).as(imported.body().toString()).isEqualTo(200);
    long id = imported.body().path("items").get(0).path("applicationId").asLong();
    assertThat(api.application(id).path("status").asString()).isEqualTo("NEEDS_REVIEW");
    return id;
  }

  private APIResponse review(long id, String kind, List<String> terms, List<String> keys) {
    StringBuilder body = new StringBuilder("{\"kind\":\"" + kind + "\"");
    if (!terms.isEmpty()) body.append(",\"extraTermsToRedact\":").append(array(terms));
    if (!keys.isEmpty()) body.append(",\"acknowledgedFindingKeys\":").append(array(keys));
    return send(
        "POST",
        "/api/applications/" + id + "/review",
        body.append('}').toString(),
        "application/json",
        true);
  }

  private static String array(List<String> values) {
    return MAPPER.valueToTree(values).toString();
  }

  private APIResponse putStrategy(long postingId, String json) {
    return send("PUT", "/api/postings/" + postingId + "/strategy", json, "application/json", true);
  }

  private JsonNode posting(long id) {
    return parse(send("GET", "/api/postings/" + id, null, null, true).text());
  }

  private String screenings(long postingId) {
    return "/api/postings/" + postingId + "/screenings";
  }

  private APIResponse upload(long postingId, FormData form) {
    return page.request()
        .post(
            "/api/postings/" + postingId + "/applications",
            RequestOptions.create()
                .setHeader("Authorization", "Bearer " + TOKEN)
                .setMultipart(form));
  }

  /** One request with the bearer token when {@code token} is set; {@code body} is sent verbatim. */
  private APIResponse send(
      String method, String path, String body, String contentType, boolean token) {
    RequestOptions options = RequestOptions.create().setMethod(method);
    if (token) options.setHeader("Authorization", "Bearer " + TOKEN);
    if (contentType != null) options.setHeader("Content-Type", contentType);
    if (body != null) options.setData(body);
    return page.request().fetch(path, options);
  }

  /** Asserts the status, the problem media type and the top-level code; returns the document. */
  private JsonNode problem(APIResponse r, int status, String errorCode) {
    assertThat(r.status()).as(r.url() + ": " + r.text()).isEqualTo(status);
    assertThat(r.headers().get("content-type")).startsWith("application/problem+json");
    JsonNode problem = parse(r.text());
    assertThat(problem.path("errorCode").asString()).as(r.text()).isEqualTo(errorCode);
    assertThat(problem.path("requestId").asString()).isEqualTo(r.headers().get("x-request-id"));
    return problem;
  }

  private static List<String> fieldErrors(JsonNode problem) {
    List<String> out = new ArrayList<>();
    for (JsonNode f : problem.path("fieldErrors"))
      out.add(f.path("field").asString() + ":" + f.path("errorCode").asString());
    return out;
  }

  private static JsonNode parse(String text) {
    return MAPPER.readTree(text);
  }
}
