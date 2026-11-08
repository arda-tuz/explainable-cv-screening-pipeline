package tr.edu.etu.singleton.ecsp.oracle;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;
import tr.edu.etu.singleton.ecsp.kernel.Verdict;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.profile.CandidateFact;
import tr.edu.etu.singleton.ecsp.profile.CriterionContribution;
import tr.edu.etu.singleton.ecsp.profile.EducationEntry;
import tr.edu.etu.singleton.ecsp.profile.ExperienceEntry;
import tr.edu.etu.singleton.ecsp.profile.MatchResult;
import tr.edu.etu.singleton.ecsp.profile.ProjectEntry;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.profile.Skill;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;

/** Pattern: Verified Oracle (local evidence of the justification) - PAT-20. Holds candidate-derived text: redacted toString. */
public record JustificationInput(
    String requirementsBlock,
    String scoreJson,
    String evidenceJson,
    Set<String> allowedRefs,
    List<Double> allowedNumbers,
    boolean nothingEvidenced,
    boolean noPreferred) {

  /** DEC-STG-13 (English, DEC-STG-17). */
  public static final String NO_EVIDENCE_SENTENCE =
      "No listed requirement was evidenced in the CV.";

  /** A number not glued to a letter, digit, '_', '.' or ',' on its left (so R1, S12 and JSON unicode escapes are not numbers). */
  public static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}_.,])\\d+(?:[.,]\\d+)?");

  public static final double NUMBER_TOLERANCE = 0.05;
  static final int MAX_FACTS = 30;

  public JustificationInput {
    Objects.requireNonNull(requirementsBlock);
    Objects.requireNonNull(scoreJson);
    Objects.requireNonNull(evidenceJson);
    allowedRefs = Set.copyOf(allowedRefs);
    allowedNumbers = List.copyOf(allowedNumbers);
  }

  public static JustificationInput of(
      SkillSet skills, MatchResult match, Score score, JobPosting posting) {
    String requirements = PromptBlocks.requirements(posting);
    String scoreJson = scoreJson(match, score, posting);
    Set<String> factIds = citedFacts(skills, match);
    String evidenceJson = evidenceJson(skills, match, posting, factIds);
    Set<String> refs = new LinkedHashSet<>(posting.requirementIds());
    refs.addAll(factIds);
    score.contributions().forEach(c -> refs.add("C:" + c.key()));
    List<Double> numbers = numbersIn(requirements + "\n" + scoreJson + "\n" + evidenceJson);
    boolean nothing = match.metIds().isEmpty() && match.partialIds().isEmpty();
    return new JustificationInput(
        requirements,
        scoreJson,
        evidenceJson,
        refs,
        numbers,
        nothing,
        posting.preferred().isEmpty());
  }

  public boolean allowsNumber(double value) {
    return allowedNumbers.stream().anyMatch(a -> Math.abs(a - value) <= NUMBER_TOLERANCE + 1e-9);
  }

  /** Every number token of a text, ',' read as '.' (a decimal comma, as some CVs write it). */
  public static List<Double> numbersIn(String text) {
    List<Double> out = new ArrayList<>();
    Matcher m = NUMBER.matcher(text);
    while (m.find()) out.add(Double.parseDouble(m.group().replace(',', '.')));
    return out;
  }

  private static String scoreJson(MatchResult match, Score score, JobPosting posting) {
    boolean rubric = score.parameters() instanceof RubricParameters;
    List<String> breakdown = new ArrayList<>();
    for (CriterionContribution c : score.contributions()) {
      breakdown.add(
          PromptJson.object()
              .str("id", "C:" + c.key())
              .str("label", c.label())
              .num("points", c.points())
              .num("max_points", c.weight() * 100.0)
              .str("note", rubric ? "score " + Math.round(c.rawValue() * 10.0) + " of 10" : "")
              .build());
    }
    List<Requirement> required = posting.required(), preferred = posting.preferred();
    String counts =
        PromptJson.object()
            .num("required_total", (long) required.size())
            .num("required_met", count(match, required, Verdict.MET))
            .num("required_partial", count(match, required, Verdict.PARTIAL))
            .num("required_not_met", count(match, required, Verdict.NOT_MET))
            .num("preferred_total", (long) preferred.size())
            .num("preferred_met", count(match, preferred, Verdict.MET))
            .num("preferred_partial", count(match, preferred, Verdict.PARTIAL))
            .num("preferred_not_met", count(match, preferred, Verdict.NOT_MET))
            .build();
    String experience =
        PromptJson.object()
            .num("relevant_years", match.relevantYears())
            .num("minimum_years", posting.minYearsExperience())
            .build();
    return PromptJson.object()
        .str("strategy", score.strategyName())
        .num("total", score.value())
        .num("max_total", 100L)
        .bool("knocked_out", score.knockedOut())
        .str("knock_out_reason", score.reason() == null ? "" : score.reason())
        .raw("breakdown", PromptJson.array(breakdown))
        .raw("counts", counts)
        .raw("experience", experience)
        .build();
  }

  private static String evidenceJson(
      SkillSet skills, MatchResult match, JobPosting posting, Set<String> factIds) {
    List<String> verdicts = new ArrayList<>();
    for (RequirementVerdict v : match.verdicts()) {
      RequirementKind kind =
          posting
              .requirement(v.requirementId())
              .map(Requirement::kind)
              .orElse(RequirementKind.REQUIRED);
      verdicts.add(
          PromptJson.object()
              .str("requirement_id", v.requirementId())
              .str("kind", kind.name())
              .str("verdict", v.verdict().name())
              .str("reason", ShortText.forward(v.reason(), 300))
              .strs("evidence_refs", v.evidenceRefs())
              .build());
    }
    List<String> facts = new ArrayList<>();
    for (String id : factIds)
      skills
          .fact(id)
          .ifPresent(
              f ->
                  facts.add(
                      PromptJson.object()
                          .str("id", id)
                          .str("label", ShortText.forward(label(f), 120))
                          .build()));
    return PromptJson.object()
        .raw("verdicts", PromptJson.array(verdicts))
        .raw("facts", PromptJson.array(facts))
        .build();
  }

  /** Facts cited by MET/PARTIAL verdicts, in SkillSet id order (S, E, D, P), at most MAX_FACTS. */
  private static Set<String> citedFacts(SkillSet skills, MatchResult match) {
    Set<String> cited = new TreeSet<>();
    for (RequirementVerdict v : match.verdicts())
      if (v.verdict() != Verdict.NOT_MET) cited.addAll(v.evidenceRefs());
    Set<String> ordered = new LinkedHashSet<>();
    for (String id : skills.factIds())
      if (cited.contains(id) && ordered.size() < MAX_FACTS) ordered.add(id);
    return ordered;
  }

  private static String label(CandidateFact f) {
    return switch (f) {
      case Skill s -> s.name() + " (" + s.support().name() + ")";
      case ExperienceEntry e ->
          e.start() == null
              ? e.role() + ", duration not stated"
              : e.role() + ", " + e.months() + " months";
      case EducationEntry d ->
          d.field().isEmpty()
              ? d.degreeLevel().name()
              : d.degreeLevel().name() + " in " + d.field();
      case ProjectEntry p -> p.title();
    };
  }

  private static long count(MatchResult match, List<Requirement> requirements, Verdict verdict) {
    return requirements.stream()
        .filter(r -> match.verdictFor(r.id()).map(x -> x.verdict() == verdict).orElse(false))
        .count();
  }

  @Override
  public String toString() { // J-12
    return "JustificationInput[refs="
        + allowedRefs.size()
        + ", numbers="
        + allowedNumbers.size()
        + ", nothingEvidenced="
        + nothingEvidenced
        + "]";
  }
}
