package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.port.PromptTemplate;
import tr.edu.etu.singleton.ecsp.port.PromptTemplateRepository;

/**
 * Port implementation over JDK classpath resources with a hand-written front-matter parser (not an Adapter: there is
 * no library adaptee, 4.11). Thread-safe; parsed templates are memoized.
 */
public final class FilePromptTemplateRepository implements PromptTemplateRepository {

  public static final String SCHEMA_ROOT = "schemas/";
  public static final String LOCK_FILE = "prompts.lock";
  private static final List<String> KEYS =
      List.of(
          "id", "version", "stage", "schema", "variables", "candidate_variables", "description");
  private static final Set<Stage> LLM_STAGES =
      EnumSet.of(Stage.SKILL_EXTRACTION, Stage.MATCHING, Stage.SCORING, Stage.JUSTIFICATION);
  private static final Pattern FM_LINE = Pattern.compile("([a-z_]+): (.*)");
  private static final Pattern LIST = Pattern.compile("\\[(.*)]");
  private static final Pattern LOCK_LINE = Pattern.compile("([0-9a-f]{64})  (\\S+)");

  private final String root;
  private final ClassLoader loader = FilePromptTemplateRepository.class.getClassLoader();
  private final Map<String, String> lock; // resource path -> SHA-256 hex
  private final Map<String, PromptTemplate> cache = new ConcurrentHashMap<>();

  /** @param classpathRoot "prompts/" (EcspAssembly.PROMPT_ROOT); the lock file is read immediately (fail fast). */
  public FilePromptTemplateRepository(String classpathRoot) {
    if (classpathRoot == null || !classpathRoot.endsWith("/"))
      throw new IllegalArgumentException("ERR-PROMPT-INVALID classpath root must end with '/'");
    this.root = classpathRoot;
    this.lock = readLock();
  }

  @Override
  public PromptTemplate find(String promptId, int version) {
    return cache.computeIfAbsent(promptId + ".v" + version, key -> load(promptId, version));
  }

