package tr.edu.etu.singleton.ecsp.port;

/**
 * Pattern: Adapter (Target) - PAT-07; Decorator (Component) - PAT-08. The only LLM contract the domain knows.
 * (Also the AbstractProduct A of PAT-14 and the Oracle of PAT-20; documented in 4.18 and 4.26, not repeated in the tag, 3.4.)
 */
public interface LlmClient {
  /** Returns a response whose json() is the provider's answer text, or throws a port.LlmException subclass. Never null. */
  LlmResponse complete(LlmRequest request);
}
