package tr.edu.etu.singleton.ecsp.infrastructure.config.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;

/** Logback conversion words %m, %msg, %message with the key mask (plain-text profiles). Not pattern code. */
public final class ApiKeyMaskingConverter extends ch.qos.logback.classic.pattern.MessageConverter {
  @Override
  public String convert(ILoggingEvent event) {
    return ApiKeyMask.mask(super.convert(event));
  }
}
