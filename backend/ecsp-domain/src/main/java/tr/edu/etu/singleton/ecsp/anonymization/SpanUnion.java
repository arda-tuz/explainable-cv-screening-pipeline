package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * The one merge policy of the ensemble (9.22.6): union with the widest extent. Overlapping spans form a cluster that
 * becomes ONE span from the smallest start to the largest end, typed by its strongest non-gendered member, carrying the
 * provenance of every member: a span is never dropped because another detector disagreed. Only a cluster made of
 * gendered-term spans alone (all from the rule tree) keeps the single-winner policy of 9.12, because a neutral word
 * replaces exactly one word. Deliberately not a Strategy: one policy.
 */
final class SpanUnion {

  static final Comparator<DetectedSpan> STRENGTH =
      Comparator.comparingInt((DetectedSpan s) -> -s.priority())
          .thenComparingInt(s -> -(s.end() - s.start()))
          .thenComparingInt(DetectedSpan::start)
          .thenComparing(DetectedSpan::ruleId);

  private SpanUnion() {}

  /** Non-overlapping spans in ascending start order. */
  static List<DetectedSpan> merge(List<DetectedSpan> spans) {
    List<DetectedSpan> sorted = new ArrayList<>(spans);
    sorted.sort(Comparator.comparingInt(DetectedSpan::start).thenComparingInt(s -> -s.end()));
    List<DetectedSpan> out = new ArrayList<>();
    List<DetectedSpan> cluster = new ArrayList<>();
    int clusterEnd = -1;
    for (DetectedSpan s : sorted) {
      if (!cluster.isEmpty() && s.start() >= clusterEnd) {
        out.addAll(close(cluster));
        cluster = new ArrayList<>();
      }
      clusterEnd = cluster.isEmpty() ? s.end() : Math.max(clusterEnd, s.end());
      cluster.add(s);
    }
    if (!cluster.isEmpty()) out.addAll(close(cluster));
    out.sort(Comparator.comparingInt(DetectedSpan::start));
    return List.copyOf(out);
  }

  private static List<DetectedSpan> close(List<DetectedSpan> cluster) {
    if (cluster.size() == 1) return cluster;
    List<DetectedSpan> strong =
        cluster.stream().filter(s -> s.type() != TokenType.GENDERED_TERM).toList();
    if (strong.isEmpty()) return singleWinners(cluster);
    DetectedSpan top = strong.stream().min(STRENGTH).orElseThrow();
    int start = cluster.stream().mapToInt(DetectedSpan::start).min().orElseThrow();
    int end = cluster.stream().mapToInt(DetectedSpan::end).max().orElseThrow();
    List<DetectorProvenance> all = new ArrayList<>(top.provenance());
    for (DetectedSpan s : cluster) all.addAll(s.provenance());
    return List.of(
        new DetectedSpan(start, end, top.type(), top.priority(), top.ruleId(), unite(all)));
  }

  /** One provenance per detector, first-seen order, the highest NER score kept. */
  static List<DetectorProvenance> unite(List<DetectorProvenance> all) {
    Map<String, DetectorProvenance> byDetector = new LinkedHashMap<>();
    for (DetectorProvenance p : all)
      byDetector.merge(
          p.detector(),
          p,
          (a, b) -> a.score() != null && b.score() != null && b.score() > a.score() ? b : a);
    return List.copyOf(byDetector.values());
  }

  /** 9.12 policy inside a gendered-only cluster: strongest first, an overlapping weaker span is dropped. */
  private static List<DetectedSpan> singleWinners(List<DetectedSpan> cluster) {
    List<DetectedSpan> byStrength = new ArrayList<>(cluster);
    byStrength.sort(STRENGTH);
    TreeMap<Integer, DetectedSpan> accepted = new TreeMap<>();
    for (DetectedSpan s : byStrength) {
      Map.Entry<Integer, DetectedSpan> lower = accepted.floorEntry(s.start()),
          higher = accepted.ceilingEntry(s.start());
      boolean overlaps =
          (lower != null && lower.getValue().end() > s.start())
              || (higher != null && higher.getValue().start() < s.end());
      if (!overlaps) accepted.put(s.start(), s);
    }
    return new ArrayList<>(accepted.values());
  }
}
