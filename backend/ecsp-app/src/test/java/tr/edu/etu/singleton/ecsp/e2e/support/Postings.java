package tr.edu.etu.singleton.ecsp.e2e.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** Loads {@code data/postings/Pnn.json} (18.10.2) as a {@link PostingRequest}. Not pattern code. */
public final class Postings {
  private Postings() {}

  public static PostingRequest load(String id) {
    JsonNode p;
    try {
      p =
          FakeClaudeTransformer.MAPPER.readTree(
              Files.readString(Samples.dataDir().resolve("postings").resolve(id + ".json")));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    List<PostingRequest.Requirement> requirements = new ArrayList<>();
    for (JsonNode r : p.path("requirements"))
      requirements.add(
          new PostingRequest.Requirement(
              r.path("id").isString() ? r.path("id").asString() : null,
              r.path("text").asString(),
              r.path("kind").asString()));
    return new PostingRequest(
        p.path("title").asString(),
        p.path("description").asString(""),
        p.path("minYearsExperience").asDouble(0),
        requirements);
  }
}
