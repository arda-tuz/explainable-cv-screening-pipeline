package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Folded name variants carried by AnonymizationInput.nameVariants(). Syntax (one variant = one string):
 * words separated by one space; a word ending in ',' is followed by optional spaces (reversed form "smith, jose");
 * a one-letter word ending in '.' is an initial matched with an optional dot ("j. smith"). A variant without a
 * space is a single token (ambiguity-gated by CandidateNameRule). Handles are derived, never stored.
 */
public final class NameVariants {

  public static final int MIN_HANDLE_CHARS = 5;

  private NameVariants() {}

  public static Set<String> of(NameProfile profile) {
    Set<String> v = new LinkedHashSet<>();
    if (!profile.isEmpty()) {
      List<String> all = profile.tokens().stream().map(TextFold::fold).toList();
      List<String> t = profile.countedTokens();
      v.add(String.join(" ", all));
      if (t.size() >= 2) {
        String first = t.get(0), last = t.get(t.size() - 1);
        v.add(last + ", " + String.join(" ", t.subList(0, t.size() - 1)));
        v.add(first + " " + last);
        v.add(first.charAt(0) + ". " + last);
      }
      for (String token : t) addSingle(v, token);
      if (!t.isEmpty()) for (String m : profile.foldedMaidenTokens()) v.add(t.get(0) + " " + m);
    }
    for (String m : profile.foldedMaidenTokens()) addSingle(v, m);
    return v;
  }

  private static void addSingle(Set<String> v, String token) {
    if (token.length() >= 2) v.add(token);
    if (token.contains("-"))
      for (String part : token.split("-")) if (part.length() >= 2) v.add(part);
  }

  /** "jose smith" -> josesmith, jose.smith, jose_smith, jose-smith, the reversed four, jsmith, joses. */
  static List<String> handles(Set<String> variants) {
    Set<String> out = new LinkedHashSet<>();
    for (String v : variants) {
      String[] w = v.split(" ");
      if (w.length != 2 || !w[0].matches("\\p{L}{2,}") || !w[1].matches("\\p{L}{2,}")) continue;
      for (String sep : new String[] {"", ".", "_", "-"}) {
        out.add(w[0] + sep + w[1]);
        out.add(w[1] + sep + w[0]);
      }
      out.add(w[0].charAt(0) + w[1]);
      out.add(w[0] + w[1].charAt(0));
    }
    return new ArrayList<>(out.stream().filter(h -> h.length() >= MIN_HANDLE_CHARS).toList());
  }
}
