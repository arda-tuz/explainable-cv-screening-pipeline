package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.AnonymizationInput;
import tr.edu.etu.singleton.ecsp.anonymization.rules.AnonymizationRule;
import tr.edu.etu.singleton.ecsp.anonymization.rules.RuleBudgetExceededException;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Span;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextFold;
import tr.edu.etu.singleton.ecsp.anonymization.rules.TextNormalizer;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Sanitized Channel (Detector) - PAT-21; Composite (Client) - PAT-15. The one high-precision scanner used
 * at both moments (inspection at the source, egress scan): guard tree + receipt digests. Fails closed. Formerly named
 * PiiDetector; renamed so that PiiDetector is the detector Strategy of the ensemble (DEC-ANON-24).
 */
final class GuardScanner {

  static final String RECEIPT_RULE = "receipt-name";
  static final String BUDGET_RULE = "detector-budget";
  static final String TOO_LARGE_RULE = "detector-input-too-large";
  static final int MAX_SCAN_CHARS = Anonymizer.MAX_INPUT_CHARS;
  static final int MAX_NGRAM = 4;
  private static final List<DetectorProvenance> RULES =
      List.of(new DetectorProvenance(RuleTreeDetector.ID, null));
  private static final Pattern WORD =
      Pattern.compile("\\p{L}{1,40}(?:[-'\\u2019]\\p{L}{1,40}){0,3}");
  private static final Pattern NAME_GAP =
      Pattern.compile("[ \\t]{0,3},?[ \\t]{0,3}(?:\\n[ \\t]{0,3})?");

  private final AnonymizationRule guardTree;
  private final Fingerprinter fingerprinter;

  GuardScanner(AnonymizationRule guardTree, Fingerprinter fingerprinter) {
    this.guardTree = Objects.requireNonNull(guardTree);
    this.fingerprinter = Objects.requireNonNull(fingerprinter);
  }

  /** All findings, sorted by start; every finding of v1 is HARD. Offsets index normalize(text) (== text for stored CVs). */
  List<PiiFinding> scan(String text, PiiFingerprints receipt) {
    String n = TextNormalizer.normalize(text);
    if (n.length() > MAX_SCAN_CHARS) return List.of(documentFinding(TOO_LARGE_RULE, n));
    Map<String, PiiFinding> out = new LinkedHashMap<>();
    try {
      AnonymizationInput in = new AnonymizationInput(n, Set.of());
      for (Span s : guardTree.detect(in)) add(out, s.ruleId(), s.type(), n, s.start(), s.end());
      receiptHits(n, receipt, out);
    } catch (RuleBudgetExceededException | StackOverflowError e) {
      return List.of(documentFinding(BUDGET_RULE, n)); // could not scan: fail closed
    }
    List<PiiFinding> sorted = new ArrayList<>(out.values());
    sorted.sort(Comparator.comparingInt(PiiFinding::start).thenComparing(PiiFinding::key));
    return List.copyOf(sorted);
  }

  /** Words (suffix after an apostrophe stripped) and their 2..4-grams, folded and HMACed, tested against the receipt. */
  private void receiptHits(String n, PiiFingerprints receipt, Map<String, PiiFinding> out) {
    if (receipt.size() == 0) return;
    List<int[]> words = new ArrayList<>(); // {start, coreEnd}
    Matcher m = WORD.matcher(n);
    while (m.find()) {
      int apos = Math.max(m.group().indexOf('\''), m.group().indexOf('’'));
      words.add(new int[] {m.start(), apos < 0 ? m.end() : m.start() + apos});
    }
    for (int i = 0; i < words.size(); i++) {
      for (int len = 1; len <= MAX_NGRAM && i + len <= words.size(); len++) {
        if (len > 1 && !joined(n, words.get(i + len - 2)[1], words.get(i + len - 1)[0])) break;
        StringBuilder key = new StringBuilder();
        for (int k = i; k < i + len; k++) {
          if (k > i) key.append(' ');
          key.append(TextFold.fold(n.substring(words.get(k)[0], words.get(k)[1])));
        }
        String folded = key.toString();
        if (len == 1 && folded.length() < PiiFingerprints.MIN_TOKEN_LETTERS) continue;
        if (receipt.contains(fingerprinter.hmacHex(folded)))
          add(
              out,
              RECEIPT_RULE,
              TokenType.CANDIDATE,
              n,
              words.get(i)[0],
              words.get(i + len - 1)[1]);
        if (len == 1)
          for (String part : folded.split("-")) // "Carter-Hughes": parts too
          if (!part.equals(folded)
                && part.length() >= PiiFingerprints.MIN_TOKEN_LETTERS
                && receipt.contains(fingerprinter.hmacHex(part)))
              add(out, RECEIPT_RULE, TokenType.CANDIDATE, n, words.get(i)[0], words.get(i)[1]);
      }
    }
  }

  /** Consecutive words of a name: separated only by blanks, an optional comma and at most one line break. */
  private static boolean joined(String n, int prevEnd, int nextStart) {
    return nextStart > prevEnd && NAME_GAP.matcher(n.substring(prevEnd, nextStart)).matches();
  }

  private void add(
      Map<String, PiiFinding> out, String ruleId, TokenType type, String n, int s, int e) {
    String key = ruleId + ":" + fingerprinter.hmacHex(TextFold.fold(n.substring(s, e)));
    out.putIfAbsent(key + "@" + s + "-" + e, new PiiFinding(ruleId, type, key, true, s, e, RULES));
  }

  private PiiFinding documentFinding(String ruleId, String n) {
    return new PiiFinding(
        ruleId,
        TokenType.PROTECTED_FIELD,
        ruleId + ":" + fingerprinter.hmacHex(TextFold.fold(n)),
        true,
        0,
        0,
        RULES);
  }
}
