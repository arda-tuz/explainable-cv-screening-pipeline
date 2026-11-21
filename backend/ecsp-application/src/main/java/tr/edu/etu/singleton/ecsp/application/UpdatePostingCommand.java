package tr.edu.etu.singleton.ecsp.application;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.posting.RequirementDraft;

/** PUT /api/postings/{postingId} body: same shape; the strategy is changed only by setStrategy (UC-03). */
public record UpdatePostingCommand(
    String title,
    String description,
    double minYearsExperience,
    List<RequirementDraft> requirements) {
  public UpdatePostingCommand {
    Objects.requireNonNull(title);
    Objects.requireNonNull(description);
    requirements = List.copyOf(requirements);
  }
}
