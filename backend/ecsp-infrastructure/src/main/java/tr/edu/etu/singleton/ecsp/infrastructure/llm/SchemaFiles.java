package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Classpath access to the pinned schema files (DEC-GW-07, DEC-STG-03). Package-private helper; not a pattern participant. */
final class SchemaFiles {
  /** Classpath resource of the lock file (= FilePromptTemplateRepository root "prompts/" + LOCK_FILE). */
  static final String LOCK_RESOURCE = "prompts/prompts.lock";

  private static final Pattern LOCK_LINE =
      Pattern.compile("([0-9a-f]{64})  (\\S+)"); // sha256sum format (11.3.4)
  private static final Pattern ID = Pattern.compile("[a-z][a-z0-9-]{0,63}\\.v[1-9][0-9]{0,3}");

  private SchemaFiles() {}

  /**
   * Schema id -> pinned SHA-256 for every lock line whose path is root + {@code "<id>.schema.json"}, in file order.
   * Blank lines and lines starting with '#' are ignored. Malformed line, duplicate path or no schema line at all ->
   * IllegalStateException("ERR-PROMPT-LOCK ...").
   */
  static Map<String, String> pinnedIds(String root) {
    String text = new String(bytes(LOCK_RESOURCE), StandardCharsets.UTF_8);
    Map<String, String> pins = new LinkedHashMap<>();
    for (String line : text.split("\n")) {
      if (line.isBlank() || line.startsWith("#")) continue;
      Matcher m = LOCK_LINE.matcher(line);
      if (!m.matches())
        throw new IllegalStateException("ERR-PROMPT-LOCK malformed line in " + LOCK_RESOURCE);
      String path = m.group(2);
      if (!path.startsWith(root) || !path.endsWith(".schema.json")) continue; // a prompt file pin
      String id = path.substring(root.length(), path.length() - ".schema.json".length());
      if (!ID.matcher(id).matches())
        throw new IllegalStateException("ERR-PROMPT-LOCK malformed schema id '" + id + "'");
      if (pins.put(id, m.group(1)) != null)
        throw new IllegalStateException("ERR-PROMPT-LOCK duplicate entry " + path);
    }
    if (pins.isEmpty())
      throw new IllegalStateException(
          "ERR-PROMPT-LOCK " + LOCK_RESOURCE + " pins no schema under " + root);
    return Collections.unmodifiableMap(pins);
  }

  /** The bytes of root + id + ".schema.json", verified against the pin; missing file or other digest -> ERR-PROMPT-LOCK. */
  static byte[] verifiedSchemaBytes(String root, String id, String pinnedSha256) {
    String path = root + id + ".schema.json";
    byte[] b = bytes(path);
    if (!pinnedSha256.equals(sha256Hex(b)))
      throw new IllegalStateException(
          "ERR-PROMPT-LOCK " + path + " is not pinned or differs from its pin");
    return b;
  }

  private static byte[] bytes(String resource) {
    try (InputStream in = SchemaFiles.class.getClassLoader().getResourceAsStream(resource)) {
      if (in == null)
        throw new IllegalStateException(
            "ERR-PROMPT-LOCK classpath resource " + resource + " not found");
      return in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException("cannot read " + resource, e);
    }
  }

  private static String sha256Hex(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 unavailable", e);
    }
  }
}
