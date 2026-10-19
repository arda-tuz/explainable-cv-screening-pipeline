package tr.edu.etu.singleton.ecsp.kernel;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ApplicationId(long value) {
  private static final Pattern DISPLAY = Pattern.compile("APP-([0-9]{6,18})");

  public ApplicationId {
    Invariants.atLeast(value, 1L, "ApplicationId.value");
  }

  /** "APP-" + at least 6 digits, zero-padded: APP-000042, APP-1234567. The only form shown to users (R-FE-4). */
  public String displayId() {
    return String.format(Locale.ROOT, "APP-%06d", value);
  }

  /** Inverse of displayId(); accepts only the canonical form (APP-0000042 is rejected). */
  public static ApplicationId fromDisplayId(String displayId) {
    Matcher m = DISPLAY.matcher(Invariants.notNull(displayId, "ApplicationId.displayId"));
    Invariants.check(m.matches(), "ApplicationId.displayId", "must match " + DISPLAY.pattern());
    ApplicationId id = new ApplicationId(Long.parseLong(m.group(1)));
    Invariants.check(
        id.displayId().equals(displayId), "ApplicationId.displayId", "must be canonical");
    return id;
  }
}
