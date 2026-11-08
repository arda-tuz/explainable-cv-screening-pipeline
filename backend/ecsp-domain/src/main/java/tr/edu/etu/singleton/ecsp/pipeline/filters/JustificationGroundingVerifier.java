package tr.edu.etu.singleton.ecsp.pipeline.filters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.oracle.JustificationInput;
import tr.edu.etu.singleton.ecsp.oracle.OutputVerifier;
import tr.edu.etu.singleton.ecsp.oracle.TextKey;
import tr.edu.etu.singleton.ecsp.oracle.Verification;
import tr.edu.etu.singleton.ecsp.port.llm.JustificationOutput;
import tr.edu.etu.singleton.ecsp.port.llm.JustificationOutput.Point;
import tr.edu.etu.singleton.ecsp.profile.Justification;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** Pattern: Verified Oracle (ConcreteVerifier) - PAT-20; Factory Method (ConcreteProduct) - PAT-13 */
final class JustificationGroundingVerifier implements OutputVerifier<JustificationOutput> {

  static final int HEADLINE_WORDS = 25,
      SUMMARY_WORDS = 70,
      ITEM_WORDS = 30,
      SENTENCE_WORDS = 30,
      MAX_SENTENCES = 3;
  static final int SUMMARY_CHARS = 1100;
  private static final Pattern WORDS = Pattern.compile("\\s+");
  private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+");
  private static final Pattern DECISION =
      Pattern.compile(
          "(?<![a-z0-9])(hire|hired|reject|rejected|recommend[a-z]*|should|must"
              + " be|shortlist[a-z]*)(?![a-z0-9])");
  private static final Pattern PROTECTED =
      Pattern.compile(
          "(?<![a-z0-9])(he|she|his|her|hers|him|himself|herself|man|woman|men|"
              + "women|male|female|boy|girl|young|elderly|married|unmarried|divorced|widowed|pregnant|pregnancy|mother|father|"
              + "wife|husband)(?![a-z0-9])");

  private final JustificationInput data;

  JustificationGroundingVerifier(JustificationInput data) {
    this.data = Objects.requireNonNull(data);
  }

  @Override
  public Verification<JustificationOutput> verify(JustificationOutput out) {
    List<Violation> v = new ArrayList<>();
    List<String> sentences = new ArrayList<>();
    text(
        v,
        sentences,
        "$.headline",
        out.headline(),
        Justification.MAX_SUMMARY,
        HEADLINE_WORDS,
        1); // J-1
    text(
        v,
        sentences,
        "$.summary",
        out.summary(),
        SUMMARY_CHARS,
        SUMMARY_WORDS,
        MAX_SENTENCES); // J-2
    points(v, sentences, "$.strengths", out.strengths()); // J-3, J-5
    points(v, sentences, "$.gaps", out.gaps());
    if (!v.isEmpty()) return new Verification.Rejected<>(v); // J-9

    Map<String, String> repairs = new TreeMap<>();
    JustificationOutput repaired = out;
    if (data.nothingEvidenced()
        && !out.summary().startsWith(JustificationInput.NO_EVIDENCE_SENTENCE)) { // J-10
      repaired = out.withSummary(JustificationInput.NO_EVIDENCE_SENTENCE + " " + out.summary());
      repairs.put("noEvidenceStatementAdded", "true");
    }
    double avg =
        sentences.stream()
            .mapToInt(JustificationGroundingVerifier::words)
            .average()
            .orElse(0.0); // J-11
    repairs.put("avgSentenceWords", Double.toString(Math.round(avg * 10.0) / 10.0));
    return new Verification.Accepted<>(repaired, repairs);
  }

  private void points(List<Violation> v, List<String> sentences, String path, List<Point> points) {
    if (points.size() > Justification.MAX_ITEMS)
      v.add(Violation.of("LENGTH_EXCEEDED", path, "at most 3 items are allowed"));
    for (int i = 0; i < points.size(); i++) {
      Point p = points.get(i);
      text(
          v, sentences, path + "[" + i + "].text", p.text(), Justification.MAX_ITEM, ITEM_WORDS, 1);
      if (p.refs().isEmpty() || !data.allowedRefs().containsAll(p.refs())) // J-5
      v.add(
            Violation.of(
                "UNGROUNDED_CLAIM",
                path + "[" + i + "].refs",
                "every claim needs references to the recorded data"));
    }
  }

  /** J-1..J-4, J-6..J-8 for one text field. */
  private void text(
      List<Violation> v,
      List<String> sentences,
      String path,
      String value,
      int maxChars,
      int maxWords,
      int maxSentences) {
    List<String> own =
        value.isBlank()
            ? List.of()
            : Arrays.stream(SENTENCE_END.split(value.strip())).filter(s -> !s.isBlank()).toList();
    sentences.addAll(own);
    if (value.isBlank()
        || value.length() > maxChars
        || words(value) > maxWords
        || own.size() > maxSentences
        || own.stream().anyMatch(s -> words(s) > SENTENCE_WORDS))
      v.add(
          Violation.of(
              "LENGTH_EXCEEDED",
              path,
              "the text is empty or exceeds its word, sentence or length limit"));
    if (JustificationInput.numbersIn(value).stream().anyMatch(n -> !data.allowsNumber(n))) // J-6
    v.add(Violation.of("UNGROUNDED_CLAIM", path, "a number does not appear in the recorded data"));
    String key = TextKey.of(value).key();
    if (DECISION.matcher(key).find() || PROTECTED.matcher(key).find()) // J-7, J-8
    v.add(
          Violation.of(
              "FORBIDDEN_TERM",
              path,
              "decision words and personal characteristics are not allowed"));
  }

  private static int words(String s) {
    String t = s.strip();
    return t.isEmpty() ? 0 : WORDS.split(t).length;
  }
}
