package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;

public record JobPosting(
    PostingId id,
    String title,
    String description,
    List<Requirement> requirements,
    double minYearsExperience,
    StrategyConfig strategyConfig,
    Instant createdAt,
    Instant updatedAt,
    int lastRequirementNumber) {

  public static final int MAX_TITLE = 200, MAX_DESCRIPTION = 5000, MAX_REQUIREMENTS = 30;

  public JobPosting {
    notNull(id, "JobPosting.id");
    title = singleLine(notNull(title, "JobPosting.title").strip(), MAX_TITLE, "JobPosting.title");
    description =
        maxLength(
            notNull(description, "JobPosting.description").strip(),
            MAX_DESCRIPTION,
            "JobPosting.description");
    requirements = listCopy(requirements, MAX_REQUIREMENTS, "JobPosting.requirements");
    check(Double.isFinite(minYearsExperience), "JobPosting.minYearsExperience", "must be finite");
    notNull(strategyConfig, "JobPosting.strategyConfig");
    notNull(createdAt, "JobPosting.createdAt");
    notNull(updatedAt, "JobPosting.updatedAt");
    check(!updatedAt.isBefore(createdAt), "JobPosting.updatedAt", "must not be before createdAt");
    int highest = requirements.stream().mapToInt(Requirement::number).max().orElse(0);
    check(
        lastRequirementNumber >= highest,
        "JobPosting.lastRequirementNumber",
        "must be >= the highest requirement number");
    // NOT checked here (R-DM-2, PostingRules): at least one REQUIRED, unique ids,
    // minYearsExperience >= 0.
  }

  public static JobPosting create(
      PostingId id,
      String title,
      String description,
      double minYearsExperience,
      List<RequirementDraft> drafts,
      StrategyConfig strategyConfig,
      Instant now) {
    AssignedRequirements a = Requirements.assign(List.of(), 0, drafts);
    return new JobPosting(
        id,
        title,
        description,
        a.requirements(),
        minYearsExperience,
        strategyConfig,
        now,
        now,
        a.lastRequirementNumber());
  }

  /** PUT /api/postings/{id}: content edit, strategy unchanged. */
  public JobPosting withContent(
      String title,
      String description,
      double minYearsExperience,
      List<RequirementDraft> drafts,
      Instant now) {
    AssignedRequirements a = Requirements.assign(requirements, lastRequirementNumber, drafts);
    return new JobPosting(
        id,
        title,
        description,
        a.requirements(),
        minYearsExperience,
        strategyConfig,
        createdAt,
        now,
        a.lastRequirementNumber());
  }

  /** PUT /api/postings/{id}/strategy (persisted change). */
  public JobPosting withStrategyConfig(StrategyConfig config, Instant now) {
    return new JobPosting(
        id,
        title,
        description,
        requirements,
        minYearsExperience,
        config,
        createdAt,
        now,
        lastRequirementNumber);
  }

  /** In-memory variant only (what-if, PAT-09 Sandboxed variant, 4.25.13): updatedAt unchanged. */
  public JobPosting withStrategyConfig(StrategyConfig config) {
    return withStrategyConfig(config, updatedAt);
  }

  /** REQUIRED requirements in posting order. */
  public List<Requirement> required() {
    return requirements.stream().filter(r -> r.kind() == RequirementKind.REQUIRED).toList();
  }

  /** PREFERRED requirements in posting order. */
  public List<Requirement> preferred() {
    return requirements.stream().filter(r -> r.kind() == RequirementKind.PREFERRED).toList();
  }

  /** All ids in posting order (verifiers, RequirementCoverageVerifier). */
  public Set<String> requirementIds() {
    LinkedHashSet<String> ids = new LinkedHashSet<>();
    requirements.forEach(r -> ids.add(r.id()));
    return Collections.unmodifiableSet(ids);
  }

  public Optional<Requirement> requirement(String requirementId) {
    return requirements.stream().filter(r -> r.id().equals(requirementId)).findFirst();
  }

  @Override
  public String toString() {
    return "JobPosting["
        + id.value()
        + ", requirements="
        + requirements.size()
        + ", strategy="
        + strategyConfig.strategyName()
        + "]";
  }
}
