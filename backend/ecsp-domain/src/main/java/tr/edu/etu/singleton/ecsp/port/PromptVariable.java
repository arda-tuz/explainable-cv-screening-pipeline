package tr.edu.etu.singleton.ecsp.port;

import tr.edu.etu.singleton.ecsp.anonymization.SanitizedText;

/** Pattern: Sanitized Channel (ChannelInput) - PAT-21. Every value placed in a prompt carries its origin. */
public sealed interface PromptVariable permits PromptVariable.Trusted, PromptVariable.Candidate {
  String name();

  String text();

  enum TrustedOrigin {
    SYSTEM,
    POSTING,
    JAVA_DERIVED
  }

  /** Template, posting or Java-derived text; never CV-derived. Created outside port only by oracle.LlmRequestFactory (A32). */
  record Trusted(String name, String text, TrustedOrigin origin) implements PromptVariable {
    public Trusted {
      java.util.Objects.requireNonNull(name);
      java.util.Objects.requireNonNull(text);
      java.util.Objects.requireNonNull(origin);
    }

    @Override
    public String toString() {
      return "Trusted[" + name + ", " + origin + ", " + text.length() + " chars]";
    } // J-12
  }

  /** Candidate-derived text; only a SanitizedText minted by PrivacyGate fits (PAT-21 rule 2). */
  record Candidate(String name, SanitizedText value) implements PromptVariable {
    public Candidate {
      java.util.Objects.requireNonNull(name);
      java.util.Objects.requireNonNull(value);
    }

    @Override
    public String text() {
      return value.value();
    }

    @Override
    public String toString() {
      return "Candidate[" + name + "]";
    } // J-12
  }
}
