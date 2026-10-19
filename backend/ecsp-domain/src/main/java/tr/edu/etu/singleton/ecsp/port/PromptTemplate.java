package tr.edu.etu.singleton.ecsp.port;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** A parsed and validated prompt template file (11.3.1). Value object; rules F-4 (names), F-5 and F-7 are re-checked here. */
public record PromptTemplate(
    String promptId,
    int version,
    Stage stage,
    String schemaId,
    String description,
    String system,
    String user,
    Set<String> variables,
    Set<String> candidateVariables) {

  public static final Pattern PROMPT_ID = Pattern.compile("[a-z][a-z0-9-]{0,63}");
  public static final Pattern VARIABLE = Pattern.compile("[a-z][a-z0-9_]{0,39}");

  public PromptTemplate {
    Objects.requireNonNull(stage);
    Objects.requireNonNull(description);
    Objects.requireNonNull(system);
    Objects.requireNonNull(user);
    if (promptId == null || !PROMPT_ID.matcher(promptId).matches())
      throw invalid(promptId, version, "id");
    if (version < 1) throw invalid(promptId, version, "version");
    if (!(promptId + ".v" + version).equals(schemaId))
      throw invalid(promptId, version, "schema id");
    if (system.isBlank() || user.isBlank()) throw invalid(promptId, version, "empty section");
    variables = Collections.unmodifiableSet(new LinkedHashSet<>(variables));
    candidateVariables = Collections.unmodifiableSet(new LinkedHashSet<>(candidateVariables));
    if (variables.isEmpty() || !variables.stream().allMatch(v -> VARIABLE.matcher(v).matches()))
      throw invalid(promptId, version, "variables");
    if (!variables.containsAll(candidateVariables))
      throw invalid(promptId, version, "candidate_variables");
    Set<String> inSystem = placeholders(system), inUser = placeholders(user);
    Set<String> used = new LinkedHashSet<>(inSystem);
    used.addAll(inUser);
    if (!used.equals(variables))
      throw invalid(promptId, version, "placeholders differ from variables");
    if (candidateVariables.stream().anyMatch(inSystem::contains))
      throw invalid(promptId, version, "candidate variable in system section");
    if (!inSystem.isEmpty())
      throw invalid(promptId, version, "placeholder in system section (static cached prefix, F-7)");
    if (count(system + "\n" + user, "{{") != countPlaceholders(system) + countPlaceholders(user))
      throw invalid(promptId, version, "malformed placeholder");
  }

  /** "skill-extraction.v1" (log and system-info form). */
  public String displayName() {
    return promptId + ".v" + version;
  }

  private static Set<String> placeholders(String text) {
    Set<String> names = new LinkedHashSet<>();
    Matcher m = PromptRenderer.PLACEHOLDER.matcher(text);
    while (m.find()) names.add(m.group(1));
    return names;
  }

  private static int countPlaceholders(String text) {
    Matcher m = PromptRenderer.PLACEHOLDER.matcher(text);
    int n = 0;
    while (m.find()) n++;
    return n;
  }

  private static int count(String text, String token) {
    int n = 0;
    for (int i = text.indexOf(token); i >= 0; i = text.indexOf(token, i + token.length())) n++;
    return n;
  }

  private static IllegalStateException invalid(String id, int version, String detail) {
    return new IllegalStateException("ERR-PROMPT-INVALID " + id + ".v" + version + ": " + detail);
  }
}
