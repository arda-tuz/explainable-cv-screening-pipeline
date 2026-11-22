package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.ArrayList;
import java.util.List;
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

  /** The per-file items in part order. */
  public List<JsonNode> items() {
    List<JsonNode> out = new ArrayList<>();
    for (JsonNode i : body.path("items")) out.add(i);
    return out;
  }

  /** The item of part {@code index} (0-based, part order). */
  public JsonNode item(int index) {
    return items().get(index);
  }

  /** The ids of the created applications in part order. */
  public List<Long> applicationIds() {
    List<Long> ids = new ArrayList<>();
    for (JsonNode i : body.path("items"))
      if (i.path("created").asBoolean(false)) ids.add(i.path("applicationId").asLong());
    return ids;
  }

  /** The single created application id; fails unless exactly one was created. */
  public long onlyApplicationId() {
    List<Long> ids = applicationIds();
    if (ids.size() != 1) throw new AssertionError("expected one created application, got " + ids);
    return ids.get(0);
  }
}
