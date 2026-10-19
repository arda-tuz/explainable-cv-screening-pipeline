package tr.edu.etu.singleton.ecsp.port;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Pattern: Sanitized Channel (ChannelPayload) - PAT-21. Rendered system and user text plus the origin-tagged variables it was built from. */
public final class RenderedPrompt {
  private final String system;
  private final String user;
  private final List<PromptVariable> variables;

  RenderedPrompt(
      String system,
      String user,
      List<PromptVariable> variables) { // package-private: only PromptRenderer (DEC-PAT-14, NC-06)
    this.system = Objects.requireNonNull(system);
    this.user = Objects.requireNonNull(user);
    this.variables = List.copyOf(variables);
  }

  public String system() {
    return system;
  }

  public String user() {
    return user;
  }

  /** Exactly system() + "\n" + user() (P3a); LlmRequest.of hashes it for the request id. */
  public String renderedText() {
    return system + "\n" + user;
  }

  /** Every substituted variable in substitution order, plus the correction variable after a correction (P3). */
  public List<PromptVariable> variables() {
    return variables;
  }

  public List<PromptVariable.Candidate> candidateVariables() {
    return variables.stream()
        .<PromptVariable.Candidate>mapMulti(
            (v, sink) -> {
              if (v instanceof PromptVariable.Candidate c) sink.accept(c);
            })
        .toList();
  }

  /** The only public derivation: the note becomes one paragraph at the end of the user turn, recorded as Trusted(JAVA_DERIVED). */
  public RenderedPrompt withAppendedCorrection(CorrectionText note) {
    Objects.requireNonNull(note);
    List<PromptVariable> all = new ArrayList<>(variables);
    all.add(
        new PromptVariable.Trusted(
            "correction", note.text(), PromptVariable.TrustedOrigin.JAVA_DERIVED));
    return new RenderedPrompt(system, user + "\n\n" + note.text(), all);
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof RenderedPrompt p
        && system.equals(p.system)
        && user.equals(p.user)
        && variables.equals(p.variables);
  }

  @Override
  public int hashCode() {
    return Objects.hash(system, user, variables);
  }

  @Override
  public String toString() {
    return "RenderedPrompt["
        + variables.size()
        + " variables, "
        + renderedText().length()
        + " chars]";
  } // J-12
}