  private PromptTemplate load(String promptId, int version) {
    String file = promptId + ".v" + version + ".prompt.md";
    byte[] bytes =
        read(root + file)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "ERR-PROMPT-NOT-FOUND prompt " + promptId + " v" + version + " not found"));
    checkLock(root + file, bytes);
    String schemaPath = SCHEMA_ROOT + promptId + ".v" + version + ".schema.json";
    checkLock(
        schemaPath,
        read(schemaPath)
            .orElseThrow(() -> invalid(file, "schema file " + schemaPath + " missing")));

    String text = decodeStrict(file, bytes);
    if (text.startsWith("\uFEFF") || text.indexOf('\r') >= 0)
      throw invalid(file, "BOM or CR"); // F-1
    List<String> lines = Arrays.asList(text.split("\n", -1));
    if (!lines.get(0).equals("---")) throw invalid(file, "missing front matter"); // F-2
    int close = lines.subList(1, lines.size()).indexOf("---") + 1;
    if (close == 0) throw invalid(file, "unterminated front matter");

    Map<String, String> fm = new HashMap<>(); // F-3
    for (String line : lines.subList(1, close)) {
      if (line.isBlank() || line.startsWith("#")) continue;
      Matcher m = FM_LINE.matcher(line);
      if (!m.matches() || !KEYS.contains(m.group(1))) throw invalid(file, "front matter line");
      if (fm.put(m.group(1), unquote(m.group(2).strip())) != null)
        throw invalid(file, "duplicate key " + m.group(1));
    }
    if (!fm.keySet().containsAll(KEYS)) throw invalid(file, "front matter keys");

    if (!fm.get("id").equals(promptId)) throw invalid(file, "id differs from file name"); // F-4
    if (!fm.get("version").equals(Integer.toString(version)))
      throw invalid(file, "version differs from file name");
    Stage stage =
        LLM_STAGES.stream()
            .filter(s -> s.name().equals(fm.get("stage")))
            .findFirst()
            .orElseThrow(() -> invalid(file, "stage"));
    String description = fm.get("description");
    if (description.isBlank()) throw invalid(file, "description");
    Set<String> variables = names(file, fm.get("variables")); // F-5
    Set<String> candidates = names(file, fm.get("candidate_variables"));

    List<String> body = lines.subList(close + 1, lines.size()); // F-6
    int sys = body.indexOf("@@SYSTEM"), usr = body.indexOf("@@USER");
    if (sys < 0
        || usr < sys
        || body.lastIndexOf("@@SYSTEM") != sys
        || body.lastIndexOf("@@USER") != usr) throw invalid(file, "section markers");
    for (int i = 0; i < sys; i++)
      if (!body.get(i).isBlank()) throw invalid(file, "text before @@SYSTEM");
    for (String l : body)
      if (l.startsWith("@@") && !l.equals("@@SYSTEM") && !l.equals("@@USER"))
        throw invalid(file, "unknown marker");
    String system = withoutTrailingEmptyLines(body.subList(sys + 1, usr));
    String user = withoutTrailingEmptyLines(body.subList(usr + 1, body.size()));

    return new PromptTemplate(
        promptId,
        version,
        stage,
        fm.get("schema"),
        description, // F-7 in the record
        system,
        user,
        variables,
        candidates);
  }

  private Map<String, String> readLock() {
    byte[] bytes =
        read(root + LOCK_FILE)
            .orElseThrow(
                () ->
                    new IllegalStateException("ERR-PROMPT-LOCK " + root + LOCK_FILE + " missing"));
    Map<String, String> pins = new HashMap<>();
    for (String line : decodeStrict(LOCK_FILE, bytes).split("\n")) {
      if (line.isBlank() || line.startsWith("#")) continue;
      Matcher m = LOCK_LINE.matcher(line);
      if (!m.matches())
        throw new IllegalStateException("ERR-PROMPT-LOCK malformed line in " + LOCK_FILE);
      if (pins.put(m.group(2), m.group(1)) != null)
        throw new IllegalStateException("ERR-PROMPT-LOCK duplicate entry " + m.group(2));
    }
    return Map.copyOf(pins);
  }

  private void checkLock(String path, byte[] bytes) { // F-8
    String pinned = lock.get(path);
    if (pinned == null || !pinned.equals(sha256Hex(bytes)))
      throw new IllegalStateException(
          "ERR-PROMPT-LOCK " + path + " is not pinned or differs from its pin");
  }

  private Optional<byte[]> read(String path) {
    try (InputStream in = loader.getResourceAsStream(path)) {
      return in == null ? Optional.empty() : Optional.of(in.readAllBytes());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Set<String> names(String file, String value) {
    Matcher m = LIST.matcher(value);
    if (!m.matches()) throw invalid(file, "list expected");
    Set<String> names = new LinkedHashSet<>();
    if (m.group(1).isBlank()) return names;
    for (String raw : m.group(1).split(",")) {
      String n = raw.strip();
      if (!PromptTemplate.VARIABLE.matcher(n).matches() || !names.add(n))
        throw invalid(file, "variable name " + n);
    }
    return names;
  }

  private static String unquote(String v) {
    return v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")
        ? v.substring(1, v.length() - 1)
        : v;
  }

  private static String withoutTrailingEmptyLines(List<String> lines) {
    int end = lines.size();
    while (end > 0 && lines.get(end - 1).isEmpty()) end--;
    return String.join("\n", lines.subList(0, end));
  }

  private static String decodeStrict(String file, byte[] bytes) {
    try {
      return StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString();
    } catch (CharacterCodingException e) {
      throw invalid(file, "not UTF-8");
    }
  }

  private static String sha256Hex(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(
          "SHA-256 unavailable", e); // every Java SE runtime provides it
    }
  }

  private static IllegalStateException invalid(String file, String detail) {
    return new IllegalStateException("ERR-PROMPT-INVALID " + file + ": " + detail);
  }
}
