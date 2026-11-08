package demo.verifiedoracle;

import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import patterns.verifiedoracle.Attempt;
import patterns.verifiedoracle.Coordinator;
import patterns.verifiedoracle.CorrectionNote;
import patterns.verifiedoracle.InvalidAnswerException;
import patterns.verifiedoracle.Oracle;
import patterns.verifiedoracle.OracleException;
import patterns.verifiedoracle.OracleUnavailableException;
import patterns.verifiedoracle.Parser;
import patterns.verifiedoracle.Question;
import patterns.verifiedoracle.RawAnswer;
import patterns.verifiedoracle.StructuralViolationException;
import patterns.verifiedoracle.TruncatedAnswerException;
import patterns.verifiedoracle.Verdict;
import patterns.verifiedoracle.VerifiedAnswer;
import patterns.verifiedoracle.Verifier;
import patterns.verifiedoracle.Violation;

/**
 * Demo of PAT-20 Verified Oracle (generic form, 4.26.11): a scripted oracle answers claims about a CV; the
 * Coordinator repairs, corrects once, re-asks once on truncation and keeps every paid attempt; the Arbiter computes
 * the number in Java. Explicit checks of rules 1, 3, 4, 6, 7 and 8 (4.26.5). Prints ALL OK.
 * Run (repository root, dev container): see docs/patterns/generic/README.md.
 */
public final class Demo {

    static final String CV = "Java developer since 2019. Built REST services in Java. Wrote SQL reports for finance.";
    static final String GOOD = "java:5:Built REST services in Java;sql:2:Wrote SQL reports for finance";
    static final String HALF = "java:5:Built REST services in Java;kotlin:9:Led the Kotlin guild";
    static final String FAKE = "kotlin:9:Led the Kotlin guild;go:7:Wrote Go services";

    /** The Question: id, prompt, output limit; derivations append -c1 / -t1 and never edit this instance. */
    record Ask(String id, String prompt, int outputLimit) implements Question<Ask> {
        @Override public Ask withCorrection(CorrectionNote note) { return new Ask(id + "-c1", prompt + "\n" + note.text(), outputLimit); }
        @Override public Ask withOutputLimit(int limit) { return new Ask(id + "-t1", prompt, limit); }
    }

    record Claim(String skill, int years, String quote) { }

    record Claims(List<Claim> items) { Claims { items = List.copyOf(items); } }

    /** The Oracle: one scripted step per call ("ok:<payload>", "truncated", "refused", "malformed"); records the questions. */
    static final class ScriptedOracle implements Oracle<Ask> {
        final Deque<String> steps;
        final List<Ask> asked = new ArrayList<>();

        ScriptedOracle(String... steps) { this.steps = new ArrayDeque<>(Arrays.asList(steps)); }

        @Override public RawAnswer complete(Ask q) {
            asked.add(q);
            Attempt paid = new Attempt(q.id(), "PAID", 120);
            String step = Objects.requireNonNull(steps.poll(), "no scripted step left");
            return switch (step) {
                case "truncated" -> throw new TruncatedAnswerException(List.of(paid));
                case "refused" -> throw new InvalidAnswerException("REFUSED", List.of(paid));
                case "unavailable" -> throw new OracleUnavailableException("UNAVAILABLE", List.of());
                case "malformed" -> throw new StructuralViolationException(List.of(Violation.of("SCHEMA", "$.items")), List.of(paid));
                default -> new RawAnswer(step.substring("ok:".length()), paid);
            };
        }

        List<String> ids() { return asked.stream().map(Ask::id).toList(); }
    }

    /** The Parser: "skill:years:quote;..." -> Claims. */
    static final Parser PARSER = new Parser() {
        @Override public <T> T parse(String payload, Class<T> type) {
            List<Claim> items = new ArrayList<>();
            for (String part : payload.split(";")) {
                String[] f = part.split(":", 3);
                items.add(new Claim(f[0], Integer.parseInt(f[1]), f[2]));
            }
            return type.cast(new Claims(items));
        }
    };

    /** ConcreteVerifier: quotes must occur in the local source; repair (drop) or reject (all fail). */
    static Verifier<Claims> evidenceIn(String source) {
        return c -> {
            List<Claim> kept = c.items().stream().filter(i -> source.contains(i.quote())).toList();
            int dropped = c.items().size() - kept.size();
            if (dropped > 0 && kept.isEmpty())
                return new Verdict.Rejected<>(List.of(Violation.of("EVIDENCE_NOT_FOUND", "$.items[*].quote")));
            return new Verdict.Accepted<>(new Claims(kept), Map.of("dropped", Integer.toString(dropped)));
        };
    }

    /** Arbiter: Java computes the number from verified claims only. */
    static int totalYears(Claims verified) { return verified.items().stream().mapToInt(Claim::years).sum(); }

