package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import tr.edu.etu.singleton.ecsp.oracle.EvidenceMatcher;
import tr.edu.etu.singleton.ecsp.oracle.InjectionScan;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.ShortText;
import tr.edu.etu.singleton.ecsp.oracle.Verification;
import tr.edu.etu.singleton.ecsp.port.llm.SkillExtractionOutput;
import tr.edu.etu.singleton.ecsp.port.llm.SkillExtractionOutput.DocumentFlag;
import tr.edu.etu.singleton.ecsp.port.llm.SkillExtractionOutput.EducationItem;
import tr.edu.etu.singleton.ecsp.port.llm.SkillExtractionOutput.ExperienceItem;
import tr.edu.etu.singleton.ecsp.port.llm.SkillExtractionOutput.ProjectItem;
import tr.edu.etu.singleton.ecsp.port.llm.SkillExtractionOutput.SkillItem;
import tr.edu.etu.singleton.ecsp.profile.SkillSet;
import tr.edu.etu.singleton.ecsp.profile.SkillSupport;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Verified Oracle (ConcreteVerifier) - PAT-20; Factory Method (ConcreteProduct) - PAT-13 */
final class SkillEvidenceVerifier implements OutputVerifier<SkillExtractionOutput> {

  static final int MAX_EVIDENCE = 500,
      MAX_NAME = 60,
      MAX_TITLE = 80,
      MAX_SUMMARY = 200,
      MAX_FIELD = 80,
      MAX_KEYWORD = 40,
      MAX_KEYWORDS = 10;

  private final EvidenceMatcher evidence; // index over exactly the text sent to the model

  SkillEvidenceVerifier(EvidenceMatcher evidence) {
    this.evidence = Objects.requireNonNull(evidence);
  }

  @Override
  public Verification<SkillExtractionOutput> verify(SkillExtractionOutput out) {
    Tally t = new Tally();
    List<SkillItem> skills = new ArrayList<>();
    for (SkillItem s : out.skills()) {
      Optional<String> name = ShortText.clean(s.name(), MAX_NAME);
      if (name.isEmpty()) {
        t.sanitization++;
        continue;
      }
      verifiedQuote(s.evidence(), t)
          .ifPresent(
              q ->
                  skills.add(
                      new SkillItem(
                          name.get(), s.category(), s.level(), s.support(), s.years(), q)));
    }
    List<ExperienceItem> experience = new ArrayList<>();
    for (ExperienceItem e : out.experience()) {
      Optional<String> title = ShortText.clean(e.title(), MAX_TITLE);
      Optional<String> summary = ShortText.cleanOrEmpty(e.summary(), MAX_SUMMARY);
      if (title.isEmpty() || summary.isEmpty()) {
        t.sanitization++;
        continue;
      }
      verifiedQuote(e.evidence(), t)
          .ifPresent(
              q ->
                  experience.add(
                      new ExperienceItem(
                          title.get(),
                          e.employmentType(),
                          e.start(),
                          e.end(),
                          summary.get(),
                          keywords(e.keywords()),
                          q)));
    }
    List<EducationItem> education = new ArrayList<>();
    for (EducationItem d : out.education()) {
      Optional<String> field = ShortText.cleanOrEmpty(d.field(), MAX_FIELD);
      if (field.isEmpty()) {
        t.sanitization++;
        continue;
      }
      verifiedQuote(d.evidence(), t)
          .ifPresent(q -> education.add(new EducationItem(d.degreeLevel(), field.get(), q)));
    }
    List<ProjectItem> projects = new ArrayList<>();
    for (ProjectItem p : out.projects()) {
      Optional<String> title = ShortText.clean(p.title(), MAX_TITLE);
      Optional<String> summary = ShortText.cleanOrEmpty(p.summary(), MAX_SUMMARY);
      if (title.isEmpty() || summary.isEmpty()) {
        t.sanitization++;
        continue;
      }
      verifiedQuote(p.evidence(), t)
          .ifPresent(
              q ->
                  projects.add(
                      new ProjectItem(title.get(), summary.get(), keywords(p.keywords()), q)));
    }

    int kept = skills.size() + experience.size() + education.size() + projects.size();
    if (out.emittedItems() > 0
        && t.missingEvidence > 0
        && kept == 0) // all quotes failed: fabrication
    return new Verification.Rejected<>(
          List.of(
              Violation.of(
                  "EVIDENCE_NOT_FOUND",
                  "$.skills[*].evidence",
                  "no evidence passage occurs in the CV text")));

    List<SkillItem> uniqueSkills = dedupe(skills, t);
    List<String> signals = new ArrayList<>(InjectionScan.scan(evidence.text()));
    if (out.documentFlags().contains(DocumentFlag.INSTRUCTIONS_TO_AI)) signals.add("LLM_FLAG");

    Map<String, String> repairs = new TreeMap<>();
    SkillExtractionOutput repaired =
        out.withItems(
            cap(uniqueSkills, SkillSet.MAX_SKILLS, t),
            cap(experience, SkillSet.MAX_EXPERIENCE, t),
            cap(education, SkillSet.MAX_EDUCATION, t),
            cap(projects, SkillSet.MAX_PROJECTS, t),
            t.missingEvidence);
    repairs.put("droppedForMissingEvidence", Integer.toString(t.missingEvidence));
    repairs.put("droppedBySanitization", Integer.toString(t.sanitization));
    repairs.put("droppedDuplicates", Integer.toString(t.duplicates));
    repairs.put("droppedOverLimit", Integer.toString(t.overLimit));
    repairs.put("evidenceExact", Integer.toString(t.exact));
    repairs.put("evidenceFuzzy", Integer.toString(t.fuzzy));
    repairs.put("textQuality", out.textQuality().name());
    repairs.put("injectionSuspected", Boolean.toString(!signals.isEmpty()));
    if (!signals.isEmpty()) repairs.put("injectionSignals", String.join(",", signals));
    if (out.documentFlags().contains(DocumentFlag.RESIDUAL_PERSONAL_DATA))
      repairs.put("residualPiiFlag", "true");
    return new Verification.Accepted<>(repaired, repairs);
  }

