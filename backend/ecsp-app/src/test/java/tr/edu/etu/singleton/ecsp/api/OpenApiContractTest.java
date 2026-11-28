package tr.edu.etu.singleton.ecsp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.RequestOptions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;

/**
 * API contract drift check (16.4.1, AC-15-01): the live {@code /v3/api-docs} (without {@code servers}) is written to
 * {@code frontend/openapi/openapi.json} with {@code -Decsp.openapi.write=true} (C12) and compared with it otherwise.
 */
class OpenApiContractTest extends E2ETestBase {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** Relative to the {@code ecsp-app} module, where Surefire runs. */
  private static final Path COMMITTED = Path.of("../../frontend/openapi/openapi.json");

  private static final String DRIFT =
      "OpenAPI drift: run ./mvnw -pl ecsp-app -am test -Dtest=OpenApiContractTest"
          + " -Decsp.openapi.write=true -Dsurefire.failIfNoSpecifiedTests=false and commit"
          + " frontend/openapi/openapi.json";

  /** The 19 operations of 15.5.0. */
  private static final List<String> OPERATION_IDS =
      List.of(
          "listPostings",
          "createPosting",
          "getPosting",
          "updatePosting",
          "importApplications",
          "listApplications",
          "getApplication",
          "reviewApplication",
          "startScreening",
          "getJob",
          "startRescoring",
          "listStrategies",
          "setStrategy",
          "getRanking",
          "getExplanation",
          "runWhatIf",
          "exportRankingMarkdown",
          "exportExplanationMarkdown",
          "getSystemInfo");

  /** Schemas of 15.4.4 that carry the wire contract (the names the Orval client is generated from). */
  private static final List<String> SCHEMAS =
      List.of(
          "CreatePostingCommand",
          "UpdatePostingCommand",
          "RequirementDraft",
          "StrategyConfig",
          "StrategyParameters",
          "WeightedParameters",
          "RubricParameters",
          "RubricCriterion",
          "ReviewDecision",
          "ScreeningRequest",
          "WhatIfRequest",
          "Requirement",
          "PostingSummary",
          "PostingView",
          "StrategyDescriptor",
          "ImportResult",
          "ImportItem",
          "ApplicationSummary",
          "ApplicationView",
          "PiiFinding",
          "RedactionSpan",
          "DetectorProvenance",
          "FailureView",
          "JobView",
          "JobCurrentItem",
          "JobItemFailure",
          "RankingView",
          "RankingRow",
          "RankingCounts",
          "ExplanationReport",
          "RunSummary",
          "StageExplanation",
          "StageRecord",
          "LlmCallMetadata",
          "SnapshotView",
          "RedactedSummary",
          "StageChange",
          "Score",
          "CriterionContribution",
          "Justification",
          "EvidenceView",
          "Skill",
          "ExperienceEntry",
          "EducationEntry",
          "ProjectEntry",
          "ProjectHighlight",
          "RequirementVerdictView",
          "ExplanationGap",
          "LlmTotals",
          "WhatIfComparison",
          "WhatIfSide",
          "ComparisonRow",
          "SystemInfoView",
          "ProblemDetail",
          "FieldError");

  // ---- 16.4.1 / AC-15-01 ---------------------------------------------------------------------

