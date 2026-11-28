package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The ambiguity gates for a single-token name occurrence (9.10.3), shared by CandidateNameRule and the known-value
 * propagation (9.22.7) so that both keep exactly the same words. Stateless; holds the immutable lexicon.
 */
public final class NameTokenGate {

  private static final String LIST_BEFORE = ",|/•·;:";
  private static final String LIST_AFTER = ",|/•·;)";
  private static final Pattern LIST_WORD_BEFORE = Pattern.compile("(?:^|[ \\t])(?:and|ve|&)$");

  private final Lexicon lexicon;

  public NameTokenGate(Lexicon lexicon) {
    this.lexicon = Objects.requireNonNull(lexicon);
  }

  /**
   * True iff the folded single token at [s, e) of text is a name occurrence that must be redacted.
   * nameTokens: every folded single token of the same known value (adjacency rule 2).
   */
  public boolean accept(String text, int s, int e, String token, Set<String> nameTokens) {
    boolean ambiguous = lexicon.isAmbiguous(token) || token.length() <= 3;
    if (ambiguous && !Character.isUpperCase(text.charAt(s)))
      return false; // "grace period", "rose garden"
    String prev = TextWords.previousWord(text, s), next = TextWords.nextWord(text, e);
    boolean nextToName =
        (!prev.isEmpty() && nameTokens.contains(prev) && !prev.equals(token))
            || (!next.isEmpty() && nameTokens.contains(next) && !next.equals(token));
    if (nextToName) return true; // "Julia Carter": always the name
    if (lexicon.isOrgWord(prev) || lexicon.isOrgWord(next))
      return false; // "Stanford University", "Ford Motor Company"
    if ((!prev.isEmpty() && lexicon.isAllowlisted(prev + " " + token))
        || (!next.isEmpty() && lexicon.isAllowlisted(token + " " + next)))
      return false; // "Morgan Stanley's", "Morgan Stanley Bank": an allowlisted employer phrase
    return !(lexicon.isTech(token) && inList(text, s, e)); // "Skills: Python, Julia, Rust"
  }

  static boolean inList(String text, int s, int e) {
    int lineStart = text.lastIndexOf('\n', s - 1) + 1;
    int lineEnd = text.indexOf('\n', e);
    String before = text.substring(lineStart, s).stripTrailing();
    String after = text.substring(e, lineEnd < 0 ? text.length() : lineEnd).stripLeading();
    boolean listBefore =
        !before.isEmpty()
            && (LIST_BEFORE.indexOf(before.charAt(before.length() - 1)) >= 0
                || LIST_WORD_BEFORE.matcher(TextFold.fold(before)).find());
    boolean listAfter = after.isEmpty() || LIST_AFTER.indexOf(after.charAt(0)) >= 0;
    return listBefore && listAfter;
  }
}