    public static void main(String[] args) {
        Checks c = new Checks();
        Ask q = new Ask("q", "List the skills of the CV with a verbatim quote each.", 100);

        // rule 3: a partly fabricated answer is repaired (dropped item counted), no correction, one call
        ScriptedOracle o1 = new ScriptedOracle("ok:" + HALF);
        VerifiedAnswer<Claims> v1 = new Coordinator<>(o1, PARSER).ask(q, Claims.class, evidenceIn(CV));
        c.check(v1.value().items().size() == 1 && v1.repairs().equals(Map.of("dropped", "1")), "rule 3: repair drops the unverifiable claim");
        c.check(v1.corrections() == 0 && v1.attempts().size() == 1, "rule 3: a repair needs no correction");
        c.check(totalYears(v1.value()) == 5, "rule 1: the Arbiter counts verified claims only");

        // rule 4: all quotes fail -> rejected, corrected once with a new id; the note holds codes and paths only
        ScriptedOracle o2 = new ScriptedOracle("ok:" + FAKE, "ok:" + GOOD);
        VerifiedAnswer<Claims> v2 = new Coordinator<>(o2, PARSER).ask(q, Claims.class, evidenceIn(CV));
        c.check(o2.ids().equals(List.of("q", "q-c1")), "rule 4: the corrective question has a new id");
        c.check(v2.corrections() == 1 && v2.attempts().size() == 2 && totalYears(v2.value()) == 7, "rule 4: correct once, then accept");
        c.check(o2.asked.get(1).prompt().contains("- EVIDENCE_NOT_FOUND at $.items[*].quote")
                && !o2.asked.get(1).prompt().contains("Kotlin"), "rule 4: the note never quotes the answer");

        // rule 4 + 6: exhaustion fails with both paid attempts
        ScriptedOracle o3 = new ScriptedOracle("ok:" + FAKE, "malformed");
        InvalidAnswerException e3 = expect(InvalidAnswerException.class, () -> new Coordinator<>(o3, PARSER).ask(q, Claims.class, evidenceIn(CV)));
        c.check(e3.code().equals("SCHEMA") && e3.attempts().size() == 2, "rule 6: exhaustion keeps both attempts");

        // rule 7 + 6: a refusal after a rejection is not corrected and keeps both attempts
        ScriptedOracle o4 = new ScriptedOracle("ok:" + FAKE, "refused");
        InvalidAnswerException e4 = expect(InvalidAnswerException.class, () -> new Coordinator<>(o4, PARSER).ask(q, Claims.class, evidenceIn(CV)));
        c.check(e4.code().equals("REFUSED") && e4.attempts().size() == 2 && o4.ids().equals(List.of("q", "q-c1")), "rule 7: refusal after rejection");

        // an unavailable oracle keeps its type and the attempts already paid for
        ScriptedOracle o5 = new ScriptedOracle("ok:" + FAKE, "unavailable");
        OracleUnavailableException e5 = expect(OracleUnavailableException.class, () -> new Coordinator<>(o5, PARSER).ask(q, Claims.class, evidenceIn(CV)));
        c.check(e5.code().equals("UNAVAILABLE") && e5.attempts().size() == 1, "rule 6: same type, attempts prepended");

        // rule 8: truncation, then correction (the correction is built from the original question)
        ScriptedOracle o6 = new ScriptedOracle("truncated", "ok:" + FAKE, "ok:" + GOOD);
        VerifiedAnswer<Claims> v6 = new Coordinator<>(o6, PARSER).ask(q, Claims.class, evidenceIn(CV));
        c.check(o6.ids().equals(List.of("q", "q-t1", "q-c1")), "rule 8: q, q-t1, q-c1");
        c.check(o6.asked.get(1).outputLimit() == 200 && o6.asked.get(2).outputLimit() == 100, "rule 8: doubled limit; correction from the original");
        c.check(v6.repairs().get("truncationRetries").equals("1"), "rule 8: the truncation is visible as a repair fact");

        // rule 8: correction, then truncation of the corrective question
        ScriptedOracle o7 = new ScriptedOracle("ok:" + FAKE, "truncated", "ok:" + GOOD);
        new Coordinator<>(o7, PARSER).ask(q, Claims.class, evidenceIn(CV));
        c.check(o7.ids().equals(List.of("q", "q-c1", "q-c1-t1")), "rule 8: q, q-c1, q-c1-t1");

        // rule 8: the worst case is four calls (DEC-PAT-38)
        ScriptedOracle o8 = new ScriptedOracle("truncated", "ok:" + FAKE, "truncated", "ok:" + GOOD);
        VerifiedAnswer<Claims> v8 = new Coordinator<>(o8, PARSER).ask(q, Claims.class, evidenceIn(CV));
        c.check(o8.ids().equals(List.of("q", "q-t1", "q-c1", "q-c1-t1")), "rule 8: worst case q, q-t1, q-c1, q-c1-t1");
        c.check(v8.attempts().size() == 4 && v8.repairs().get("truncationRetries").equals("2"), "rule 8: four paid attempts, truncationRetries=2");

        // rule 8: a second truncation of the same question fails
        ScriptedOracle o9 = new ScriptedOracle("truncated", "truncated");
        InvalidAnswerException e9 = expect(InvalidAnswerException.class, () -> new Coordinator<>(o9, PARSER).ask(q, Claims.class, evidenceIn(CV)));
        c.check(e9.code().equals("TRUNCATED") && e9.attempts().size() == 2, "rule 8: second truncation fails with both attempts");

        // structure: the corrector cannot be fed free text; the failure family and the verdict are closed
        c.check(Arrays.stream(CorrectionNote.class.getDeclaredConstructors()).allMatch(k -> Modifier.isPrivate(k.getModifiers())),
                "rule 4: CorrectionNote has only a private constructor");
        c.check(OracleException.class.isSealed() && Verdict.class.isSealed(), "the failure family and the verdict are sealed");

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

    /** Runs the action and returns the expected exception. */
    private static <E extends RuntimeException> E expect(Class<E> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            if (type.isInstance(e)) return type.cast(e);
            throw new AssertionError("FAILED: expected " + type.getSimpleName() + " but got " + e.getClass().getSimpleName());
        }
        throw new AssertionError("FAILED: expected " + type.getSimpleName());
    }
}
