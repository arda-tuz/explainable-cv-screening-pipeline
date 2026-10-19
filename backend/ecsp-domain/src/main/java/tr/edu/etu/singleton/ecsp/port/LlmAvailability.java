package tr.edu.etu.singleton.ecsp.port;

/** UC-04 7a signal. ALWAYS is used when the breaker is disabled (ecsp.llm.circuit.enabled=false) or cut. */
@FunctionalInterface
public interface LlmAvailability {
  LlmAvailability ALWAYS = () -> true;

  boolean llmAvailable();
}
