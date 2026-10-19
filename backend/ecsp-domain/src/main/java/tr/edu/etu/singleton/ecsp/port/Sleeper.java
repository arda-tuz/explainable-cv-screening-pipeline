package tr.edu.etu.singleton.ecsp.port;

import java.time.Duration;

/** Injected waiting (J-6). */
@FunctionalInterface
public interface Sleeper {
  Sleeper SYSTEM = Thread::sleep; // resolves to Thread.sleep(Duration) (Java 19+)

  void sleep(Duration duration) throws InterruptedException;
}
