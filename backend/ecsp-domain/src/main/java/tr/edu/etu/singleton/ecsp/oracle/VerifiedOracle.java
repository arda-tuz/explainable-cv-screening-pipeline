package tr.edu.etu.singleton.ecsp.oracle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.port.CorrectionText;
import tr.edu.etu.singleton.ecsp.port.LlmClient;
import tr.edu.etu.singleton.ecsp.port.LlmException;
import tr.edu.etu.singleton.ecsp.port.LlmInvalidOutputException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.LlmResponse;
import tr.edu.etu.singleton.ecsp.port.LlmSchemaViolationException;
import tr.edu.etu.singleton.ecsp.port.LlmTruncatedException;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.StructuredOutputParser;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/**
 * Pattern: Verified Oracle (Coordinator) - PAT-20. Stateless and thread-safe: one instance per assembly.
 *
 * <p>Teaching points (4.26): the oracle judges and the Arbiter computes, the model never produces a
 * total, a year count or a rank. A defect is repaired or rejected, a rejection is a value ({@code
 * Verification.Rejected}) and earns exactly one correction, rendered by {@code CorrectionText} from
 * rule codes, paths and known ids only and sent through the whole gateway chain again. Truncation is
 * not a correction: one doubled retry per asked question, so the worst case is four calls. Every
 * paid attempt is evidence and survives any exit through {@code withPriorAttempts}.
 */
public final class VerifiedOracle {

  /** UC-02 2a/3a/5a "re-asks once": a requirement, therefore a constant, not configuration. */
  static final int MAX_CORRECTIONS = 1;

  /** One retry with doubled max_tokens, per asked question (DEC-STG-07, DEC-PAT-38). */
  static final int MAX_TRUNCATION_RETRIES = 1;

  /** Upper bound of a doubled max_tokens value: the model's maximum output (10.10). */
  static final int MAX_TOKENS_CEILING = ModelSelection.MAX_TOKENS_LIMIT;

  private final LlmClient oracle; // the full decorator chain (H-3), PII guard outermost
  private final StructuredOutputParser parser; // Jackson behind a port (PAT-07)

  public VerifiedOracle(LlmClient oracle, StructuredOutputParser parser) {
    this.oracle = Objects.requireNonNull(oracle);
    this.parser = Objects.requireNonNull(parser);
  }

  public <T> VerifiedAnswer<T> ask(LlmRequest question, Class<T> type, OutputVerifier<T> verifier) {
    Objects.requireNonNull(question);
    Objects.requireNonNull(type);
    Objects.requireNonNull(verifier);
    List<LlmCallMetadata> calls = new ArrayList<>();
    int truncationRetries = 0;
    LlmRequest round = question; // original, then the one correction
    for (int corrections = 0; ; corrections++) {
      Verification<T> verdict = null;
      LlmRequest current = round;
      for (int truncations = 0; verdict == null; truncations++) {
        try {
          verdict = attempt(current, type, verifier, calls);
        } catch (LlmTruncatedException t) { // rule 8: visible, bounded, per question
          calls.addAll(t.attempts());
          int doubled = Math.min(MAX_TOKENS_CEILING, current.model().maxTokens() * 2);
          // at the ceiling a retry would repeat the same paid request
          if (truncations == MAX_TRUNCATION_RETRIES || doubled == current.model().maxTokens())
            throw new LlmInvalidOutputException("ERR-LLM-TRUNCATED", "TRUNCATED", calls);
          truncationRetries++;
          current = current.withMaxTokens(doubled);
        } catch (LlmException e) { // refusal, unavailable, budget, breaker, PII block
          throw e.withPriorAttempts(calls); // rule 6: no paid attempt is lost
        }
      }
      switch (verdict) {
        case Verification.Accepted<T> a -> {
          Map<String, String> facts = new TreeMap<>(a.repairs());
          if (truncationRetries > 0)
            facts.put("truncationRetries", Integer.toString(truncationRetries));
          return new VerifiedAnswer<>(a.value(), calls, facts, corrections);
        }
        case Verification.Rejected<T> r -> {
          if (corrections == MAX_CORRECTIONS)
            throw new LlmInvalidOutputException(
                "ERR-LLM-INVALID-OUTPUT", codes(r.violations()), calls);
          round =
              question.withCorrection(
                  CorrectionText.from(r.violations())); // re-enters at the guard (rule 5)
        }
      }
    }
  }

  /** One call. A structural failure (gateway schema check or DTO mapping) becomes Rejected; other LlmExceptions propagate. */
  private <T> Verification<T> attempt(
      LlmRequest q, Class<T> type, OutputVerifier<T> verifier, List<LlmCallMetadata> calls) {
    try {
      LlmResponse response = oracle.complete(q);
      calls.add(response.metadata());
      return verifier.verify(parser.parse(response.json(), type));
    } catch (LlmSchemaViolationException e) {
      calls.addAll(
          e.attempts()); // gateway: the failed call's metadata; parser: empty (already added)
      return new Verification.Rejected<>(e.violations());
    }
  }

  /** "CODE_A,CODE_B": distinct, sorted (the ruleCodes of the failure, never free text). */
  static String codes(List<Violation> violations) {
    return violations.stream()
        .map(Violation::code)
        .distinct()
        .sorted()
        .collect(Collectors.joining(","));
  }
}
