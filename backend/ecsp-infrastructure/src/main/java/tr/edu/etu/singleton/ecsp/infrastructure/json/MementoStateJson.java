package tr.edu.etu.singleton.ecsp.infrastructure.json;

import java.util.Objects;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.profile.MementoState;

/**
 * Pattern: Adapter (Adapter) - PAT-07. Target: the persisted text of profile.MementoState (DEC-PAT-17); Adaptee: Jackson 3.
 * Used only by infrastructure.persistence (JpaHistoryRepository, StoredTrail); ArchUnit A20 allows MementoState here.
 */
public final class MementoStateJson {
  public static final int FORMAT_VERSION = 1;
  public static final String CORRUPT = "ERR-MEMENTO-CORRUPT";
  private static final String PREFIX = "{\"formatVersion\":" + FORMAT_VERSION + ",";

  private final ObjectWriter writer;
  private final ObjectReader reader;

  public MementoStateJson() { // section 3.5.4: new MementoStateJson()
    JsonMapper mapper = EcspJson.mapper();
    this.writer =
        mapper.writerFor(
            MementoState.class); // declared base type: the "kind" discriminator is always written
    this.reader = mapper.readerFor(MementoState.class);
  }

  /** Compact enveloped JSON, e.g. {"formatVersion":1,"kind":"FULL","before":"SCORING",...} (5.10 example 2). */
  public String write(MementoState state) {
    String json = writer.writeValueAsString(Objects.requireNonNull(state));
    return PREFIX + json.substring(1); // json starts with '{' and has at least "kind"
  }

  /** Throws IllegalStateException(CORRUPT) for any defect; the cause is never chained (DEC-DB-12). */
  public MementoState read(String stored) {
    if (stored == null || !stored.startsWith(PREFIX)) throw new IllegalStateException(CORRUPT);
    try {
      return reader.readValue("{" + stored.substring(PREFIX.length()));
    } catch (RuntimeException e) { // JacksonException, invariant violations (JS-10)
      EcspJson.logDecodeFailure("MementoState", e); // class name only (DEC-DB-12)
      throw new IllegalStateException(CORRUPT);
    }
  }
}
