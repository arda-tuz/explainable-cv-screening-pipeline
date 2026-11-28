package tr.edu.etu.singleton.ecsp.application;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.posting.RequirementDraft;

/** POST /api/postings body. Bean Validation limits (title {@code <=} 200, description {@code <=} 5000, {@code <=} 30 rows, minYears 0..50 step 0.5) are section 15's. */
public record CreatePostingCommand(
    String title,
    String description,
    double minYearsExperience,
    List<RequirementDraft> requirements) {
  public CreatePostingCommand {
    Objects.requireNonNull(title);
    Objects.requireNonNull(description);
    requirements = List.copyOf(requirements);
  }
}
