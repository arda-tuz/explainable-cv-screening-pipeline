package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

/** Word scanning helpers shared by the dictionary-driven leaves (package-private, stateless). */
final class TextWords {

  private TextWords() {}

  /** A word with its offsets; core = the word without a possessive or contraction after an apostrophe ("Smith's" -> "Smith"). */
  record Word(String text, int start, int end, int coreEnd) {
    String core() {
      return text.substring(0, coreEnd - start);
    }

    String foldedCore() {
      return TextFold.fold(core());
    }
  }

  static List<Word> words(String text) {
    List<Word> out = new ArrayList<>();
    Matcher m = PiiPatterns.WORD.matcher(BudgetedText.of(text));
    while (m.find()) {
      String w = m.group();
      int apos = indexOfApostrophe(w);
      out.add(new Word(w, m.start(), m.end(), apos < 0 ? m.end() : m.start() + apos));
    }
    return out;
  }

  static int indexOfApostrophe(String w) {
    for (int i = 0; i < w.length(); i++) if ("'’".indexOf(w.charAt(i)) >= 0) return i;
    return -1;
  }

  /** True iff only 1..max spaces or tabs separate a and b (same line). */
  static boolean adjacent(String text, Word a, Word b, int max) {
    int gap = b.start() - a.end();
    if (gap < 1 || gap > max) return false;
    for (int i = a.end(); i < b.start(); i++)
      if (text.charAt(i) != ' ' && text.charAt(i) != '\t') return false;
    return true;
  }

  static boolean isNameShaped(String core) {
    return core.matches("\\p{Lu}\\p{Ll}{1,30}(?:-\\p{Lu}\\p{Ll}{1,30})?|\\p{Lu}{2,30}");
  }

  /** Folded word immediately before offset s on the same line, or "" (suffix after an apostrophe removed). */
  static String previousWord(String text, int s) {
    int i = s - 1;
    while (i >= 0 && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i--;
    int end = i + 1;
    while (i >= 0 && Character.isLetter(text.charAt(i))) i--;
    return TextFold.fold(text.substring(i + 1, end));
  }

  /** Folded word immediately after offset e on the same line, or "" (suffix after an apostrophe removed). */
  static String nextWord(String text, int e) {
    int i = e;
    while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i++;
    int start = i;
    while (i < text.length() && Character.isLetter(text.charAt(i))) i++;
    return TextFold.fold(text.substring(start, i));
  }
}
