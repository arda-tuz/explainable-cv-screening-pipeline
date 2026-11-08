package tr.edu.etu.singleton.ecsp.pipeline;

import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;

/** A review condition raised during a run: the reason (persisted as application status input) and a code-like detail (never text). */
public record ReviewFlag(ReviewReason reason, String detail) {
  /** Detail vocabulary: upper-case codes (NAME_NOT_FOUND, ERR-PII-BLOCKED) or rule ids (email.strict); never CV text. */
  public static final Pattern DETAIL = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:-]{0,79}");

  public ReviewFlag {
    Invariants.notNull(reason, "ReviewFlag.reason");
    Invariants.matches(detail, DETAIL, "ReviewFlag.detail");
  }
}