  /** Step 2: the matched CV region replaces the model's copy (DEC-STG-09). */
  private Optional<String> verifiedQuote(String quote, Tally t) {
    Optional<EvidenceMatcher.Match> match = evidence.find(quote);
    if (match.isEmpty()) {
      t.missingEvidence++;
      return Optional.empty();
    }
    String region = evidence.excerpt(match.get());
    if (region.isEmpty() || region.length() > MAX_EVIDENCE) {
      t.sanitization++;
      return Optional.empty();
    }
    if (match.get().kind() == EvidenceMatcher.Kind.EXACT) t.exact++;
    else t.fuzzy++;
    return Optional.of(region);
  }

  private static List<String> keywords(List<String> raw) {
    return raw.stream()
        .map(k -> ShortText.clean(k, MAX_KEYWORD))
        .flatMap(Optional::stream)
        .distinct()
        .limit(MAX_KEYWORDS)
        .toList();
  }

  /** Step 4: best-supported duplicate wins, at the position of the first occurrence. */
  private static List<SkillItem> dedupe(List<SkillItem> skills, Tally t) {
    Map<String, SkillItem> byName = new LinkedHashMap<>();
    for (SkillItem s : skills) {
      String key = s.name().toLowerCase(Locale.ROOT);
      SkillItem kept = byName.get(key);
      if (kept == null) {
        byName.put(key, s);
        continue;
      }
      t.duplicates++;
      if (rank(s.support()) > rank(kept.support()))
        byName.put(key, s); // replaces the value, keeps the position
    }
    return List.copyOf(byName.values());
  }

  private static int rank(SkillSupport support) {
    return switch (support) {
      case CERTIFIED -> 2;
      case APPLIED -> 1;
      case LISTED -> 0;
    };
  }

  private static <T> List<T> cap(List<T> items, int max, Tally t) {
    if (items.size() <= max) return items;
    t.overLimit += items.size() - max;
    return List.copyOf(items.subList(0, max));
  }

  /** Local counters of one verify call (not shared between calls). */
  private static final class Tally {
    int missingEvidence, sanitization, duplicates, overLimit, exact, fuzzy;
  }
}
