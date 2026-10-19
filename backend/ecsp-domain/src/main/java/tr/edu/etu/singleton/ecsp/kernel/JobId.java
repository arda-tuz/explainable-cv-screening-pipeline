package tr.edu.etu.singleton.ecsp.kernel;

import java.util.UUID;
import java.util.regex.Pattern;

public record JobId(UUID value) {
  private static final Pattern CANONICAL =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  public JobId {
    Invariants.notNull(value, "JobId.value");
  }

  /** Canonical lower-case 36-char form only (the path parameter of GET /api/jobs/{jobId}). */
  public static JobId parse(String text) {
    Invariants.matches(text, CANONICAL, "JobId.text");
    return new JobId(UUID.fromString(text));
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
