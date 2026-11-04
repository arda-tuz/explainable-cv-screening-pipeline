package demo.auditedstep;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import patterns.auditedstep.AuditContext;
import patterns.auditedstep.AuditTrail;
import patterns.auditedstep.AuditedStep;
import patterns.auditedstep.Comparison;
import patterns.auditedstep.DurableStore;
import patterns.auditedstep.MissingEntryException;
import patterns.auditedstep.OfficialTrail;
import patterns.auditedstep.Sandbox;
import patterns.auditedstep.ScratchTrail;
import patterns.auditedstep.Snapshot;
import patterns.auditedstep.Snapshotable;
import patterns.auditedstep.Step;
import patterns.auditedstep.StepId;
import patterns.auditedstep.StepRecord;
import patterns.auditedstep.StepSequence;

/**
 * Demo of PAT-09 Audited Step (generic form, 4.25.11): three steps, a failing step, an official replay, a redacted
 * replay point and a sandbox replay; explicit checks of the invariants I1-I6 (4.25.10). Prints ALL OK.
 * Run (repository root, dev container): see docs/patterns/generic/README.md.
 */
public final class Demo {
    static final StepId READ = new StepId("READ");
    static final StepId CLEAN = new StepId("CLEAN");
    static final StepId SCORE = new StepId("SCORE");

    /** The subject's state at one boundary; before READ it is redacted (kept for explanation, never a replay point). */
    record DocSnapshot(StepId before, String text, int score, boolean isRestorable) implements Snapshot { }

    /** The Originator: decides what is safe to store; restores only its own restorable snapshots. */
    static final class Doc implements Snapshotable<DocSnapshot> {
        String text;
        int score;

        Doc(String text) { this.text = text; }

        @Override public DocSnapshot createSnapshot(StepId before) {
            return before.equals(READ)
                    ? new DocSnapshot(before, "<redacted " + text.length() + " chars>", 0, false)   // raw input never stored
                    : new DocSnapshot(before, text, score, true);
        }

        @Override public void restore(DocSnapshot s) {
            if (!s.isRestorable()) throw new IllegalArgumentException("SNAPSHOT_REDACTED");
            text = s.text();
            score = s.score();
        }
    }

    /** One run: subject, trail, the policy of the scoring step and the halt flag. */
    static final class Ctx implements AuditContext<DocSnapshot> {
        private final Doc subject;
        private final AuditTrail<DocSnapshot> trail;
        final int pointsPerWord;                                  // the policy a what-if substitutes
        private String haltCode;

        Ctx(Doc subject, AuditTrail<DocSnapshot> trail, int pointsPerWord) {
            this.subject = subject; this.trail = trail; this.pointsPerWord = pointsPerWord;
        }

        @Override public Snapshotable<DocSnapshot> subject() { return subject; }
        @Override public AuditTrail<DocSnapshot> trail() { return trail; }
        @Override public boolean isHalted() { return haltCode != null; }
        @Override public void halt(StepId step, String errorCode) { haltCode = Objects.requireNonNull(errorCode); }
        Doc doc() { return subject; }
        String haltCode() { return haltCode; }
    }

    static final class Read extends AuditedStep<DocSnapshot, Ctx> {
        Read(Clock clock) { super(clock); }
        @Override public StepId id() { return READ; }
        @Override protected void checkPreconditions(Ctx ctx) {
            if (ctx.doc().text.isBlank()) throw new IllegalArgumentException("EMPTY_INPUT");
        }
        @Override protected List<String> perform(Ctx ctx) {
            ctx.doc().text = ctx.doc().text.strip();
            return List.of("chars=" + ctx.doc().text.length());
        }
        @Override protected String classify(RuntimeException e) { return "READ_PRECONDITION"; }
    }

    static final class Clean extends AuditedStep<DocSnapshot, Ctx> {
        Clean(Clock clock) { super(clock); }
        @Override public StepId id() { return CLEAN; }
        @Override protected List<String> perform(Ctx ctx) {
            ctx.doc().text = ctx.doc().text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            return List.of("words=" + ctx.doc().text.split(" ").length);
        }
    }

    static final class Score extends AuditedStep<DocSnapshot, Ctx> {
        Score(Clock clock) { super(clock); }
        @Override public StepId id() { return SCORE; }
        @Override protected List<String> perform(Ctx ctx) {
            if (ctx.pointsPerWord < 0) throw new IllegalStateException("text that must never reach the record");
            ctx.doc().score = ctx.pointsPerWord * ctx.doc().text.split(" ").length;
            return List.of("score=" + ctx.doc().score);
        }
        @Override protected String classify(RuntimeException e) { return "SCORE_POLICY_INVALID"; }
        @Override protected List<String> attemptsOf(RuntimeException e) { return List.of("attempt-1"); }
    }

