package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;

public record Justification(
    String summary, String text, List<String> strengths, List<String> gaps) {
  public static final int MAX_SUMMARY = 200, MAX_TEXT = 1200, MAX_ITEMS = 3, MAX_ITEM = 300;

  public Justification {
    singleLine(
        summary,
        MAX_SUMMARY,
        "Justification.summary"); // ranking page line (section 16 RankingRow.summary)
    boundedText(text, MAX_TEXT, "Justification.text");
    strengths = listCopy(strengths, MAX_ITEMS, "Justification.strengths");
    strengths.forEach(s -> singleLine(s, MAX_ITEM, "Justification.strengths[]"));
    gaps = listCopy(gaps, MAX_ITEMS, "Justification.gaps");
    gaps.forEach(g -> singleLine(g, MAX_ITEM, "Justification.gaps[]"));
  }

  @Override
  public String toString() {
    return "Justification[summary="
        + summary.length()
        + " chars, strengths="
        + strengths.size()
        + ", gaps="
        + gaps.size()
        + "]";
  }
}
