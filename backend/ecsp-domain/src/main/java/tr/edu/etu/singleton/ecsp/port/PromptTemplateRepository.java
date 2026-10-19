package tr.edu.etu.singleton.ecsp.port;

/** Port (owned by the domain): the versioned prompt files. Implemented by infrastructure.llm.FilePromptTemplateRepository. */
public interface PromptTemplateRepository {
  /**
   * @throws IllegalStateException {@code "ERR-PROMPT-NOT-FOUND prompt <id> v<N> not found"}, "ERR-PROMPT-INVALID ..." (11.3.1)
   *         or "ERR-PROMPT-LOCK ..." (11.3.4); all three stop the application at startup (EcspAssembly step 5).
   */
  PromptTemplate find(String promptId, int version);
}
