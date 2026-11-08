package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Span;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextNormalizer;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Single pass, left to right, over the accepted (non-overlapping, ascending) spans of the normalized text; the result
 * is normalized again (fixed point). It records where every token landed and an offset map from the normalized input
 * to the output, so the redaction spans of the review (9.22.9) point at the tokens exactly and survive a CONFIRM.
 */
final class Redactor {

  private static final Pattern ADDRESS_GAP = Pattern.compile("[ \\t]{0,3},?[ \\t]{0,3}");

  /** Where one token sits in the output; adjacent [ADDRESS] spans share one TokenRange (merged token). */
  record TokenRange(int start, int end) {}

  /**
   * text: redacted and normalized; counts: per type of accepted span (merged addresses still counted);
   * tokens.get(i): the TokenRange of accepted span i, or null for a neutral word or a removal;
   * offsets[k]: output offset of normalized offset k (k = 0..n); inside a replaced span: the token start.
   */
  record Redaction(
      String text, Map<TokenType, Integer> counts, List<TokenRange> tokens, int[] offsets) {}

  private Redactor() {}

  static Redaction redact(String normalized, List<Span> accepted) {
    StringBuilder out = new StringBuilder(normalized.length());
    int[] offsets = new int[normalized.length() + 1];
    EnumMap<TokenType, Integer> counts = new EnumMap<>(TokenType.class);
    List<TokenRange> tokens = new ArrayList<>(accepted.size());
    int pos = 0;
    TokenRange lastAddress = null;
    for (int i = 0; i < accepted.size(); i++) {
      Span s = accepted.get(i);
      String gap = normalized.substring(pos, s.start());
      int end = s.end();
      RedactionAction action = RedactionAction.forSpan(s, normalized);
      boolean merge =
          s.type() == TokenType.ADDRESS
              && lastAddress != null
              && lastAddress.end() == out.length()
              && action instanceof RedactionAction.Token
              && ADDRESS_GAP.matcher(gap).matches();
      if (merge) { // "[ADDRESS], [ADDRESS]" -> "[ADDRESS]"
        for (int k = pos; k < end; k++) offsets[k] = lastAddress.start();
        tokens.add(lastAddress);
      } else {
        copy(normalized, pos, s.start(), out, offsets);
        int tokenStart = out.length();
        switch (action) {
          case RedactionAction.Token t -> {
            out.append(t.placeholder());
            TokenRange range = new TokenRange(tokenStart, out.length());
            tokens.add(range);
            lastAddress = s.type() == TokenType.ADDRESS ? range : null;
          }
          case RedactionAction.Neutral n -> {
            out.append(n.word());
            tokens.add(null);
            lastAddress = null;
          }
          case RedactionAction.Remove r -> {
            int next =
                i + 1 < accepted.size() ? accepted.get(i + 1).start() : normalized.length() + 1;
            if (end < normalized.length()
                && end < next
                && (normalized.charAt(end) == ' ' || normalized.charAt(end) == '\t'))
              end++; // "Mr. Smith" -> "Smith", not " Smith"
            tokens.add(null);
            lastAddress = null;
          }
        }
        for (int k = s.start(); k < end; k++) offsets[k] = tokenStart;
      }
      counts.merge(s.type(), 1, Integer::sum);
      pos = end;
    }
    copy(normalized, pos, normalized.length(), out, offsets);
    offsets[normalized.length()] = out.length();
    String built = out.toString();
    String text = TextNormalizer.normalize(built);
    if (text.equals(built)) return new Redaction(text, counts, tokens, offsets);
    int[] align = align(built, text); // normalization only touched blanks
    for (int k = 0; k < offsets.length; k++) offsets[k] = align[offsets[k]];
    List<TokenRange> moved = new ArrayList<>(tokens.size());
    for (TokenRange t : tokens)
      moved.add(t == null ? null : new TokenRange(align[t.start()], align[t.end()]));
    return new Redaction(text, counts, moved, offsets);
  }

  private static void copy(String from, int start, int end, StringBuilder out, int[] offsets) {
    for (int k = start; k < end; k++) {
      offsets[k] = out.length();
      out.append(from.charAt(k));
    }
  }

  /**
   * Offset map before -> after for a normalization that only deleted blanks or broke a long line: equal characters
   * advance both; a blank that became '\n' (wrap at a blank) advances both; an inserted '\n' (hard wrap) advances
   * after; anything else was deleted. Tokens contain no blank, so they always map exactly.
   */
  static int[] align(String before, String after) {
    int[] map = new int[before.length() + 1];
    int i = 0, j = 0;
    while (i < before.length()) {
      char a = before.charAt(i);
      if (j < after.length() && a == after.charAt(j)) map[i++] = j++;
      else if (j < after.length() && after.charAt(j) == '\n' && (a == ' ' || a == '\t'))
        map[i++] = j++;
      else if (j < after.length() && after.charAt(j) == '\n') j++;
      else map[i++] = j;
    }
    map[before.length()] = after.length();
    return map;
  }
}
