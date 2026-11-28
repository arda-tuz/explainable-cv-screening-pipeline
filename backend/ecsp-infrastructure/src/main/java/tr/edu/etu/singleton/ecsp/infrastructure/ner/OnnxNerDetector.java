package tr.edu.etu.singleton.ecsp.infrastructure.ner;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import opennlp.dl.namefinder.NameFinderDL;
import opennlp.tools.sentdetect.SentenceDetectorME;
import opennlp.tools.util.Span;
import tr.edu.etu.singleton.ecsp.anonymization.DetectedSpan;
import tr.edu.etu.singleton.ecsp.anonymization.DetectionInput;
import tr.edu.etu.singleton.ecsp.anonymization.DetectorReport;
import tr.edu.etu.singleton.ecsp.anonymization.PiiDetector;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Adapter (Adapter) - PAT-07; Strategy (ConcreteStrategy) - PAT-03. Target: anonymization.PiiDetector.
 * Adaptee: Apache OpenNLP 2.5.12 NameFinderDL (ONNX Runtime 1.29.0) with one pinned BERT-family token-classification
 * model. Runs on the whole text, block by block (blank-line separated) and sentence by sentence (OpenNLP sentence
 * model); keeps person names only (NameFinderDL reports B-PER/I-PER spans) and returns every one of them with its
 * score: the threshold is applied by the caller (per-threshold in the ensemble, gate-per-threshold in the gate), so
 * the model has one ONNX session. Translation of the adaptee's quirks
 * (measured, 9.22.4): Span.getProb() is the raw B-PER logit, mapped to a 0..1 score by a logistic curve; span offsets
 * can be WordPiece fragments (mostly in ALL-CAPS words), so every span is snapped to whole words, a fragment of a
 * possessive after an apostrophe moves to the word before it, and touching spans of one sentence are joined. Library
 * failures and the per-document timeout yield DetectorReport.unavailable(id) (fail closed, never "nothing found").
 */
public final class OnnxNerDetector implements PiiDetector {

  static final int PRIORITY = 70;

  /** score = 1 / (1 + e^-(logit - LOGIT_MIDPOINT)): logit 4.0 -> 0.5, 3.15 -> 0.3, 7.0 -> 0.95 (calibrated by the measurement spike of 9.22.13). */
  static final double LOGIT_MIDPOINT = 4.0;

  private static final Pattern REGEX_CHARS = Pattern.compile("[\\[\\](){}*+?^$|\\\\]");

  private static final System.Logger LOG = System.getLogger(OnnxNerDetector.class.getName());

  private final String id;
  private final NameFinderDL finder;
  private final SentenceDetectorME sentences;
  private final Duration timeout; // ecsp.anonymization.ner.timeout (60s) per document
  private final ExecutorService worker; // daemon threads (3.5.2)
  private final ReentrantLock lock =
      new ReentrantLock(); // one inference at a time (thread safety not documented)

