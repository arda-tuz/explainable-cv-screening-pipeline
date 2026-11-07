package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.Verification;
import tr.edu.etu.singleton.ecsp.port.llm.RequirementMatchingOutput;
import tr.edu.etu.singleton.ecsp.port.llm.RequirementMatchingOutput.Item;
import tr.edu.etu.singleton.ecsp.posting.Requirements;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Verified Oracle (ConcreteVerifier) - PAT-20; Factory Method (ConcreteProduct) - PAT-13 */
final class RequirementCoverageVerifier implements OutputVerifier<RequirementMatchingOutput> {

  private static final double EPS = 1e-9;

  private final Set<String> requirementIds; // "R1".."Rn" of the posting (ECSP-generated)
  private final Set<String> factIds; // S#, E#, D#, P# of the verified SkillSet

  RequirementCoverageVerifier(Set<String> requirementIds, Set<String> factIds) {
    this.requirementIds = Set.copyOf(requirementIds);
    this.factIds = Set.copyOf(factIds);
  }

  @Override
  public Verification<RequirementMatchingOutput> verify(RequirementMatchingOutput out) {
    List<Violation> v = new ArrayList<>();
    Map<String, Long> counts =
        out.verdicts().stream()
            .collect(
                Collectors.groupingBy(Item::requirementId, TreeMap::new, Collectors.counting()));
    requirementIds.stream()
        .filter(id -> !counts.containsKey(id))
        .sorted(Requirements.ID_ORDER) // M-1
        .forEach(
            id ->
                v.add(
                    new Violation(
                        "MISSING_REQUIREMENT",
                        "$.verdicts",
                        "no verdict for requirement " + id,
                        id)));
    boolean unknown = false;
    for (Map.Entry<String, Long> e : counts.entrySet()) {
      if (!requirementIds.contains(e.getKey())) unknown = true; // M-2
      else if (e.getValue() > 1) // M-3
      v.add(
            new Violation(
                "DUPLICATE_REQUIREMENT",
                "$.verdicts",
                "more than one verdict for " + e.getKey(),
                e.getKey()));
    }
    if (unknown)
      v.add(
          Violation.of(
              "UNKNOWN_REQUIREMENT",
              "$.verdicts",
              "a verdict cites a requirement id that does not exist"));
    for (int i = 0; i < out.verdicts().size(); i++) { // M-4
      Item it = out.verdicts().get(i);
      if (it.reason().isEmpty() || it.reason().length() > RequirementVerdict.MAX_REASON)
        v.add(
            new Violation(
                "LENGTH_EXCEEDED",
                "$.verdicts[" + i + "].reason",
                "a reason must have 1 to 300 characters",
                requirementIds.contains(it.requirementId()) ? it.requirementId() : null));
    }
    if (!v.isEmpty()) return new Verification.Rejected<>(v); // M-5

    RequirementMatchingOutput repaired = out.downgradeUnsupported(factIds); // M-6
    long unknownRefs =
        out.verdicts().stream()
            .filter(it -> it.verdict() != Verdict.NOT_MET)
            .flatMap(it -> it.evidenceRefs().stream())
            .distinct()
            .filter(r -> !factIds.contains(r))
            .count();
    long unknownExperience =
        out.relevantExperienceIds().stream()
            .distinct()
            .filter(id -> !(id.startsWith("E") && factIds.contains(id)))
            .count();
    long outOfBand =
        repaired.verdicts().stream().filter(it -> !it.downgraded() && !inBand(it)).count(); // M-7
    return new Verification.Accepted<>(
        repaired,
        Map.of(
            "downgraded", Integer.toString(repaired.downgradedCount()),
            "unknownRefsDropped", Long.toString(unknownRefs),
            "unknownExperienceIdsDropped", Long.toString(unknownExperience),
            "strengthOutOfBand", Long.toString(outOfBand)));
  }

  private static boolean inBand(Item it) {
    return switch (it.verdict()) {
      case MET -> it.strength() >= 0.7 - EPS;
      case PARTIAL -> it.strength() >= 0.3 - EPS && it.strength() <= 0.6 + EPS;
      case NOT_MET -> it.strength() <= 0.2 + EPS;
    };
  }
}
