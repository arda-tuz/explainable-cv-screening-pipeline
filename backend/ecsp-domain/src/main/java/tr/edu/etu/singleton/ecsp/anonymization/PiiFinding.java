package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Sanitized Channel (finding) - PAT-21. Rule id, category, keyed finding key and UTF-16 offsets into the
 * scanned (normalized) text and the detectors that found it (RULES for the guard tree and the receipt, NER
 * with their score for the gate's NER re-run); never the matched text. key = ruleId + ":" + hmacHex(fold(matched text)).
 */
public record PiiFinding(
    String ruleId,
    TokenType type,
    String key,
    boolean hard,
    int start,
    int end,
    List<DetectorProvenance> detectors) {

  public static final Pattern KEY = Pattern.compile("[a-z0-9-]{1,64}:[0-9a-f]{64}");

  public PiiFinding {
    Objects.requireNonNull(ruleId);
    Objects.requireNonNull(type);
    Objects.requireNonNull(key);
    if (!KEY.matcher(key).matches() || !key.startsWith(ruleId + ":"))
      throw new IllegalArgumentException("ERR-ANON-FINDING-KEY");
    if (start < 0 || end < start) throw new IllegalArgumentException("ERR-ANON-FINDING-OFFSETS");
    detectors = List.copyOf(detectors);
  }
}
