package tr.edu.etu.singleton.ecsp.port;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

/** One ranking line: the application plus its official score, null when the official run has no profile (not scored). */
public record RankingEntry(ApplicationHeader application, OfficialScore score /* nullable */) {
  public RankingEntry {
    notNull(application, "RankingEntry.application");
  }
}
