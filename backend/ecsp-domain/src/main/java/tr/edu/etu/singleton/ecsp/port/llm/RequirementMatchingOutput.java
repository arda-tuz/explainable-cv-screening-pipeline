package tr.edu.etu.singleton.ecsp.port.llm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.posting.Requirements;
import tr.edu.etu.singleton.ecsp.profile.ExperienceEntry;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.ProjectEntry;
import tr.edu.etu.singleton.ecsp.profile.ProjectHighlight;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Stage-4 answer of requirement-matching.v1 (JSON: verdicts, relevant_experience_ids). */
public record RequirementMatchingOutput(List<Item> verdicts, List<String> relevantExperienceIds) {

  public static final int MAX_REFS = 20;
  static final String NO_REASON = "No reason was given.";

  public RequirementMatchingOutput {
    verdicts = verdicts == null ? List.of() : verdicts.stream().filter(Objects::nonNull).toList();
    relevantExperienceIds =
        relevantExperienceIds == null
            ? List.of()
            : relevantExperienceIds.stream()
                .filter(Objects::nonNull)
                .map(id -> id.strip().toUpperCase(Locale.ROOT))
                .toList();
  }

  /** downgraded is bookkeeping (DEC-STG-18): false on parse, set only by downgradeUnsupported. */
  public record Item(
      String requirementId,
      Verdict verdict,
      double strength,
      String reason,
      List<String> evidenceRefs,
      boolean downgraded) {
    public Item {
      requirementId =
          requirementId == null
              ? ""
              : requirementId.strip().toUpperCase(Locale.ROOT); // ids are ECSP upper-case
      verdict = verdict == null ? Verdict.NOT_MET : verdict;
      strength = Double.isFinite(strength) ? Math.max(0.0, Math.min(1.0, strength)) : 0.0;
      reason = reason == null ? "" : reason.replace('\r', ' ').replace('\n', ' ').strip();
      evidenceRefs =
          evidenceRefs == null
              ? List.of()
              : evidenceRefs.stream()
                  .filter(Objects::nonNull)
                  .map(r -> r.strip().toUpperCase(Locale.ROOT))
                  .toList();
    }

    @Override
    public String toString() {
      return "Item[" + requirementId + ", " + verdict + ", downgraded=" + downgraded + "]";
    }
  }

  /**
   * Evidence gating (PAT-20 rule 3, layer L5): references are filtered to known fact ids (distinct, at most 20);
   * NOT_MET keeps no references; MET/PARTIAL without a remaining reference becomes NOT_MET, strength 0, downgraded.
   * relevantExperienceIds are filtered to known E# ids, distinct, ascending by number.
   */
  public RequirementMatchingOutput downgradeUnsupported(Set<String> factIds) {
    List<Item> items = new ArrayList<>(verdicts.size());
    for (Item i : verdicts) {
      if (i.verdict() == Verdict.NOT_MET) {
        items.add(
            new Item(
                i.requirementId(),
                Verdict.NOT_MET,
                i.strength(),
                i.reason(),
                List.of(),
                i.downgraded()));
        continue;
      }
      List<String> refs =
          i.evidenceRefs().stream().filter(factIds::contains).distinct().limit(MAX_REFS).toList();
      items.add(
          refs.isEmpty()
              ? new Item(i.requirementId(), Verdict.NOT_MET, 0.0, i.reason(), List.of(), true)
              : new Item(i.requirementId(), i.verdict(), i.strength(), i.reason(), refs, false));
    }
    List<String> experience =
        relevantExperienceIds.stream()
            .filter(id -> id.startsWith("E") && factIds.contains(id))
            .distinct()
            .sorted(Comparator.comparingInt((String id) -> Integer.parseInt(id.substring(1))))
            .toList();
    return new RequirementMatchingOutput(items, experience);
  }

  public int downgradedCount() {
    return (int) verdicts.stream().filter(Item::downgraded).count();
  }

  /**
   * Builds the profile part from a VERIFIED and REPAIRED answer. relevantYears is computed by the caller with
   * oracle.ExperienceMonths (DEC-STG-11); evidence quotes are resolved in Java (stage 4 never sees quotes).
   */
  public MatchResult toMatchResult(SkillSet skills, double relevantYears) {
    List<RequirementVerdict> out =
        verdicts.stream()
            .sorted(Comparator.comparing(Item::requirementId, Requirements.ID_ORDER))
            .map(
                i ->
                    i.downgraded()
                        ? RequirementVerdict.downgradedFrom(i.requirementId(), i.reason())
                        : new RequirementVerdict(
                            i.requirementId(),
                            i.verdict(),
                            i.strength(),
                            i.reason().isBlank() ? NO_REASON : i.reason(),
                            i.evidenceRefs().isEmpty()
                                ? null
                                : skills.evidenceOf(i.evidenceRefs().get(0)).orElse(null),
                            i.evidenceRefs(),
                            false))
            .toList();
    TreeSet<Integer> projectIndexes = new TreeSet<>();
    for (Item i : verdicts)
      if (!i.downgraded() && i.verdict() != Verdict.NOT_MET)
        for (String ref : i.evidenceRefs())
          if (ref.startsWith("P")) projectIndexes.add(Integer.parseInt(ref.substring(1)) - 1);
    List<ProjectHighlight> projects =
        projectIndexes.stream()
            .map(k -> skills.projects().get(k))
            .map(
                (ProjectEntry p) ->
                    new ProjectHighlight(
                        p.summary().isBlank() ? p.title() : p.summary(), p.evidence()))
            .toList();
    int internships =
        (int)
            relevantExperienceIds.stream()
                .map(skills::fact)
                .flatMap(Optional::stream)
                .filter(f -> f instanceof ExperienceEntry e && e.internship())
                .count();
    return new MatchResult(
        out,
        relevantYears,
        projects,
        MatchResult.summarizeExperience(relevantYears, relevantExperienceIds.size(), internships),
        relevantExperienceIds);
  }

  @Override
  public String toString() {
    return "RequirementMatchingOutput[verdicts=" + verdicts.size() + "]";
  } // J-12
}