  OnnxNerDetector(
      String id,
      NameFinderDL finder,
      SentenceDetectorME sentences,
      Duration timeout,
      ExecutorService worker) {
    this.id = Objects.requireNonNull(id);
    this.finder = Objects.requireNonNull(finder);
    this.sentences = Objects.requireNonNull(sentences);
    this.timeout = Objects.requireNonNull(timeout);
    this.worker = Objects.requireNonNull(worker);
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public DetectorReport detect(DetectionInput input) {
    Future<List<DetectedSpan>> f = worker.submit(() -> find(input.text()));
    try {
      return DetectorReport.ran(id, f.get(timeout.toMillis(), TimeUnit.MILLISECONDS));
    } catch (TimeoutException e) {
      f.cancel(true);
      LOG.log(System.Logger.Level.WARNING, "event=ner.timeout detector={0}", id);
      return DetectorReport.unavailable(id);
    } catch (ExecutionException e) {
      if (e.getCause() instanceof Error error) throw error; // OutOfMemoryError stops the job
      LOG.log(
          System.Logger.Level.WARNING,
          "event=ner.failed detector={0} exception={1}",
          id,
          e.getCause().getClass().getName());
      return DetectorReport.unavailable(id);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return DetectorReport.unavailable(id);
    }
  }

  static double score(double logit) {
    return 1.0 / (1.0 + Math.exp(-(logit - LOGIT_MIDPOINT)));
  }

  /** Whole letter-or-digit words covering [s, e); a span inside a suffix after an apostrophe moves to the word before; null if no letter. */
  static int[] snap(String text, int s, int e) {
    while (s < e && !Character.isLetterOrDigit(text.charAt(s))) s++;
    while (e > s && !Character.isLetterOrDigit(text.charAt(e - 1))) e--;
    if (s >= e) return null;
    while (s > 0 && Character.isLetterOrDigit(text.charAt(s - 1))) s--;
    while (e < text.length() && Character.isLetterOrDigit(text.charAt(e))) e++;
    if (s >= 2
        && isApostrophe(text.charAt(s - 1))
        && Character.isLetter(text.charAt(s - 2))) { // "Carter's": suffix -> "Carter"
      int end = s - 1, start = end;
      while (start > 0 && Character.isLetterOrDigit(text.charAt(start - 1))) start--;
      return new int[] {start, end};
    }
    boolean letter = false;
    for (int i = s; i < e; i++) letter |= Character.isLetter(text.charAt(i));
    return letter ? new int[] {s, e} : null;
  }

  /**
   * The snapped words of [s, e) per line: NameFinderDL reads the lines of a sentence joined by blanks, so a span can run
   * from the last word of one line into the next ("Rose Grant" over "rose garden"), and no name spans two lines.
   */
  static List<int[]> perLine(String text, int s, int e) {
    List<int[]> out = new ArrayList<>();
    int from = s;
    while (from < e) {
      int nl = text.indexOf('\n', from);
      int to = nl < 0 || nl >= e ? e : nl;
      int[] w = to > from ? snap(text, from, to) : null;
      if (w != null && (out.isEmpty() || w[0] >= out.get(out.size() - 1)[1])) out.add(w);
      from = to + 1;
    }
    return out;
  }

  /** Spans that overlap or touch (only blanks, no line break, between) become one span with the highest score. */
  static List<int[]> join(String text, List<int[]> words) {
    words.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(b[1], a[1]));
    List<int[]> out = new ArrayList<>();
    for (int[] w : words) {
      int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
      if (last != null
          && w[0] <= last[1] + 1
          && text.substring(Math.min(last[1], w[0]), w[0]).isBlank()
          && text.substring(Math.min(last[1], w[0]), w[0]).indexOf('\n') < 0) {
        last[1] = Math.max(last[1], w[1]);
        last[2] = Math.max(last[2], w[2]);
      } else out.add(w.clone());
    }
    return out;
  }

  private static boolean isApostrophe(char c) {
    return c == '\'' || c == '\u2019' || c == '\u2018' || c == '\u02BC';
  }

  /**
   * Two quirks of the finder, measured on English CVs. It often loses O'Neill and O'Brien with a straight apostrophe and
   * finds them with the curly one, and sometimes the other way round, so a sentence with an apostrophe runs both ways and
   * the caller joins the spans. It also builds a regex from the words it tagged, a tagged "[" (the gate reads text with
   * placeholders) throws, so that sentence runs once more without those characters. All swaps keep the length, the
   * offsets still point at the real text.
   */
  private List<Span> names(String sentence) {
    List<Span> out = new ArrayList<>(List.of(findIn(sentence)));
    if (sentence.indexOf('\'') >= 0) out.addAll(List.of(findIn(sentence.replace('\'', '\u2019'))));
    return out;
  }

  private Span[] findIn(String s) {
    try {
      return finder.find(new String[] {s});
    } catch (PatternSyntaxException e) {
      return finder.find(new String[] {REGEX_CHARS.matcher(s).replaceAll(" ")});
    }
  }

  /** Offsets of NameFinderDL spans are relative to the one sentence passed in; they are shifted and re-validated. */
  List<DetectedSpan> find(String text) {
    List<DetectedSpan> out = new ArrayList<>();
    lock.lock();
    try {
      int blockStart = 0;
      for (String block : text.split("\n\n", -1)) {
        for (Span sentence : sentences.sentPosDetect(block)) {
          String s = block.substring(sentence.getStart(), sentence.getEnd());
          int base = blockStart + sentence.getStart();
          List<int[]> words = new ArrayList<>(); // {start, end, score x 1e6}
          for (Span name : names(s)) {
            if (name.getStart() < 0
                || name.getEnd() > s.length()
                || name.getEnd() <= name.getStart()) continue;
            int score = (int) Math.round(score(name.getProb()) * 1e6);
            for (int[] w : perLine(text, base + name.getStart(), base + name.getEnd()))
              words.add(new int[] {w[0], w[1], score});
          }
          for (int[] w : join(text, words))
            out.add(DetectedSpan.of(w[0], w[1], TokenType.PERSON, PRIORITY, "per", id, w[2] / 1e6));
        }
        blockStart += block.length() + 2;
      }
    } finally {
      lock.unlock();
    }
    return out;
  }
}
