package tr.edu.etu.singleton.ecsp.explanation;

import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Data the UI shows next to a StageChange that the change itself does not carry (section 16 StageChange DTO).
 * At most one group is non-null (PARSING: pageCount; ANONYMIZATION: replacementCounts; MATCHING: the four counts);
 * a group may be null when its source is unavailable (7.5.4). Built only by the assembler.
 */
public record ChangeDetails(
    Integer pageCount /* PARSING, nullable */,
    Map<TokenType, Integer> replacementCounts /* ANONYMIZATION, nullable */,
    Integer requiredMet,
    Integer requiredPartial,
    Integer requiredTotal,
    List<String> missingIds /* MATCHING */) {
  public ChangeDetails {
    if (replacementCounts != null)
      replacementCounts =
          Invariants.enumMapCopy(
              replacementCounts, TokenType.class, "ChangeDetails.replacementCounts");
    if (missingIds != null) missingIds = List.copyOf(missingIds);
    Invariants.check(
        (requiredMet == null) == (requiredTotal == null)
            && (requiredMet == null) == (missingIds == null)
            && (requiredMet == null) == (requiredPartial == null),
        "ChangeDetails.requiredMet",
        "matching counts come together");
    int groups =
        (pageCount != null ? 1 : 0)
            + (replacementCounts != null ? 1 : 0)
            + (requiredMet != null ? 1 : 0);
    Invariants.check(groups <= 1, "ChangeDetails", "details of at most one stage");
    if (requiredMet != null) {
      Invariants.atLeast(requiredMet, 0, "ChangeDetails.requiredMet");
      Invariants.atLeast(requiredPartial, 0, "ChangeDetails.requiredPartial");
      Invariants.check(
          requiredMet + requiredPartial + missingIds.size() == requiredTotal,
          "ChangeDetails.requiredTotal",
          "met + partial + missing = total");
    }
  }

  public static ChangeDetails none() {
    return new ChangeDetails(null, null, null, null, null, null);
  }

  public static ChangeDetails parsing(Integer pageCount) {
    return new ChangeDetails(pageCount, null, null, null, null, null);
  }

  public static ChangeDetails anonymization(Map<TokenType, Integer> counts /* nullable */) {
    return new ChangeDetails(null, counts, null, null, null, null);
  }

  public static ChangeDetails matching(int met, int partial, int total, List<String> missing) {
    return new ChangeDetails(null, null, met, partial, total, missing);
  }
}
