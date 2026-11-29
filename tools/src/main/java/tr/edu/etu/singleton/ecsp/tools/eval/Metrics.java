package tr.edu.etu.singleton.ecsp.tools.eval;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure math of the {@code metrics} subcommand (no I/O): SC-3 skill recall (18.11.3), SC-6 score spread (18.11.6) and
 * SC-7 pairwise agreement with Kendall tau and the Wilson interval (18.11.7).
 */
final class Metrics {

  /** z of the 95 % Wilson interval as 18.11.7 states it. */
  static final double Z95 = 1.96;

  private Metrics() {}

  // ---- SC-7 (18.11.7) ----------------------------------------------------------------------------

  /** How the system ordered one pair; {@code better} is the CV the gold ranking puts higher. */
  enum Outcome {
    CONCORDANT,
    DISCORDANT,
    SYSTEM_TIE,
    GOLD_TIE
  }

  record PairOutcome(String better, String worse, Outcome outcome) {}

  /**
   * Pair counts of one or more groups. {@code n0} = all pairs, {@code n1} = pairs tied in gold, {@code n2} = pairs tied
   * by the system; {@code systemTies} counts only the system ties of gold-untied pairs (T_sys). A missing system score
   * gives the pair no order, so it counts as a system tie (not credited) and in {@code unscored}.
   */
  record Pairwise(
      int concordant,
      int discordant,
      int systemTies,
      int goldTies,
      int unscored,
      int n0,
      int n1,
      int n2,
      List<PairOutcome> pairs) {

    /** {@code C / (C + D + T_sys)}. */
    double agreement() {
      int comparisons = comparisons();
      return comparisons == 0 ? Double.NaN : (double) concordant / comparisons;
    }

    /** {@code C + D + T_sys}: the denominator of the agreement and the n of its Wilson interval. */
    int comparisons() {
      return concordant + discordant + systemTies;
    }

    /** {@code (C - D) / n0}. */
    double tauA() {
      return n0 == 0 ? Double.NaN : (double) (concordant - discordant) / n0;
    }

    /** {@code (C - D) / sqrt((n0 - n1)(n0 - n2))}. */
    double tauB() {
      double denominator = Math.sqrt((double) (n0 - n1) * (n0 - n2));
      return denominator == 0 ? Double.NaN : (concordant - discordant) / denominator;
    }

    /** Pools the pairs of two groups (the 20 within-posting comparisons of G1 and G2). */
    Pairwise plus(Pairwise other) {
      List<PairOutcome> all = new ArrayList<>(pairs);
      all.addAll(other.pairs);
      return new Pairwise(
          concordant + other.concordant,
          discordant + other.discordant,
          systemTies + other.systemTies,
          goldTies + other.goldTies,
          unscored + other.unscored,
          n0 + other.n0,
          n1 + other.n1,
          n2 + other.n2,
          List.copyOf(all));
    }

    static Pairwise empty() {
      return new Pairwise(0, 0, 0, 0, 0, 0, 0, 0, List.of());
    }
  }

  /**
   * Compares every pair of the gold-ranked items (rank 1 = best) with the system scores (higher = better); an item
   * without a score in {@code systemScore} is unscored.
   */
  static Pairwise pairwise(Map<String, Integer> goldRank, Map<String, Double> systemScore) {
    List<String> items = new ArrayList<>(goldRank.keySet());
    int c = 0;
    int d = 0;
    int tSys = 0;
    int goldTies = 0;
    int unscored = 0;
    int n1 = 0;
    int n2 = 0;
    List<PairOutcome> pairs = new ArrayList<>();
    for (int i = 0; i < items.size(); i++) {
      for (int j = i + 1; j < items.size(); j++) {
        String a = items.get(i);
        String b = items.get(j);
        int goldA = goldRank.get(a);
        int goldB = goldRank.get(b);
        String better = goldA <= goldB ? a : b;
        String worse = better.equals(a) ? b : a;
        Double sBetter = systemScore.get(better);
        Double sWorse = systemScore.get(worse);
        boolean missing = sBetter == null || sWorse == null;
        boolean systemTie = missing || sBetter.doubleValue() == sWorse.doubleValue();
        if (systemTie) {
          n2++;
        }
        if (goldA == goldB) {
          n1++;
          goldTies++;
          pairs.add(new PairOutcome(better, worse, Outcome.GOLD_TIE));
          continue;
        }
        Outcome outcome;
        if (systemTie) {
          tSys++;
          unscored += missing ? 1 : 0;
          outcome = Outcome.SYSTEM_TIE;
        } else if (sBetter > sWorse) {
          c++;
          outcome = Outcome.CONCORDANT;
        } else {
          d++;
          outcome = Outcome.DISCORDANT;
        }
        pairs.add(new PairOutcome(better, worse, outcome));
      }
    }
    int n0 = items.size() * (items.size() - 1) / 2;
    return new Pairwise(c, d, tSys, goldTies, unscored, n0, n1, n2, List.copyOf(pairs));
  }

