package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.Objects;
import tools.jackson.databind.JsonNode;

/**
 * Answer of {@code POST .../screenings} or {@code .../rescorings}: the HTTP status, the job id (null when no job was
 * created) and the body ({@code JobViewDto} on 202, a problem detail otherwise). Not pattern code.
 */
public record JobRef(int status, String jobId, JsonNode body) {
  public JobRef {
    Objects.requireNonNull(body);
  }
}
