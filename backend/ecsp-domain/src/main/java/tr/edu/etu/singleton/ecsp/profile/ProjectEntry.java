package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;

public record ProjectEntry(String title, String summary, List<String> keywords, String evidence)
    implements CandidateFact {
  public ProjectEntry {
    title = singleLine(notNull(title, "ProjectEntry.title").strip(), 80, "ProjectEntry.title");
    summary =
        lineOrEmpty(notNull(summary, "ProjectEntry.summary").strip(), 200, "ProjectEntry.summary");
    keywords = listCopy(keywords, 10, "ProjectEntry.keywords");
    keywords.forEach(k -> singleLine(k, 40, "ProjectEntry.keywords[]"));
    boundedText(evidence, 500, "ProjectEntry.evidence");
  }

  @Override
  public String toString() {
    return "ProjectEntry[keywords=" + keywords.size() + "]";
  }
}
