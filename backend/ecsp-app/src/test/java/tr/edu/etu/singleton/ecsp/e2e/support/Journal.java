package tr.edu.etu.singleton.ecsp.e2e.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.HttpHeader;
import com.github.tomakehurst.wiremock.http.HttpHeaders;
import com.github.tomakehurst.wiremock.http.LoggedResponse;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.MissingNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * WireMock journal queries (18.3.7): the independent record of what left the application (SC-2). Not pattern code.
 */
public final class Journal {
  static final String MESSAGES_PATH = "/v1/messages";

  /** Token counts of one answer as the fake (or a stub) reported them in {@code usage}. */
  public record Usage(int input, int output, int cacheRead, int cacheWrite) {
    public static final Usage ZERO = new Usage(0, 0, 0, 0);
  }

  /**
   * One {@code POST /v1/messages} in arrival order (index from 0) with its detected prompt id and the answer's usage.
   * {@code cvTag} attributes the call to an application (18.3.4): a stage-3 call carries the {@code cv_tag} of its own
   * user turn; a call of stages 4-6 carries the tag of the latest stage-3 call before it (arrival order, one
   * application at a time); "" when there is none.
   */
  public record CapturedCall(
      int index,
      String promptId,
      JsonNode body,
      String userText,
      String model,
      Usage usage,
      int status,
      HttpHeaders headers,
      String cvTag) {
    public CapturedCall {
      Objects.requireNonNull(promptId);
      Objects.requireNonNull(body);
      Objects.requireNonNull(userText);
      Objects.requireNonNull(model);
      Objects.requireNonNull(usage);
      Objects.requireNonNull(headers);
      Objects.requireNonNull(cvTag);
    }

    /** True when the call is attributed to this cv tag, or its user turn contains the tag or marker (18.3.4). */
    public boolean belongsTo(String cvTagOrMarker) {
      return cvTag.equals(cvTagOrMarker) || userText.contains(cvTagOrMarker);
    }

    @Override
    public String toString() { // never the CV-derived user text
      return "CapturedCall[" + index + ", " + promptId + ", status " + status + ", " + usage + "]";
    }
  }

  private Journal() {}

  /** Every {@code POST /v1/messages} of the server's journal, oldest first. */
  public static List<CapturedCall> calls(WireMockServer server) {
    List<CapturedCall> calls = new ArrayList<>();
    String lastTag = "";
    for (ServeEvent e : arrivalOrder(server)) {
      LoggedRequest r = e.getRequest();
      if (!"POST".equals(r.getMethod().getName()) || !MESSAGES_PATH.equals(path(r.getUrl())))
        continue;
      JsonNode body = FakeClaudeTransformer.parse(r.getBodyAsString());
      if (body == null) body = MissingNode.getInstance();
      LoggedResponse response = e.getResponse();
      int status = response == null ? 0 : response.getStatus();
      String promptId = StageDetector.promptId(body).orElse("");
      String userText = ClaudeContract.userText(body);
      if (promptId.equals("skill-extraction")) lastTag = cvTag(userText);
      calls.add(
          new CapturedCall(
              calls.size(),
              promptId,
              body,
              userText,
              body.path("model").asString(""),
              status == 200 ? usage(response.getBodyAsString()) : Usage.ZERO,
              status,
              r.getHeaders(),
              lastTag));
    }
    return List.copyOf(calls);
  }

  /** Number of captured Messages API calls whose detected prompt id is {@code promptId}. */
  public static int count(WireMockServer server, String promptId) {
    return (int) calls(server).stream().filter(c -> c.promptId().equals(promptId)).count();
  }

  /** The whole journal as JSON for the failure artefacts, with the {@code x-api-key} header removed (SUP-3). */
  public static String redactedDump(WireMockServer server) {
    ArrayNode out = FakeClaudeTransformer.MAPPER.createArrayNode();
    for (ServeEvent e : arrivalOrder(server)) {
      LoggedRequest r = e.getRequest();
      ObjectNode n = out.addObject();
      n.put("method", r.getMethod().getName());
      n.put("url", r.getUrl());
      ObjectNode headers = n.putObject("headers");
      for (HttpHeader h : r.getHeaders().all())
        if (!h.keyEquals("x-api-key")) headers.put(h.key(), String.join(", ", h.values()));
      n.put("body", r.getBodyAsString());
      LoggedResponse response = e.getResponse();
      n.put("status", response == null ? 0 : response.getStatus());
      n.put("response", response == null ? "" : response.getBodyAsString());
    }
    return FakeClaudeTransformer.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(out);
  }

  private static List<ServeEvent> arrivalOrder(WireMockServer server) {
    List<ServeEvent> events = new ArrayList<>(server.getAllServeEvents()); // newest first
    java.util.Collections.reverse(events);
    return events;
  }

  /** The {@code cv_tag} variable of a stage-3 user turn, "" when it cannot be inverted. */
  private static String cvTag(String userText) {
    try {
      return TemplateInverter.variables("skill-extraction", userText).getOrDefault("cv_tag", "");
    } catch (IllegalStateException e) {
      return "";
    }
  }

  private static Usage usage(String responseBody) {
    JsonNode body = FakeClaudeTransformer.parse(responseBody);
    if (body == null) return Usage.ZERO;
    JsonNode u = body.path("usage");
    return new Usage(
        u.path("input_tokens").asInt(0),
        u.path("output_tokens").asInt(0),
        u.path("cache_read_input_tokens").asInt(0),
        u.path("cache_creation_input_tokens").asInt(0));
  }

  private static String path(String url) {
    int q = url.indexOf('?');
    return q < 0 ? url : url.substring(0, q);
  }
}
