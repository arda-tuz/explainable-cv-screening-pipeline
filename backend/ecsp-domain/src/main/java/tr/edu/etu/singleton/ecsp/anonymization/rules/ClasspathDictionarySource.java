package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** JDK-only reader of ecsp-domain/src/main/resources/anonymization/*.txt (no library adaptee, so not an Adapter). */
public final class ClasspathDictionarySource implements DictionarySource {
  private static final String ROOT = "anonymization/";
  private final ClassLoader loader;

  private ClasspathDictionarySource(ClassLoader loader) {
    this.loader = loader;
  }

  public static ClasspathDictionarySource standard() {
    return new ClasspathDictionarySource(ClasspathDictionarySource.class.getClassLoader());
  }

  @Override
  public List<String> lines(String resourceName) {
    try (InputStream in = loader.getResourceAsStream(ROOT + resourceName)) {
      if (in == null)
        throw new IllegalStateException("ERR-ANON-DICTIONARY-MISSING: " + resourceName);
      try (BufferedReader r =
          new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
        return r.lines().toList();
      }
    } catch (IOException e) {
      throw new UncheckedIOException("ERR-ANON-DICTIONARY-UNREADABLE: " + resourceName, e);
    }
  }
}
