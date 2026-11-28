package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Body of {@code POST /api/postings} (shape of {@code CreatePostingCommandDto}) as the tests build it from {@code
 * data/postings/Pnn.json}. Requirement {@code Rn} is the n-th requirement in file order. Not pattern code.
 */
public record PostingRequest(
    String title, String description, double minYearsExperience, List<Requirement> requirements) {

  /** One requirement draft: {@code id} null (assigned by the server), text and kind. */
  public record Requirement(String id, String text, String kind) {
    public Requirement {
      Objects.requireNonNull(text);
      Objects.requireNonNull(kind);
    }
  }

  private static final Pattern REQUIREMENT_ID = Pattern.compile("R([1-9][0-9]{0,3})");

  public PostingRequest {
    Objects.requireNonNull(title);
    Objects.requireNonNull(description);
    requirements = List.copyOf(requirements);
  }

  /** The title with a unique suffix, so that every test owns its posting (ST-2). */
  public PostingRequest withUniqueTitle(String unique) {
    return new PostingRequest(title + " " + unique, description, minYearsExperience, requirements);
  }

  /** Replaces the text of requirement {@code Rn} (marker placement, DEC-TEST-07). */
  public PostingRequest withRequirementText(String requirementId, String text) {
    Matcher m = REQUIREMENT_ID.matcher(requirementId);
    if (!m.matches()) throw new IllegalArgumentException("not a requirement id: " + requirementId);
    int index = Integer.parseInt(m.group(1)) - 1;
    if (index >= requirements.size())
      throw new IllegalArgumentException(requirementId + " does not exist in this posting");
    List<Requirement> copy = new ArrayList<>(requirements);
    Requirement r = copy.get(index);
    copy.set(index, new Requirement(r.id(), text, r.kind()));
    return new PostingRequest(title, description, minYearsExperience, copy);
  }
}
