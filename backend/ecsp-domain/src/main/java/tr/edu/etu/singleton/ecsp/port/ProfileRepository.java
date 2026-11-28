package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;

/** Pattern: Adapter (Target) - PAT-07 */
public interface ProfileRepository {
  /** One row per run that reached COMPLETED (insert-only); a second save for the same run is IllegalStateException("ERR-INVARIANT ..."). */
  void save(RunId runId, CandidateProfile profile);

  /** IllegalStateException("ERR-PROFILE-CORRUPT") if the stored document cannot be read (DEC-DB-12, 7.5.3 G9). */
  Optional<CandidateProfile> profileOf(RunId runId);

  /** Every application of the posting, ascending id, each with its official score or null (DEC-DB-13). No ordering by score here. */
  List<RankingEntry> rankingEntries(PostingId postingId);
}
