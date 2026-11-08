package tr.edu.etu.singleton.ecsp.oracle;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.kernel.Decimals;

/** Minimal deterministic JSON writer for prompt inputs (not a pattern participant). Package-private. */
final class PromptJson {

  private final StringBuilder sb = new StringBuilder("{");
  private int fields;

  private PromptJson() {}

  static PromptJson object() {
    return new PromptJson();
  }

  PromptJson str(String key, String value) {
    return raw(key, quote(value));
  }

  PromptJson num(String key, long value) {
    return raw(key, Long.toString(value));
  }

  PromptJson num(String key, double value) {
    return raw(key, decimal(value));
  }

  PromptJson bool(String key, boolean value) {
    return raw(key, Boolean.toString(value));
  }

  PromptJson strs(String key, List<String> values) {
    return raw(
        key, values.stream().map(PromptJson::quote).collect(Collectors.joining(",", "[", "]")));
  }

  PromptJson raw(String key, String json) {
    if (fields++ > 0) sb.append(',');
    sb.append(quote(key)).append(':').append(json);
    return this;
  }

  String build() {
    return sb + "}";
  }

  static String array(List<String> elements) {
    return elements.isEmpty()
        ? "[]"
        : elements.stream().collect(Collectors.joining(",\n  ", "[\n  ", "\n]"));
  }

  /** One decimal, HALF_UP (kernel.Decimals), no trailing zeros: 28.0 -> "28", 3.75 -> "3.8", 0.0 -> "0". */
  static String decimal(double value) {
    return BigDecimal.valueOf(Decimals.round1(value)).stripTrailingZeros().toPlainString();
  }

  static String quote(String s) {
    StringBuilder out = new StringBuilder(s.length() + 2).append('"');
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        case '<' -> out.append("\\u003c");
        case '>' -> out.append("\\u003e");
        case '\u2028' -> out.append("\\u2028");
        case '\u2029' -> out.append("\\u2029");
        default -> {
          if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
          else out.append(c);
        }
      }
    }
    return out.append('"').toString();
  }
}
