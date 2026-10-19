package tr.edu.etu.singleton.ecsp.port;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * Pattern: Verified Oracle (Question) - PAT-20; Sanitized Channel (Channel) - PAT-21.
 * One question to the LLM. Built only through of(..) by oracle.LlmRequestFactory; derived only through withCorrection / withMaxTokens.
 */
public record LlmRequest(
    String requestId,
    ApplicationId applicationId,
    Stage stage,
    String promptId,
    int promptVersion,
    RenderedPrompt prompt,
    String schemaId,
    ModelSelection model) {

  public static final String CANONICAL_VERSION = "ecsp-llm-request-v2";
  public static final Set<Stage> LLM_STAGES =
      Collections.unmodifiableSet(
          EnumSet.of(Stage.SKILL_EXTRACTION, Stage.MATCHING, Stage.SCORING, Stage.JUSTIFICATION));
  private static final Pattern PROMPT_ID = Pattern.compile("[a-z][a-z0-9-]{0,63}");
  private static final Pattern SCHEMA_ID =
      Pattern.compile("[a-z][a-z0-9-]{0,63}\\.v[1-9][0-9]{0,3}");

  /** DEC-STG-06 grammar; group 1 = the derivation suffixes (empty, -t1, -c1 or -c1-t1). */
  private static final Pattern REQUEST_ID =
      Pattern.compile(
          "APP-[0-9]{6,}-[a-z][a-z0-9-]{0,63}-v[1-9][0-9]{0,3}-[0-9a-f]{12}((?:-c1)?(?:-t1)?)");

  public LlmRequest {
    Invariants.matches(requestId, REQUEST_ID, "LlmRequest.requestId");
    Invariants.notNull(applicationId, "LlmRequest.applicationId");
    Invariants.notNull(stage, "LlmRequest.stage");
    Invariants.check(
        LLM_STAGES.contains(stage), "LlmRequest.stage", "must be one of the four LLM stages");
    Invariants.matches(promptId, PROMPT_ID, "LlmRequest.promptId");
    Invariants.atLeast(promptVersion, 1, "LlmRequest.promptVersion");
    Invariants.notNull(prompt, "LlmRequest.prompt");
    Invariants.matches(schemaId, SCHEMA_ID, "LlmRequest.schemaId");
    Invariants.notNull(model, "LlmRequest.model");
    Invariants.check(
        requestId.startsWith(
            applicationId.displayId() + "-" + promptId + "-v" + promptVersion + "-"),
        "LlmRequest.requestId",
        "must start with <APP-id>-<promptId>-v<N>- of this request");
  }

  /** The only factory (call shape of PAT-21, 4.27.12). Prompt id, version and schema id come from the template file (11.3.2). */
  public static LlmRequest of(
      ApplicationId applicationId,
      Stage stage,
      PromptTemplate template,
      RenderedPrompt prompt,
      ModelSelection model) {
    String id =
        applicationId.displayId()
            + "-"
            + template.promptId()
            + "-v"
            + template.version()
            + "-"
            + sha256Hex(prompt.renderedText())
                .substring(0, 12); // DEC-STG-06: SHA-256(system + "\n" + user)
    return new LlmRequest(
        id,
        applicationId,
        stage,
        template.promptId(),
        template.version(),
        prompt,
        template.schemaId(),
        model);
  }

  /** PAT-20 rule 4: the single correction. Appends the Java-rendered note (PAT-21 Trusted JAVA_DERIVED); new hash, new cache key. */
  public LlmRequest withCorrection(CorrectionText note) {
    if (!suffixes().isEmpty()) // programming error (DEC-STG-07)
    throw new IllegalStateException(
          "only an original question is corrected, at most once (PAT-20 rule 4)");
    return new LlmRequest(
        requestId + "-c1",
        applicationId,
        stage,
        promptId,
        promptVersion,
        prompt.withAppendedCorrection(note),
        schemaId,
        model);
  }

  /** DEC-PAT-38: the single truncation retry with a larger output budget (clamped by ModelSelection). */
  public LlmRequest withMaxTokens(int maxTokens) {
    if (suffixes().endsWith("-t1"))
      throw new IllegalStateException(
          "a question is re-asked for truncation at most once (DEC-PAT-38)");
    return new LlmRequest(
        requestId + "-t1",
        applicationId,
        stage,
        promptId,
        promptVersion,
        prompt,
        schemaId,
        model.withMaxTokens(maxTokens));
  }

  /** DEC-GW-01: SHA-256 of the canonical text; = response-cache key = LlmCallMetadata.inputHash = llm_request_log.input_hash. */
  public String inputHash() {
    return sha256Hex(
        canonicalText(model, promptId, promptVersion, schemaId, prompt.system(), prompt.user()));
  }

  /** "", "-t1", "-c1" or "-c1-t1"; parsed, never searched with contains (the 12-hex digest may itself start with "c1"). */
  private String suffixes() {
    Matcher m = REQUEST_ID.matcher(requestId);
    if (!m.matches())
      throw new IllegalStateException("unreachable: checked by the compact constructor");
    return m.group(1);
  }

  /** Canonical text: fixed field order, length-prefixed values, so no value can imitate a field boundary. */
  static String canonicalText(
      ModelSelection m,
      String promptId,
      int promptVersion,
      String schemaId,
      String system,
      String user) {
    StringBuilder sb = new StringBuilder(256 + system.length() + user.length());
    sb.append(CANONICAL_VERSION).append('\n');
    field(sb, "provider", m.provider());
    field(sb, "model", m.model());
    field(sb, "effort", m.effort());
    field(sb, "max_tokens", Integer.toString(m.maxTokens()));
    field(sb, "prompt_id", promptId);
    field(sb, "prompt_version", Integer.toString(promptVersion));
    field(sb, "schema_id", schemaId);
    field(sb, "system", system);
    field(sb, "user", user);
    return sb.toString();
  }

  private static void field(StringBuilder sb, String name, String value) {
    sb.append(name).append('=');
    if (value == null) sb.append("-1:");
    else sb.append(value.length()).append(':').append(value); // length in UTF-16 code units
    sb.append('\n');
  }

  /** 64 lower-case hex characters of SHA-256 over the UTF-8 bytes of text. */
  private static String sha256Hex(String text) {
    try {
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(sha.digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(
          "SHA-256 unavailable", e); // every Java SE platform provides it
    }
  }

  /** J-12: ids and sizes only. */
  @Override
  public String toString() {
    return "LlmRequest["
        + requestId
        + ", "
        + stage
        + ", "
        + model.model()
        + ", maxTokens="
        + model.maxTokens()
        + "]";
  }
}
