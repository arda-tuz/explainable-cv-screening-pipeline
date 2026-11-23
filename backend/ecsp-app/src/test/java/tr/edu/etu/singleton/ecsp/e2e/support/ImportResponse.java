package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.Objects;
import tools.jackson.databind.JsonNode;

/**
 * Answer of {@code POST /api/postings/{id}/applications}: the HTTP status and the body ({@code ImportResultDto} on
 * 200, a problem detail otherwise). Not pattern code.
 */
public record ImportResponse(int status, JsonNode body) {
  public ImportResponse {
    Objects.requireNonNull(body);
  }
}
