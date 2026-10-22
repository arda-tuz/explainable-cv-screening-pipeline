package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.List;
import java.util.Objects;

/**
 * One candidate-name hypothesis harvested outside the running text (9.22.3): title-cased tokens and where they came
 * from. Memory only during stage 2 (FR-01.5); toString never prints the tokens (J-12).
 */
public record NameSeed(List<String> tokens, Source source) {

  public enum Source {
    EMAIL_LOCAL_PART,
    URL_SLUG,
    FILE_NAME,
    METADATA,
    HEADER_ZONE
  }

  public NameSeed {
    tokens = List.copyOf(tokens);
    Objects.requireNonNull(source);
    if (tokens.size() < 2 || tokens.size() > 4)
      throw new IllegalArgumentException("a seed has 2..4 tokens");
  }

  @Override
  public String toString() {
    return "NameSeed[tokens=" + tokens.size() + ", source=" + source + "]";
  }
}
