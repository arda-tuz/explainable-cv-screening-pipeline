package tr.edu.etu.singleton.ecsp.pipeline;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;

/** Pattern: Audited Step (evidence of a step) - PAT-09. Evidence only: LLM call metadata and small non-PII facts; never profile state. */
public record StageOutput(List<LlmCallMetadata> llmCalls, Map<String, String> facts) {

  public StageOutput {
    llmCalls = Invariants.listCopy(llmCalls, 64, "StageOutput.llmCalls");
    facts = Invariants.sortedMapCopy(facts, "StageOutput.facts"); // R-DM-6: deterministic order
  }

  public static StageOutput none() {
    return new StageOutput(List.of(), Map.of());
  }

  public static StageOutput withLlm(LlmCallMetadata... calls) {
    return new StageOutput(Arrays.asList(calls), Map.of());
  }

  public static StageOutput facts(Map<String, String> facts) {
    return new StageOutput(List.of(), facts);
  }

  @Override
  public String toString() {
    return "StageOutput[calls=" + llmCalls.size() + ", facts=" + facts.keySet() + "]";
  }
}
