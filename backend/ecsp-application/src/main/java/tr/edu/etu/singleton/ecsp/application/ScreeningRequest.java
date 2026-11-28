package tr.edu.etu.singleton.ecsp.application;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;

/** POST /api/postings/{postingId}/screenings body. applicationIds null = all pending (DEC-APP-04). */
public record ScreeningRequest(List<ApplicationId> applicationIds /* nullable */) {
  public ScreeningRequest {
    applicationIds = applicationIds == null ? null : List.copyOf(applicationIds);
  }

  public static ScreeningRequest allPending() {
    return new ScreeningRequest(null);
  }

  public static ScreeningRequest of(ApplicationId id) {
    return new ScreeningRequest(List.of(id));
  }

  /** The explicit list without duplicates (first occurrence kept); empty when the request means "all pending". */
  public Optional<List<ApplicationId>> explicitIds() {
    return applicationIds == null
        ? Optional.empty()
        : Optional.of(List.copyOf(new LinkedHashSet<>(applicationIds)));
  }
}
