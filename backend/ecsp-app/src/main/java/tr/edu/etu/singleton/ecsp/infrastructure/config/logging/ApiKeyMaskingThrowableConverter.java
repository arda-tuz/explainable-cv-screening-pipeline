package tr.edu.etu.singleton.ecsp.infrastructure.config.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;

/** Logback conversion word %maskedEx: Boot's throwable rendering with the key mask. Not pattern code. */
public final class ApiKeyMaskingThrowableConverter
    extends ch.qos.logback.classic.pattern.ExtendedThrowableProxyConverter {
  @Override
  public String convert(ILoggingEvent event) {
    return ApiKeyMask.mask(super.convert(event));
  }
}
