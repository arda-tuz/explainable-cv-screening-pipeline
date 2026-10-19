package tr.edu.etu.singleton.ecsp.infrastructure.config.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

/** Masks contact-data patterns in every string member of a JSON log line and truncates long values. Not pattern code. */
public final class PiiScrubbingMembersCustomizer
    implements StructuredLoggingJsonMembersCustomizer<ILoggingEvent> {
  @Override
  public void customize(JsonWriter.Members<ILoggingEvent> members) {
    members.applyingValueProcessor(JsonWriter.ValueProcessor.of(String.class, PiiScrubber::scrub));
  }
}