  record Interval(double low, double high) {}

  /** Wilson score interval (z = 1.96) of a proportion {@code p} observed over {@code n} trials. */
  static Interval wilson(double p, int n) {
    if (n <= 0 || Double.isNaN(p)) {
      return new Interval(Double.NaN, Double.NaN);
    }
    double z2 = Z95 * Z95;
    double centre = (p + z2 / (2.0 * n)) / (1 + z2 / n);
    double half = Z95 * Math.sqrt(p * (1 - p) / n + z2 / (4.0 * n * n)) / (1 + z2 / n);
    return new Interval(Math.max(0, centre - half), Math.min(1, centre + half));
  }

  /**
   * 18.11.7 item 4: the cached demo run is the official figure only if it is not better than the mean of the cache-off
   * runs by more than 5 points; otherwise the mean is.
   */
  static double officialAgreement(double cachedDemoRun, double cacheOffMean) {
    // agreements move in steps of 0.05: compare in whole points so a gap of exactly 5 points keeps the cached run
    return Math.round((cachedDemoRun - cacheOffMean) * 1000) > 50 ? cacheOffMean : cachedDemoRun;
  }

  // ---- SC-3 (18.11.3) ----------------------------------------------------------------------------

  /** One ground-truth skill of the manifest ({@code mustExtract = true}): canonical name and aliases. */
  record TruthSkill(String canonical, List<String> aliases) {}

  record SkillRecall(int hits, int total, List<String> missed) {
    double recall() {
      return total == 0 ? Double.NaN : (double) hits / total;
    }
  }

  /**
   * {@code canon(s) = NFKC(s).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}+#./]+", " ").strip()} with whitespace
   * collapsed.
   */
  static String canon(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFKC)
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^\\p{L}\\p{N}+#./]+", " ")
        .strip()
        .replaceAll("\\s+", " ");
  }

  /**
   * {@code recall(cv) = |canon(extracted) ∩ truth| / |truth|}: a truth skill is a hit when the canonical form of an
   * extracted name equals the canonical form of its name or of one of its aliases.
   */
  static SkillRecall recall(List<TruthSkill> truth, Collection<String> extracted) {
    Set<String> found = new HashSet<>();
    extracted.forEach(name -> found.add(canon(name)));
    int hits = 0;
    List<String> missed = new ArrayList<>();
    for (TruthSkill skill : truth) {
      if (surfaceForms(skill).stream().anyMatch(found::contains)) {
        hits++;
      } else {
        missed.add(skill.canonical());
      }
    }
    return new SkillRecall(hits, truth.size(), List.copyOf(missed));
  }

  /** Canonical forms of a truth skill's name and aliases. */
  static Set<String> surfaceForms(TruthSkill skill) {
    Set<String> forms = new HashSet<>();
    forms.add(canon(skill.canonical()));
    skill.aliases().forEach(alias -> forms.add(canon(alias)));
    return forms;
  }

  /** {@code microRecall = sum(hits) / sum(|truth|)}. */
  static double microRecall(Collection<SkillRecall> perCv) {
    int hits = perCv.stream().mapToInt(SkillRecall::hits).sum();
    int total = perCv.stream().mapToInt(SkillRecall::total).sum();
    return total == 0 ? Double.NaN : (double) hits / total;
  }

  /** Macro mean of the per-CV recalls. */
  static double macroRecall(Collection<SkillRecall> perCv) {
    return mean(perCv.stream().map(SkillRecall::recall).toList());
  }

  // ---- SC-6 live addendum (18.11.6) --------------------------------------------------------------

  /** Run-to-run spread of one application's score; {@code stddev} is the population standard deviation. */
  record Spread(int n, double min, double max, double stddev) {}

  static Spread spread(Collection<Double> scores) {
    List<Double> values = scores.stream().filter(v -> v != null && !v.isNaN()).toList();
    if (values.isEmpty()) {
      return new Spread(0, Double.NaN, Double.NaN, Double.NaN);
    }
    double mean = mean(values);
    double variance = values.stream().mapToDouble(v -> (v - mean) * (v - mean)).sum() / values.size();
    return new Spread(
        values.size(),
        values.stream().mapToDouble(Double::doubleValue).min().orElseThrow(),
        values.stream().mapToDouble(Double::doubleValue).max().orElseThrow(),
        Math.sqrt(variance));
  }

  /** Arithmetic mean ignoring NaN values; NaN when none is left. */
  static double mean(Collection<Double> values) {
    return values.stream()
        .filter(v -> v != null && !v.isNaN())
        .mapToDouble(Double::doubleValue)
        .average()
        .orElse(Double.NaN);
  }
}
