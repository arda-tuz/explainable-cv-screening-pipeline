package tr.edu.etu.singleton.ecsp.testkit;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmTruncatedException;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptTemplate;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;
import tr.edu.etu.singleton.ecsp.port.StructuredOutputParser;

/**
 * Hand-written fake of the gateway chain (PD-1): answers each request with the next scripted step
 * and records every request it received. The answer text is the parsed value itself ({@link
 * #PARSER} maps the JSON text to a String).
 */
public final class ScriptedLlmClient implements LlmClient {

  /** Parser fake: the answer text is the value (type String). */
  public static final StructuredOutputParser PARSER =
      new StructuredOutputParser() {
        @Override
        public <T> T parse(String json, Class<T> type) {
          return type.cast(json);
        }
      };

  private final Deque<Supplier<LlmResponse>> steps = new ArrayDeque<>();
  private final List<LlmRequest> requests = new ArrayList<>();
  private LlmRequest current;

  /** The next call returns `answer`. */
  public ScriptedLlmClient answers(String answer) {
    steps.add(() -> new LlmResponse(answer, paid(current, answer)));
    return this;
  }

  /** The next call ends with stop_reason max_tokens (the gateway's LlmTruncatedException). */
  public ScriptedLlmClient truncates() {
    steps.add(
        () -> {
          throw new LlmTruncatedException(List.of(paid(current, null)));
        });
    return this;
  }

  /** The next call throws `failure` (refusal, unavailable, PII block, ...). */
  public ScriptedLlmClient fails(RuntimeException failure) {
    steps.add(
        () -> {
          throw failure;
        });
    return this;
  }

  @Override
  public LlmResponse complete(LlmRequest request) {
    requests.add(request);
    current = request;
    Supplier<LlmResponse> step = steps.poll();
    if (step == null) throw new IllegalStateException("no scripted answer left");
    return step.get();
  }

  public List<LlmRequest> requests() {
    return List.copyOf(requests);
  }

  /** Request ids relative to the first one: "", "-t1", "-c1", "-c1-t1". */
  public List<String> suffixes() {
    String id = requests.get(0).requestId();
    return requests.stream().map(r -> r.requestId().substring(id.length())).toList();
  }

  /** The metadata the gateway records for one paid call of `request` (responseJson null when truncated). */
  public static LlmCallMetadata paid(LlmRequest request, String responseJson) {
    return new LlmCallMetadata(
        "fake",
        request.model().model(),
        request.promptId(),
        request.promptVersion(),
        request.inputHash(),
        responseJson,
        100,
        20,
        0,
        0,
        new BigDecimal("0.0002"),
        false,
        1,
        5L,
        null);
  }

  /** A stage-3 question with one Java-derived variable, built the way LlmRequestFactory builds it. */
  public static LlmRequest question(ApplicationId app, int maxTokens) {
    PromptTemplate template =
        new PromptTemplate(
            "skill-extraction",
            1,
            Stage.SKILL_EXTRACTION,
            "skill-extraction.v1",
            "test question",
            "Extract the skills.",
            "Task: {{task}}",
            Set.of("task"),
            Set.of());
    return LlmRequest.of(
        app,
        Stage.SKILL_EXTRACTION,
        template,
        new PromptRenderer()
            .render(
                template,
                List.of(
                    new PromptVariable.Trusted(
                        "task", "list the skills", PromptVariable.TrustedOrigin.JAVA_DERIVED))),
        new ModelSelection("fake", "claude-haiku-5-5", "high", maxTokens));
  }
}
