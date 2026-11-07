package tr.edu.etu.singleton.ecsp.oracle;

/**
 * Pattern: Verified Oracle (Verifier) - PAT-20; Factory Method (Product) - PAT-13.
 * Contract: pure (no I/O, no clock, no randomness), never throws on LLM content (every defect becomes a repair or a
 * violation), built per run with the evidence it checks against, deterministic (same input -> same verdict, same order).
 */
@FunctionalInterface
public interface OutputVerifier<T> {
  Verification<T> verify(T candidate);
}