    /** Accepts only the official trail type (rule S1); a ScratchTrail argument does not compile. */
    static final class MemoryStore implements DurableStore<DocSnapshot> {
        final List<OfficialTrail<DocSnapshot>> saved = new ArrayList<>();
        @Override public void save(OfficialTrail<DocSnapshot> trail) { saved.add(trail); }
    }

    public static void main(String[] args) {
        Checks c = new Checks();
        Clock clock = Clock.fixed(Instant.parse("2026-11-04T10:00:00Z"), ZoneOffset.UTC);
        List<Step<DocSnapshot, Ctx>> steps = List.of(new Read(clock), new Clean(clock), new Score(clock));
        StepSequence<DocSnapshot, Ctx> sequence = new StepSequence<>(steps);
        MemoryStore store = new MemoryStore();

        // 1. A full run: one record per step (I1), one before-snapshot per step (I2), a FINAL snapshot (I3).
        OfficialTrail<DocSnapshot> first = OfficialTrail.fresh();
        Ctx run = new Ctx(new Doc("  Java  Spring Docker  "), first, 2);
        sequence.run(run);
        c.check(!run.isHalted(), "full run is not halted");
        c.check(ids(first.records()).equals(List.of(READ, CLEAN, SCORE)), "I1: one record per executed step");
        c.check(first.records().stream().allMatch(StepRecord::succeeded), "I1: every record succeeded");
        c.check(befores(first.snapshots()).equals(List.of(READ, CLEAN, SCORE, StepId.FINAL)), "I2 + I3: 3 snapshots + FINAL");
        c.check(!first.snapshotBefore(READ).isRestorable(), "the snapshot before READ is redacted");
        c.check(first.snapshotBefore(CLEAN).text().equals("Java  Spring Docker"), "I2: the state before CLEAN");
        c.check(first.snapshotBefore(SCORE).text().equals("java spring docker"), "I2: the state before SCORE");
        c.check(first.snapshotBefore(StepId.FINAL).score() == 6, "I3: the FINAL snapshot holds the result");
        c.check(run.doc().score == 6, "score = 2 points x 3 words");
        store.save(first);

        // 2. Fail-stop (rule 3) with an evidence-carrying, message-free record (rule 5).
        OfficialTrail<DocSnapshot> failing = OfficialTrail.fresh();
        Ctx bad = new Ctx(new Doc("Java Spring"), failing, -1);
        sequence.run(bad);
        StepRecord failed = failing.recordOf(SCORE);
        c.check(bad.isHalted() && "SCORE_POLICY_INVALID".equals(bad.haltCode()), "the failing step halts the run");
        c.check(!failed.succeeded() && "SCORE_POLICY_INVALID".equals(failed.errorCode()), "I1: the failure has a record");
        c.check(failed.evidence().equals(List.of("attempt-1")), "rule 5: the failed attempt is kept as evidence");
        c.check(!failed.toString().contains("must never reach"), "rule 5: no exception message in the record");
        c.check(befores(failing.snapshots()).equals(List.of(READ, CLEAN, SCORE)), "I2 holds, I3: no FINAL after a halt");

        // A precondition failure: a record (I1) but no before-snapshot (I2 counts only steps that passed it).
        OfficialTrail<DocSnapshot> empty = OfficialTrail.fresh();
        Ctx blank = new Ctx(new Doc("   "), empty, 2);
        sequence.run(blank);
        c.check(ids(empty.records()).equals(List.of(READ)) && empty.snapshots().isEmpty(), "I1/I2 on a precondition failure");
        c.check(expect(MissingEntryException.class, () -> empty.snapshotBefore(READ)).equals("SNAPSHOT_MISSING"),
                "no snapshot before a step that failed its precondition");

        // 3. I4: the trail is append-only.
        DocSnapshot keptSnapshot = first.snapshotBefore(SCORE);
        StepRecord keptRecord = first.recordOf(SCORE);
        c.check(expect(IllegalStateException.class, () -> first.before(SCORE, new DocSnapshot(SCORE, "forged", 99, true)))
                .equals("TRAIL_APPEND_ONLY"), "I4: a second, different snapshot for a step is refused");
        c.check(expect(IllegalStateException.class, () -> first.after(StepRecord.success(SCORE, List.of("forged"),
                Duration.ZERO))).equals("TRAIL_APPEND_ONLY"), "I4: a second, different record for a step is refused");
        c.check(first.snapshotBefore(SCORE) == keptSnapshot && first.recordOf(SCORE) == keptRecord,
                "I4: the first entries are kept unchanged");
        c.check(first.snapshots().size() == 4 && first.records().size() == 3, "I4: no entry was added");

        // 4. Official replay from SCORE (rule 6): a fresh trail borrows READ and CLEAN by reference.
        OfficialTrail<DocSnapshot> retry = OfficialTrail.inheriting(first, sequence.idsBefore(SCORE), SCORE);
        c.check(retry.snapshotBefore(SCORE) == first.snapshotBefore(SCORE), "fork point read through from the parent");
        Ctx replay = new Ctx(new Doc("ignored: state comes from the snapshot"), retry, 3);
        sequence.replayFrom(SCORE, replay);
        c.check(retry.isInherited(READ) && retry.isInherited(CLEAN) && !retry.isInherited(SCORE), "READ, CLEAN inherited");
        c.check(retry.recordOf(CLEAN) == first.recordOf(CLEAN), "inherited entries are the parent's objects, not copies");
        c.check(retry.snapshotBefore(SCORE) != first.snapshotBefore(SCORE), "the replayed step wrote its own snapshot (I4 holds)");
        c.check(replay.doc().score == 9 && retry.snapshotBefore(StepId.FINAL).score() == 9, "the replay scored 9");
        c.check(first.recordOf(SCORE) == keptRecord && first.snapshotBefore(StepId.FINAL).score() == 6
                && first.records().size() == 3, "the parent trail is unchanged by the replay");
        store.save(retry);

        // 5. I5: a redacted snapshot is never a replay point.
        OfficialTrail<DocSnapshot> fromStart = OfficialTrail.inheriting(first, sequence.idsBefore(READ), READ);
        c.check(expect(IllegalStateException.class,
                () -> sequence.replayFrom(READ, new Ctx(new Doc("x"), fromStart, 2))).equals("REPLAY_REDACTED"),
                "I5: replay from the redacted snapshot before READ is refused");
        c.check(fromStart.records().isEmpty(), "I5: nothing was written by the refused replay");

        // 6. Sandboxed variant: a what-if with another policy writes only to a scratch overlay (rule S1, S2).
        Sandbox<DocSnapshot, Ctx, Integer> sandbox = new Sandbox<>(sequence);
        Comparison<Integer> what = sandbox.replay(first, SCORE, run.doc().score,
                scratch -> new Ctx(new Doc("unused"), scratch, 5),
                ctx -> Optional.of(ctx.doc().score), Ctx::haltCode);
        c.check(what.official() == 6 && what.variantOutcome().orElseThrow() == 15, "what-if: 6 officially, 15 with 5 points");
        c.check(ids(what.sandboxRecords()).equals(List.of(SCORE)), "rule S2: the comparison carries only the sandbox's own records");
        c.check(first.records().size() == 3 && first.snapshots().size() == 4 && first.recordOf(SCORE) == keptRecord
                && first.snapshotBefore(StepId.FINAL).score() == 6, "the official trail is unchanged by the what-if");
        Comparison<Integer> halted = sandbox.replay(first, SCORE, 6,
                scratch -> new Ctx(new Doc("unused"), scratch, -1), ctx -> Optional.of(ctx.doc().score), Ctx::haltCode);
        c.check(halted.variantOutcome().isEmpty() && "SCORE_POLICY_INVALID".equals(halted.haltCode()), "a halted what-if");

        // 7. I6 and rule 4 are compile-time guarantees; their declarations are checked here.
        List<Class<?>[]> saves = Arrays.stream(DurableStore.class.getMethods())
                .filter(m -> m.getName().equals("save")).map(Method::getParameterTypes).toList();
        c.check(saves.size() == 1 && Arrays.equals(saves.get(0), new Class<?>[] {OfficialTrail.class}),
                "I6: the durable store has one save, and it takes OfficialTrail only");
        c.check(!OfficialTrail.class.isAssignableFrom(ScratchTrail.class) && Modifier.isFinal(OfficialTrail.class.getModifiers()),
                "I6: a ScratchTrail is not an OfficialTrail, and OfficialTrail cannot be subclassed");
        c.check(Arrays.equals(AuditTrail.class.getPermittedSubclasses(), new Class<?>[] {OfficialTrail.class, ScratchTrail.class}),
                "rule 6: the trail is sealed (official, scratch)");
        c.check(Arrays.equals(Step.class.getPermittedSubclasses(), new Class<?>[] {AuditedStep.class}),
                "rule 4: only the audited template can be a step");
        c.check(store.saved.size() == 2, "only official trails were saved");

        System.out.println(c.passed + " checks passed");
        System.out.println("ALL OK");
    }

    /** Counts the explicit checks of one demo run; a failed check ends the program with a non-zero exit code. */
    private static final class Checks {
        private int passed;

        void check(boolean condition, String what) {
            if (!condition) throw new AssertionError("FAILED: " + what);
            passed++;
        }
    }

    /** Runs the action, expects the exception type and returns its message (the code). */
    private static String expect(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            if (type.isInstance(e)) return String.valueOf(e.getMessage());
            throw new AssertionError("FAILED: expected " + type.getSimpleName() + " but got " + e.getClass().getSimpleName());
        }
        throw new AssertionError("FAILED: expected " + type.getSimpleName());
    }

    private static List<StepId> ids(List<StepRecord> records) { return records.stream().map(StepRecord::step).toList(); }

    private static List<StepId> befores(List<DocSnapshot> snapshots) { return snapshots.stream().map(DocSnapshot::before).toList(); }
}
