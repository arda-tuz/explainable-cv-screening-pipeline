package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class Requirements {
  private Requirements() {}

  /** Numeric order of requirement ids: R2 before R10. */
  public static final Comparator<String> ID_ORDER = Comparator.comparingInt(Requirements::number);

  public static int number(String id) {
    return Integer.parseInt(matches(id, Requirement.ID, "Requirements.id").substring(1));
  }

  /** "R2, R5" (the Must-Have-First knock-out reason and the explanation texts use this). */
  public static String ids(List<Requirement> requirements) {
    return requirements.stream().map(Requirement::id).collect(Collectors.joining(", "));
  }

  /**
   * Stable ids (stable within a posting), never reused after deletion:
   * 1. a draft whose id is one of the current ids keeps it;
   * 2. every other draft (id null, or an id the posting does not have) gets "R" + (++last);
   * 3. order = draft order; duplicates of a kept id are kept and then rejected by
   *    PostingRules.UNIQUE_REQUIREMENT_IDS (ERR-POSTING-DUPLICATE-REQUIREMENT-ID), never here.
   */
  public static AssignedRequirements assign(
      List<Requirement> current, int lastRequirementNumber, List<RequirementDraft> drafts) {
    Set<String> known =
        current.stream().map(Requirement::id).collect(Collectors.toUnmodifiableSet());
    int last = lastRequirementNumber;
    List<Requirement> out = new ArrayList<>(drafts.size());
    for (RequirementDraft d : drafts) {
      String id = (d.id() != null && known.contains(d.id())) ? d.id() : "R" + (++last);
      out.add(new Requirement(id, d.text(), d.kind()));
    }
    return new AssignedRequirements(out, last);
  }
}
