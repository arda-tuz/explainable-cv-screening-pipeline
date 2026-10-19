package tr.edu.etu.singleton.ecsp.api;

import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

/** Path id parsing (DEC-API-07). The display form APP-000042 is never accepted. */
final class ApiIds {
  private static final Pattern NUMERIC = Pattern.compile("[1-9][0-9]{0,17}");

  private ApiIds() {}

  static PostingId posting(String raw) {
    return new PostingId(number("postingId", raw));
  }

  static ApplicationId application(String raw) {
    return new ApplicationId(number("applicationId", raw));
  }

  static JobId job(String raw) {
    try {
      return JobId.parse(raw); // canonical lower-case only (5.2.3)
    } catch (IllegalArgumentException e) {
      throw new ApiParameterException("jobId");
    }
  }

  private static long number(String name, String raw) {
    if (raw == null || !NUMERIC.matcher(raw).matches()) throw new ApiParameterException(name);
    return Long.parseLong(raw);
  }
}
