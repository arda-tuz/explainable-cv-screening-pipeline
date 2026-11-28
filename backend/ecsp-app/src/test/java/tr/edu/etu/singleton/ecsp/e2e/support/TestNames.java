package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.Locale;
import java.util.UUID;

/** Unique names for test-owned data (ST-2). Not pattern code. */
public final class TestNames {
  private TestNames() {}

  /** 8 lower-case hex characters of a random UUID. */
  public static String unique() {
    return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toLowerCase(Locale.ROOT);
  }
}
