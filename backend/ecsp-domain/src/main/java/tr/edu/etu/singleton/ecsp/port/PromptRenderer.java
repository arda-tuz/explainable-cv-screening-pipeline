package tr.edu.etu.singleton.ecsp.port;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pattern: Sanitized Channel (ChannelBuilder) - PAT-21. Strict single-pass {{snake_case}} renderer; sole constructor of RenderedPrompt. */
public final class PromptRenderer {

  /** Placeholder syntax of 11.3.1 (no spaces inside the braces). */
  public static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([a-z][a-z0-9_]{0,39})}}");

  /** Any tag-like sequence on one line: {@code <name>, </name>, <name attr="..">, <name/>}. */
  private static final Pattern TAG_LIKE =
      Pattern.compile("<\\s*/?\\s*[A-Za-z][A-Za-z0-9_.:-]{0,40}(?:\\s[^<>\\n]{0,200})?\\s*/?\\s*>");

  public RenderedPrompt render(PromptTemplate template, List<PromptVariable> variables) {
    Objects.requireNonNull(template);
    Map<String, PromptVariable> byName = new LinkedHashMap<>();
    for (PromptVariable v : variables) {
      Objects.requireNonNull(v);
      if (!template.variables().contains(v.name()))
        throw error(template, "undeclared variable " + v.name()); // RR-1
      if (byName.putIfAbsent(v.name(), v) != null)
        throw error(template, "duplicate variable " + v.name());
      boolean candidate = v instanceof PromptVariable.Candidate; // RR-2
      if (candidate != template.candidateVariables().contains(v.name()))
        throw error(template, "origin mismatch for " + v.name());
    }
    if (!byName.keySet().equals(template.variables())) throw error(template, "missing variables");
    String system = substitute(template, template.system(), byName, false);
    String user = substitute(template, template.user(), byName, true);
    return new RenderedPrompt(system, user, List.copyOf(byName.values()));
  }

  /** RR-5: defuses tag-like sequences ({@code '<'} -> U+2039, {@code '>'} -> U+203A). Idempotent. Public: the request factory and
   *  the evidence matcher must see exactly the string that is sent (DEC-STG-05). */
  public static String neutralize(String text) {
    Matcher m = TAG_LIKE.matcher(text);
    if (!m.find()) return text;
    StringBuilder out = new StringBuilder(text.length());
    do {
      m.appendReplacement(
          out, Matcher.quoteReplacement(m.group().replace('<', '\u2039').replace('>', '\u203A')));
    } while (m.find());
    m.appendTail(out);
    return out.toString();
  }

  private static String substitute(
      PromptTemplate t, String section, Map<String, PromptVariable> vars, boolean userSection) {
    Matcher m = PLACEHOLDER.matcher(section);
    StringBuilder out = new StringBuilder(section.length() + 4096);
    while (m.find()) {
      PromptVariable v = vars.get(m.group(1)); // present: name sets are equal (RR-1, F-7)
      if (!userSection && v instanceof PromptVariable.Candidate)
        throw error(t, "candidate variable in system section");
      String value =
          switch (v) {
            case PromptVariable.Candidate c -> neutralize(c.text());
            case PromptVariable.Trusted tr
                when tr.origin() == PromptVariable.TrustedOrigin.POSTING ->
                neutralize(tr.text());
            case PromptVariable.Trusted tr -> tr.text();
          };
      m.appendReplacement(out, Matcher.quoteReplacement(value)); // RR-4: never re-scanned
    }
    m.appendTail(out);
    return out.toString();
  }

  private static IllegalStateException error(PromptTemplate t, String detail) {
    return new IllegalStateException("ERR-PROMPT-RENDER " + t.displayName() + ": " + detail);
  }
}
