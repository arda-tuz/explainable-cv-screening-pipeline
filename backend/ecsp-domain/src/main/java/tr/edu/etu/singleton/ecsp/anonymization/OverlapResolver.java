package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Span;

/**
 * One conflict policy (deliberately not a Strategy): higher priority first, then longer, then earlier, then rule id;
 * a span that overlaps an accepted one is dropped entirely (no concatenated tokens).
 */
final class OverlapResolver {

  static final Comparator<Span> ORDER =
      Comparator.comparingInt((Span s) -> -s.priority())
          .thenComparingInt(s -> -s.length())
          .thenComparingInt(Span::start)
          .thenComparing(Span::ruleId);

  private OverlapResolver() {}

  /** Accepted, non-overlapping spans in ascending start order. */
  static List<Span> resolve(List<Span> spans) {
    List<Span> sorted = new ArrayList<>(spans);
    sorted.sort(ORDER);
    TreeMap<Integer, Span> accepted = new TreeMap<>();
    for (Span s : sorted) {
      Map.Entry<Integer, Span> lower = accepted.floorEntry(s.start());
      Map.Entry<Integer, Span> higher = accepted.ceilingEntry(s.start());
      boolean overlaps =
          (lower != null && lower.getValue().end() > s.start())
              || (higher != null && higher.getValue().start() < s.end());
      if (!overlaps) accepted.put(s.start(), s);
    }
    return List.copyOf(accepted.values());
  }
}
