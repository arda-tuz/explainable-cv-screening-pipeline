package tr.edu.etu.singleton.ecsp.e2e.support;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import ch.qos.logback.core.read.ListAppender;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.slf4j.LoggerFactory;
import org.slf4j.bridge.SLF4JBridgeHandler;

/**
 * Logback {@code ListAppender} named {@code e2e-capture} on the root logger (18.2.4, 18.11.2 channel 6): the raw events
 * before any layout or mask, so a leak in a message argument, the MDC or a throwable is visible. Not pattern code.
 */
public final class LogCapture {
  static final String NAME = "e2e-capture";

  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  LogCapture() {
    appender.setName(NAME);
  }

  /** Adds the appender to the root logger and starts it (bean init method). */
  public void attach() {
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    appender.setContext(root.getLoggerContext());
    appender.start();
    root.addAppender(appender);
  }

  /** Stops the appender and removes it (bean destroy method). */
  public void detach() {
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    root.detachAppender(appender);
    appender.stop();
  }

  /**
   * Empties the list and re-attaches the appender if Logback was reset in the meantime: every other SpringApplication
   * started in this JVM (StandaloneApp, ConfigurationFailFastTest) re-initialises Logback, which stops and drops the
   * appender of the cached context. Closing such an application also uninstalls the JUL bridge (Spring Boot's
   * LoggingSystem.cleanUp), after which the System.Logger events of the product never reach Logback; it is put back
   * here.
   */
  public void clear() {
    if (!SLF4JBridgeHandler.isInstalled()) {
      SLF4JBridgeHandler.removeHandlersForRootLogger();
      SLF4JBridgeHandler.install();
    }
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    if (root.getAppender(NAME) != appender) {
      appender.setContext(root.getLoggerContext());
      appender.start();
      root.addAppender(appender);
    }
    synchronized (appender) {
      appender.list.clear();
    }
  }

  /** One line per event: logger, raw message, every argument, the MDC and the throwable chain with messages. */
  public Stream<String> rawLines() {
    List<ILoggingEvent> events;
    synchronized (appender) {
      events = new ArrayList<>(appender.list);
    }
    return events.stream().map(LogCapture::raw);
  }

  private static String raw(ILoggingEvent e) {
    StringBuilder b = new StringBuilder();
    b.append(e.getLevel()).append(' ').append(e.getLoggerName()).append(' ').append(e.getMessage());
    Object[] args = e.getArgumentArray();
    if (args != null) for (Object a : args) b.append(" | ").append(a);
    Map<String, String> mdc = e.getMDCPropertyMap();
    if (mdc != null && !mdc.isEmpty()) b.append(" | mdc=").append(mdc);
    for (IThrowableProxy t = e.getThrowableProxy(); t != null; t = t.getCause()) {
      b.append(" | ").append(t.getClassName()).append(": ").append(t.getMessage());
      StackTraceElementProxy[] frames = t.getStackTraceElementProxyArray();
      if (frames != null && frames.length > 0) b.append(" at ").append(frames[0].getSTEAsString());
    }
    return b.toString();
  }
}
