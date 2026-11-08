package patterns.verifiedoracle;

/** Pattern: Verified Oracle (raw answer) - PAT-20. Payload is structurally valid but not yet trusted. */
public record RawAnswer(String payload, Attempt attempt) { }
