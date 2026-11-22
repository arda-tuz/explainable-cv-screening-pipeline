package tr.edu.etu.singleton.ecsp.scoring;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.oracle.LlmRequestFactory;
import tr.edu.etu.singleton.ecsp.oracle.VerifiedOracle;

/** Late-bound collaborators handed to the catalog factories by StrategyRegistry.bind (PAT-06, DEC-PAT-22). */
public record ScoringServices(VerifiedOracle oracle, LlmRequestFactory requests) {
  public ScoringServices {
    notNull(oracle, "ScoringServices.oracle");
    notNull(requests, "ScoringServices.requests");
  }
}
