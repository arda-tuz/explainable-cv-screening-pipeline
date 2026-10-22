package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.List;
import java.util.Objects;

/**
 * The candidate's detected name: original-case tokens in reading order (may contain particles such as "van" and
 * initials such as "A."), maiden-name tokens, a confidence 0..1 and how it was found. Lives only in memory during
 * stage 2 (FR-01.5); toString never prints the tokens (J-12).
 */
public record NameProfile(
    List<String> tokens, List<String> maidenTokens, double confidence, Source source) {

  public enum Source {
    LABEL,
    HEADER,
    SEED,
    EMAIL_LOCAL_PART,
    NONE
  }

  public static final double MIN_CONFIDENCE = 0.6;

  public NameProfile {
    tokens = List.copyOf(tokens);
    maidenTokens = List.copyOf(maidenTokens);
    Objects.requireNonNull(source);
    if (confidence < 0.0 || confidence > 1.0) throw new IllegalArgumentException("confidence 0..1");
    if (tokens.isEmpty() != (source == Source.NONE))
      throw new IllegalArgumentException("NONE iff no tokens");
  }

  public static NameProfile none(List<String> maidenTokens) {
    return new NameProfile(List.of(), maidenTokens, 0.0, Source.NONE);
  }

  public boolean isEmpty() {
    return tokens.isEmpty();
  }

  /** Folded name tokens without particles and initials: the tokens that are matched alone and fingerprinted. */
  public List<String> countedTokens() {
    return tokens.stream()
        .filter(t -> !CandidateNameDetector.isParticle(t) && !CandidateNameDetector.isInitial(t))
        .map(t -> TextFold.fold(t.replace(".", "")))
        .toList();
  }

  public List<String> foldedMaidenTokens() {
    return maidenTokens.stream().map(TextFold::fold).toList();
  }

  @Override
  public String toString() {
    return "NameProfile[tokens="
        + tokens.size()
        + ", maiden="
        + maidenTokens.size()
        + ", source="
        + source
        + ", confidence="
        + confidence
        + "]";
  }
}