  @Test
  @Disabled(
      "#73: GET /api/postings/{id}/export (exportRankingMarkdown) is not implemented (BE4-F17) and"
          + " the served /v3/api-docs differs structurally from frontend/openapi/openapi.json"
          + " (inlined enums, allOf subtypes, fewer required members; AR1-APILEAF/MU1-CONTRACT)")
  void contractMatchesTheCommittedFile() throws IOException {
    APIResponse response =
        page.request()
            .get(
                "/v3/api-docs",
                RequestOptions.create()
                    .setTimeout(
                        120_000) // springdoc builds the document on the first request (about 15 s)
                    .setHeader("Authorization", "Bearer " + TOKEN));
    assertThat(response.status()).as(response.text()).isEqualTo(200);
    ObjectNode live = (ObjectNode) MAPPER.readTree(response.text());
    live.remove("servers"); // O-9: relative /api/... URLs in the generated client
    String rendered = render(live);

    if (Boolean.getBoolean("ecsp.openapi.write")) {
      Files.writeString(COMMITTED, rendered, StandardCharsets.UTF_8);
    } else {
      assertThat(COMMITTED).as(DRIFT).exists();
      assertThat(Files.readString(COMMITTED, StandardCharsets.UTF_8)).as(DRIFT).isEqualTo(rendered);
    }

    // AC-15-01: what the served document must contain
    assertThat(live.path("openapi").asString()).startsWith("3.1");
    assertThat(operationIds(live)).containsExactlyInAnyOrderElementsOf(OPERATION_IDS);
    TreeSet<String> schemas = new TreeSet<>();
    live.path("components").path("schemas").propertyNames().forEach(schemas::add);
    assertThat(schemas).containsAll(SCHEMAS);
    JsonNode parameters = live.path("components").path("schemas").path("StrategyParameters");
    assertThat(parameters.path("oneOf")).isNotEmpty();
    assertThat(parameters.path("discriminator").path("propertyName").asString()).isEqualTo("type");
    JsonNode change = live.path("components").path("schemas").path("StageChange");
    assertThat(change.path("oneOf")).isNotEmpty();
    assertThat(change.path("discriminator").path("propertyName").asString()).isEqualTo("kind");
    assertThat(
            live.path("components")
                .path("securitySchemes")
                .path("bearerAuth")
                .path("scheme")
                .asString())
        .isEqualToIgnoringCase("bearer");
    live.path("paths")
        .properties()
        .forEach(
            path ->
                path.getValue()
                    .properties()
                    .forEach(
                        op -> {
                          JsonNode responses = op.getValue().path("responses");
                          for (String status : List.of("400", "401", "500"))
                            assertThat(
                                    responses
                                        .path(status)
                                        .path("content")
                                        .path("application/problem+json")
                                        .path("schema")
                                        .toString())
                                .as(op.getKey() + " " + path.getKey() + " " + status)
                                .contains("ProblemDetail");
                        }));
  }

  // ---- helpers ------------------------------------------------------------------------------

  private static List<String> operationIds(JsonNode document) {
    List<String> ids = new ArrayList<>();
    document
        .path("paths")
        .properties()
        .forEach(
            path ->
                path.getValue()
                    .properties()
                    .forEach(op -> ids.add(op.getValue().path("operationId").asString())));
    return ids;
  }

  /** 2-space indent, map keys sorted, {@code "key": value}, trailing newline (16.4.1). */
  static String render(JsonNode node) {
    StringBuilder out = new StringBuilder();
    write(node, 0, out);
    return out.append('\n').toString();
  }

  private static void write(JsonNode node, int depth, StringBuilder out) {
    if (node.isObject()) {
      Map<String, JsonNode> sorted = new TreeMap<>();
      node.properties().forEach(e -> sorted.put(e.getKey(), e.getValue()));
      if (sorted.isEmpty()) {
        out.append("{}");
        return;
      }
      out.append("{\n");
      Iterator<Map.Entry<String, JsonNode>> it = sorted.entrySet().iterator();
      while (it.hasNext()) {
        Map.Entry<String, JsonNode> e = it.next();
        indent(depth + 1, out);
        out.append(MAPPER.writeValueAsString(e.getKey())).append(": ");
        write(e.getValue(), depth + 1, out);
        out.append(it.hasNext() ? ",\n" : "\n");
      }
      indent(depth, out);
      out.append('}');
    } else if (node.isArray()) {
      if (node.isEmpty()) {
        out.append("[]");
        return;
      }
      out.append("[\n");
      for (int i = 0; i < node.size(); i++) {
        indent(depth + 1, out);
        write(node.get(i), depth + 1, out);
        out.append(i + 1 < node.size() ? ",\n" : "\n");
      }
      indent(depth, out);
      out.append(']');
    } else {
      out.append(MAPPER.writeValueAsString(node));
    }
  }

  private static void indent(int depth, StringBuilder out) {
    out.append("  ".repeat(depth));
  }
}
