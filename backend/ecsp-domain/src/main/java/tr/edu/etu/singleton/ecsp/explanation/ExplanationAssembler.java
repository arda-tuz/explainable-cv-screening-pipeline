package tr.edu.etu.singleton.ecsp.explanation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.history.EntryOrigin;
import tr.edu.etu.singleton.ecsp.history.MissingRecordException;
import tr.edu.etu.singleton.ecsp.history.MissingSnapshotException;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.history.RedactedSummary;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.history.StageChange;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.port.ApplicationRecord;
import tr.edu.etu.singleton.ecsp.port.ApplicationRepository;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;
import tr.edu.etu.singleton.ecsp.port.PostingRepository;
import tr.edu.etu.singleton.ecsp.port.ProfileRepository;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.posting.Requirement;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfileBuilder;

/** Builds the UC-04 report from the official trail; asks the Originator for every difference (PAT-04). No LLM call, no write. */
public final class ExplanationAssembler {

  private static final System.Logger LOG = System.getLogger(ExplanationAssembler.class.getName());

  private final PostingRepository postings;
  private final ApplicationRepository applications;
  private final HistoryRepository histories;
  private final ProfileRepository profiles;

  public ExplanationAssembler(
      PostingRepository postings,
      ApplicationRepository applications,
      HistoryRepository histories,
      ProfileRepository profiles) {
    this.postings = Objects.requireNonNull(postings);
    this.applications = Objects.requireNonNull(applications);
    this.histories = Objects.requireNonNull(histories);
    this.profiles = Objects.requireNonNull(profiles);
  }

