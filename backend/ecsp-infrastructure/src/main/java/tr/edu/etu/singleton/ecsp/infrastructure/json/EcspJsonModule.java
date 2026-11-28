package tr.edu.etu.singleton.ecsp.infrastructure.json;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.ToLongFunction;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;

/** JS-3, JS-4: id unwrapping, millisecond instants, YearMonth text. */
final class EcspJsonModule extends SimpleModule {
  private static final DateTimeFormatter MILLIS =
      DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
          .withZone(ZoneOffset.UTC);

  EcspJsonModule() {
    super("ecsp-persistence");
    longId(PostingId.class, PostingId::value, PostingId::new);
    longId(ApplicationId.class, ApplicationId::value, ApplicationId::new);
    longId(RunId.class, RunId::value, RunId::new);
    text(JobId.class, id -> id.value().toString(), JobId::parse);
    text(Instant.class, EcspJsonModule::formatInstant, EcspJsonModule::parseInstant);
    text(YearMonth.class, YearMonth::toString, YearMonth::parse);
  }

  private <T> void longId(Class<T> type, ToLongFunction<T> value, LongFunction<T> factory) {
    addSerializer(
        type,
        new StdSerializer<T>(type) {
          @Override
          public void serialize(T id, JsonGenerator g, SerializationContext ctxt) {
            g.writeNumber(value.applyAsLong(id));
          }
        });
    addDeserializer(
        type,
        new StdDeserializer<T>(type) {
          @Override
          public T deserialize(JsonParser p, DeserializationContext ctxt) {
            if (!p.hasToken(JsonToken.VALUE_NUMBER_INT))
              throw new IllegalArgumentException("ERR-INVARIANT json: id must be an integer");
            return factory.apply(p.getLongValue());
          }
        });
  }

  private <T> void text(Class<T> type, Function<T, String> format, Function<String, T> parse) {
    addSerializer(
        type,
        new StdSerializer<T>(type) {
          @Override
          public void serialize(T v, JsonGenerator g, SerializationContext ctxt) {
            g.writeString(format.apply(v));
          }
        });
    addDeserializer(
        type,
        new StdDeserializer<T>(type) {
          @Override
          public T deserialize(JsonParser p, DeserializationContext ctxt) {
            if (!p.hasToken(JsonToken.VALUE_STRING))
              throw new IllegalArgumentException("ERR-INVARIANT json: string expected");
            return parse.apply(p.getString());
          }
        });
  }

  private static String formatInstant(Instant t) {
    if (t.getNano() % 1_000_000 != 0)
      throw new IllegalArgumentException("ERR-INVARIANT json: sub-millisecond instant (R-DM-7)");
    return MILLIS.format(t);
  }

  private static Instant parseInstant(String text) {
    Instant t = Instant.parse(text);
    if (!formatInstant(t).equals(text))
      throw new IllegalArgumentException("ERR-INVARIANT json: non-canonical instant");
    return t;
  }
}
