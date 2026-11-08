package tr.edu.etu.singleton.ecsp.port.llm;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.profile.Justification;

/** Stage-6 answer of justification.v1 (JSON: headline, summary, strengths[{text, refs}], gaps[{text, refs}]). */
public record JustificationOutput(
    String headline, String summary, List<Point> strengths, List<Point> gaps) {

  public JustificationOutput {
    headline = oneLine(headline);
    summary = oneLine(summary);
    strengths =
        strengths == null ? List.of() : strengths.stream().filter(Objects::nonNull).toList();
    gaps = gaps == null ? List.of() : gaps.stream().filter(Objects::nonNull).toList();
  }

  public record Point(String text, List<String> refs) {
    public Point {
      text = oneLine(text);
      refs =
          refs == null
              ? List.of()
              : refs.stream().filter(Objects::nonNull).map(String::strip).toList();
    }

    @Override
    public String toString() {
      return "Point[refs=" + refs.size() + "]";
    }
  }

  /** The verifier's repair (DEC-STG-13). */
  public JustificationOutput withSummary(String newSummary) {
    return new JustificationOutput(headline, newSummary, strengths, gaps);
  }

  /** Mapping of 5.5.7: {@code summary <- headline}, {@code text <- summary}, {@code strengths/gaps <-} the items' texts (refs are not stored). */
  public Justification toJustification() {
    return new Justification(
        headline,
        summary,
        strengths.stream().map(Point::text).toList(),
        gaps.stream().map(Point::text).toList());
  }

  private static String oneLine(String s) {
    return s == null ? "" : s.replaceAll("[\\s\\p{Z}]+", " ").strip();
  }

  @Override
  public String toString() { // J-12
    return "JustificationOutput[strengths=" + strengths.size() + ", gaps=" + gaps.size() + "]";
  }
}
