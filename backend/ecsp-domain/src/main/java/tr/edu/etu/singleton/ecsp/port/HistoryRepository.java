package tr.edu.etu.singleton.ecsp.port;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.history.EntryOrigin;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.ScreeningHistory;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.kernel.RunId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Adapter (Target) - PAT-07; Audited Step (DurableStore) - PAT-09 */
public interface HistoryRepository {
  // ---- 7.8 (unchanged) ----
  void save(
      ScreeningHistory
          officialTrail); // official trail type only (FR-04.5); incremental, idempotent (7.4.4)

  Optional<ReadableTrail> officialTrail(
      ApplicationId id); // StoredTrail of the run the pointer names (7.3.3)

  Optional<ScreeningRun> officialRun(ApplicationId id);

  RunId nextRunId(); // NEXT VALUE FOR run_seq (DEC-DB-04)

  int nextRunNumber(ApplicationId id); // 1 + max(run_number), 1 if none

  void saveRun(
      ScreeningRun run); // insert or update by id; never writes `official` on update (7.4.5)

  void makeOfficial(
      ApplicationId id, RunId runId); // pointer + official flags, one statement group (7.4.5)

  List<EntryOrigin> entryOrigins(RunId runId); // one per run_entry row, stage order (7.4.4)

  Optional<String> snapshotDocument(
      RunId runId, Stage before); // stored state_json of a non-redacted snapshot (DEC-MEM-10)

  // ---- added by section 14 ----
  /** Runs with finished_at null, ascending id: RestartRecovery finishes them (DEC-PAT-45, incl. running RESCORE runs). */
  List<ScreeningRun> runningRuns();

  /** Sum of stage_record.cost_usd over every record row of the posting's applications, scale 6 (RankingView.postingCostUsd). */
  BigDecimal postingCostUsd(PostingId postingId);
}
