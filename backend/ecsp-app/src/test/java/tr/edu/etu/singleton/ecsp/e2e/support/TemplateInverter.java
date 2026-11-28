package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.port.PromptRenderer;
import tr.edu.etu.singleton.ecsp.port.PromptTemplate;

/**
 * DEC-TEST-03: recovers the prompt variables from a rendered user turn by compiling the template's {@code @@USER} text
 * into an anchored regular expression. A trailing corrective paragraph (11.2.3) is cut off first. Not pattern code.
 */
public final class TemplateInverter {
  /** First line of every corrective paragraph ({@code CorrectionText}, 11.2.3). */
  static final String CORRECTION_HEAD = "Your previous answer was rejected for these reasons:";

  private record Inverse(Pattern pattern, List<String> names) {}

  private static final Map<String, Inverse> INVERSES = compileAll();

  private TemplateInverter() {}

  /**
   * Every placeholder of the prompt's v1 user turn mapped to its value in {@code userText}.
   *
   * @throws IllegalStateException {@code fake-claude: user text does not match <id>.v1}
   */
  public static Map<String, String> variables(String promptId, String userText) {
    Inverse inverse = INVERSES.get(promptId);
    if (inverse == null || userText == null) throw mismatch(promptId);
    int cut = userText.lastIndexOf(CORRECTION_HEAD);
    String text = (cut >= 0 ? userText.substring(0, cut) : userText).stripTrailing();
    Matcher m = inverse.pattern().matcher(text);
    if (!m.matches()) throw mismatch(promptId);
    Map<String, String> values = new LinkedHashMap<>();
    for (int i = 0; i < inverse.names().size(); i++)
      values.put(inverse.names().get(i), m.group("v" + (i + 1)));
    return Map.copyOf(values);
  }

  private static Map<String, Inverse> compileAll() {
    Map<String, Inverse> m = new HashMap<>();
    for (String id : StageDetector.PROMPT_IDS)
      m.put(id, compile(FakeClaudeTransformer.PROMPTS.find(id, 1)));
    return Map.copyOf(m);
  }

  /** Literal segments quoted, first occurrence a reluctant named group, later occurrences a back-reference. */
  static Inverse compile(PromptTemplate template) {
    String user = template.user();
    Matcher m = PromptRenderer.PLACEHOLDER.matcher(user);
    StringBuilder regex = new StringBuilder();
    List<String> names = new ArrayList<>();
    int last = 0;
    boolean any = false;
    while (m.find()) {
      if (any && m.start() == last)
        throw new IllegalStateException("fake-claude: ambiguous template " + template.promptId());
      if (m.start() > last) regex.append(Pattern.quote(user.substring(last, m.start())));
      String name = m.group(1);
      int index = names.indexOf(name);
      if (index < 0) {
        names.add(name);
        regex.append("(?<v").append(names.size()).append(">[\\s\\S]*?)");
      } else {
        regex.append("\\k<v").append(index + 1).append('>');
      }
      last = m.end();
      any = true;
    }
    if (last < user.length()) regex.append(Pattern.quote(user.substring(last)));
    return new Inverse(Pattern.compile(regex.toString()), List.copyOf(names));
  }

  private static IllegalStateException mismatch(String promptId) {
    return new IllegalStateException("fake-claude: user text does not match " + promptId + ".v1");
  }
}