  public ExplanationReport assemble(ApplicationId id) {
    ApplicationRecord app =
        applications.find(id).orElseThrow(() -> new NotFoundException("ERR-APPLICATION-NOT-FOUND"));
    JobPosting posting =
        postings
            .find(app.postingId())
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        Invariants.CODE
                            + " ExplanationAssembler.posting: missing for "
                            + id.displayId()));
    ApplicationLifecycle lifecycle = app.lifecycle();

    Optional<ScreeningRun> runOpt = histories.officialRun(id);
    Optional<ReadableTrail> trailOpt = histories.officialTrail(id);
    if (runOpt.isEmpty() && trailOpt.isEmpty()) {
      return new ExplanationReport(
          id,
          posting.id(),
          posting.title(),
          lifecycle.status(),
          lifecycle.allowedActions(),
          app.reviewReasons(),
          null,
          notRun(),
          null,
          null,
          null,
          null,
          List.of(),
          LlmTotals.of(List.of()),
          false);
    }
    if (runOpt.isEmpty() || trailOpt.isEmpty())
      throw new IllegalStateException(
          Invariants.CODE + " ExplanationAssembler.officialRun: pointer and trail disagree");
    ScreeningRun run = runOpt.get();
    ReadableTrail trail = trailOpt.get();

    EnumMap<Stage, Slot<ProfileMemento>> snaps = new EnumMap<>(Stage.class);
    EnumMap<Stage, Slot<StageRecord>> recs = new EnumMap<>(Stage.class);
    for (Stage s : Stage.values()) {
      snaps.put(s, readSnapshot(trail, s));
      if (s.isPipelineStage()) recs.put(s, readRecord(trail, s));
    }

    List<ExplanationGap> gaps = detectGaps(snaps, recs);
    Map<Stage, EntryOrigin> origins = new EnumMap<>(Stage.class);
    histories.entryOrigins(run.id()).forEach(o -> origins.put(o.stage(), o));

    List<StageExplanation> stages = new ArrayList<>(6);
    for (Stage k : Stage.pipeline()) {
      StageRecord record = recs.get(k).value();
      StageChange change = null;
      if (record != null && record.succeeded()) change = changeOf(k, snaps, app, gaps);
      ChangeDetails details = change == null ? null : details(change, snaps, app, posting);
      EntryOrigin origin = origins.get(k);
      boolean inherited = origin != null && origin.inherited();
      stages.add(
          new StageExplanation(
              k,
              k.number(),
              record,
              inherited,
              inherited ? origin.writerRunNumber() : null,
              entryOf(snaps.get(k).value(), run),
              change,
              details,
              change == null ? null : StageSummaries.describe(change, details)));
    }
    SnapshotEntry finalSnapshot = entryOf(snaps.get(Stage.COMPLETED).value(), run);

    CandidateProfile profile = null;
    if (run.outcome() == ApplicationStatus.SCORED) {
      try {
        profile = profiles.profileOf(run.id()).orElse(null);
        if (profile == null)
          gaps.add(new ExplanationGap(Stage.COMPLETED, GapSubject.PROFILE, "ERR-PROFILE-MISSING"));
      } catch (IllegalStateException e) {
        gaps.add(new ExplanationGap(Stage.COMPLETED, GapSubject.PROFILE, "ERR-PROFILE-CORRUPT"));
      }
    }
    gaps.forEach(
        g ->
            LOG.log(
                System.Logger.Level.WARNING,
                "event=explanation.gap applicationId="
                    + id.displayId()
                    + " run="
                    + run.id().value()
                    + " stage="
                    + g.stage()
                    + " subject="
                    + g.subject()
                    + " errorCode="
                    + g.errorCode()));

    List<StageRecord> presentRecords =
        recs.values().stream().map(Slot::value).filter(Objects::nonNull).toList();
    return new ExplanationReport(
        id,
        posting.id(),
        posting.title(),
        lifecycle.status(),
        lifecycle.allowedActions(),
        app.reviewReasons(),
        run,
        stages,
        finalSnapshot,
        profile == null ? null : profile.score(),
        profile == null ? null : profile.justification(),
        profile == null ? null : evidenceOf(profile, posting),
        gaps,
        LlmTotals.of(presentRecords),
        posting.updatedAt().isAfter(judgedAt(recs, run)));
  }

  // ---- slots ----

  /** value present, or errorCode = the missing/corrupt code; absent = value null and corrupt false. */
  private record Slot<T>(T value, String errorCode, boolean corrupt) {
    static <T> Slot<T> present(T v) {
      return new Slot<>(v, null, false);
    }

    boolean absent() {
      return value == null && !corrupt;
    }
  }

  private static Slot<ProfileMemento> readSnapshot(ReadableTrail trail, Stage s) {
    try {
      return Slot.present(trail.snapshotBefore(s));
    } catch (MissingSnapshotException e) {
      return new Slot<>(null, e.errorCode(), e.isCorrupt());
    }
  }

  private static Slot<StageRecord> readRecord(ReadableTrail trail, Stage s) {
    try {
      return Slot.present(trail.recordOf(s));
    } catch (MissingRecordException e) {
      return new Slot<>(null, e.errorCode(), e.isCorrupt());
    }
  }

  // ---- 7.5.3 gap rules G1..G6 ----

  private static List<ExplanationGap> detectGaps(
      Map<Stage, Slot<ProfileMemento>> snaps, Map<Stage, Slot<StageRecord>> recs) {
    Stage lastRecorded = null;
    for (Stage s : Stage.pipeline()) if (!recs.get(s).absent()) lastRecorded = s;
    List<ExplanationGap> gaps = new ArrayList<>();
    for (Stage s : Stage.pipeline()) {
      Slot<StageRecord> r = recs.get(s);
      Slot<ProfileMemento> m = snaps.get(s);
      if (r.corrupt()) gaps.add(new ExplanationGap(s, GapSubject.RECORD, r.errorCode())); // G1
      else if (r.absent()
          && ((lastRecorded != null && s.compareTo(lastRecorded) < 0) || m.value() != null))
        gaps.add(new ExplanationGap(s, GapSubject.RECORD, MissingRecordException.MISSING)); // G2
      if (m.corrupt())
        gaps.add(new ExplanationGap(s, GapSubject.SNAPSHOT_BEFORE, m.errorCode())); // G3
      else if (m.absent() && r.value() != null && r.value().succeeded())
        gaps.add(
            new ExplanationGap(
                s, GapSubject.SNAPSHOT_BEFORE, MissingSnapshotException.MISSING)); // G4
    }
    Slot<ProfileMemento> fin = snaps.get(Stage.COMPLETED);
    Slot<StageRecord> last = recs.get(Stage.JUSTIFICATION);
    if (fin.corrupt())
      gaps.add(
          new ExplanationGap(Stage.COMPLETED, GapSubject.FINAL_SNAPSHOT, fin.errorCode())); // G5
    else if (fin.absent() && last.value() != null && last.value().succeeded())
      gaps.add(
          new ExplanationGap(
              Stage.COMPLETED, GapSubject.FINAL_SNAPSHOT, MissingSnapshotException.MISSING)); // G6
    return gaps;
  }

  // ---- changes and details ----

  private static StageChange changeOf(
      Stage k,
      Map<Stage, Slot<ProfileMemento>> snaps,
      ApplicationRecord app,
      List<ExplanationGap> gaps) {
    ProfileMemento before = snaps.get(k).value();
    ProfileMemento after = snaps.get(k.next()).value();
    if (before != null && after != null) {
      try {
        return CandidateProfileBuilder.changeBetween(before, after);
      } catch (IllegalArgumentException e) {
        boolean fin = k.next() == Stage.COMPLETED;
        gaps.add(
            new ExplanationGap(
                k.next(),
                fin ? GapSubject.FINAL_SNAPSHOT : GapSubject.SNAPSHOT_BEFORE,
                "ERR-MEMENTO-FOREIGN"));
        return null;
      }
    }
    if (k == Stage.ANONYMIZATION
        && snaps.get(Stage.SKILL_EXTRACTION).absent()
        && app.anonymizedCv() != null)
      return CandidateProfileBuilder.anonymizationChange(
          app.anonymizedCv()); // paused after UC-01 (DEC-MEM-02)
    return null;
  }

  private static ChangeDetails details(
      StageChange change,
      Map<Stage, Slot<ProfileMemento>> snaps,
      ApplicationRecord app,
      JobPosting posting) {
    return switch (change) {
      case StageChange.Parsing p ->
          ChangeDetails.parsing(
              Optional.ofNullable(snaps.get(Stage.ANONYMIZATION).value())
                  .flatMap(ProfileMemento::redactedSummary)
                  .map(RedactedSummary::pageCount)
                  .orElse(null));
      case StageChange.Anonymization a -> {
        AnonymizedCv cv = app.anonymizedCv();
        boolean same =
            cv != null
                && cv.totalReplacements() == a.replacements()
                && cv.imagesRemoved() == a.imagesRemoved();
        yield ChangeDetails.anonymization(same ? cv.replacementCounts() : null);
      }
      case StageChange.Matching m -> {
        List<String> required = posting.required().stream().map(Requirement::id).toList();
        int met = (int) required.stream().filter(m.metIds()::contains).count();
        List<String> missing = required.stream().filter(m.notMetIds()::contains).toList();
        yield ChangeDetails.matching(
            met, required.size() - met - missing.size(), required.size(), missing);
      }
      case StageChange.SkillExtraction s -> ChangeDetails.none();
      case StageChange.Scoring s -> ChangeDetails.none();
      case StageChange.Justification j -> ChangeDetails.none();
    };
  }

  private SnapshotEntry entryOf(ProfileMemento m /* nullable */, ScreeningRun run) {
    if (m == null) return null;
    return SnapshotEntry.of(
        m, m.isRedacted() ? null : histories.snapshotDocument(run.id(), m.before()).orElse(null));
  }

  private static ExplanationEvidence evidenceOf(CandidateProfile profile, JobPosting posting) {
    List<ExplainedVerdict> rows =
        profile.match().verdicts().stream()
            .map(
                v ->
                    posting
                        .requirement(v.requirementId())
                        .map(r -> new ExplainedVerdict(v, r.text(), r.kind()))
                        .orElseGet(() -> new ExplainedVerdict(v, null, null)))
            .toList();
    return new ExplanationEvidence(profile.skills(), profile.match(), rows);
  }

  /** When the run judged the requirements: start of its MATCHING record, else the run start (7.5.4). */
  private static Instant judgedAt(Map<Stage, Slot<StageRecord>> recs, ScreeningRun run) {
    StageRecord matching = recs.get(Stage.MATCHING).value();
    return matching != null ? matching.startedAt() : run.startedAt();
  }

  private static List<StageExplanation> notRun() {
    return Stage.pipeline().stream()
        .map(s -> new StageExplanation(s, s.number(), null, false, null, null, null, null, null))
        .toList();
  }
}
