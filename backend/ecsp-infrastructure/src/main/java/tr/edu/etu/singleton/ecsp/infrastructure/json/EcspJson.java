package tr.edu.etu.singleton.ecsp.infrastructure.json;

import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.profile.MementoState;

/** The one JsonMapper configuration of every persisted JSON document (5.10 JS-1..JS-10). Not a pattern participant. */
public final class EcspJson {
  private static final JsonMapper MAPPER =
      JsonMapper.builder()
          .disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY) // M-1
          .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES) // M-2
          .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
          .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS) // M-4
          .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING) // M-3
          .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
          .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN) // M-4
          .addMixIn(StrategyParameters.class, StrategyParametersMixin.class) // M-8
          .addMixIn(MementoState.class, MementoStateMixin.class) // M-9
          .addModule(new EcspJsonModule()) // M-7
          .build();

  private static final System.Logger LOG = System.getLogger(EcspJson.class.getName());

  private EcspJson() {}

  /** Immutable and thread-safe; shared by MementoStateJson and DomainJson (one configuration, one output format). */
  public static JsonMapper mapper() {
    return MAPPER;
  }

  /** DEC-DB-12: the target type and the exception CLASS only; Jackson messages quote the stored text. */
  static void logDecodeFailure(String target, RuntimeException e) {
    LOG.log(
        System.Logger.Level.WARNING,
        "event=json.decode.failed target={0} exception={1}",
        target,
        e.getClass().getName());
  }
}
