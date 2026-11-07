package patterns.verifiedoracle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Pattern: Verified Oracle (Coordinator) - PAT-20. The one bounded loop: ask, parse, verify, accept / correct / fail. */
public final class Coordinator<Q extends Question<Q>> {
    static final int MAX_CORRECTIONS = 1;                    // a requirement, not configuration (rule 4)
    static final int MAX_TRUNCATION_RETRIES = 1;             // independent of the correction (rule 8)

    private final Oracle<Q> oracle;
    private final Parser parser;

    public Coordinator(Oracle<Q> oracle, Parser parser) {
        this.oracle = Objects.requireNonNull(oracle);
        this.parser = Objects.requireNonNull(parser);
    }

    public <T> VerifiedAnswer<T> ask(Q question, Class<T> type, Verifier<T> verifier) {
        List<Attempt> attempts = new ArrayList<>();
        int truncationRetries = 0;                                          // summed over both asked questions
        Q round = question;                                                 // the original, then the one correction
        for (int corrections = 0; ; corrections++) {
            Verdict<T> verdict = null;
            Q current = round;
            for (int truncations = 0; verdict == null; truncations++) {    // rule 8: one doubled retry per asked question
                try {
                    verdict = attempt(current, type, verifier, attempts);
                } catch (TruncatedAnswerException t) {                      // visible and bounded
                    attempts.addAll(t.attempts());
                    if (truncations == MAX_TRUNCATION_RETRIES) throw new InvalidAnswerException("TRUNCATED", attempts);
                    truncationRetries++;
                    current = current.withOutputLimit(current.outputLimit() * 2);
                } catch (OracleException e) {                               // refusal, unavailable, blocked: never corrected
                    throw e.withPriorAttempts(attempts);                    // rule 6: no paid attempt is lost
                }
            }
            switch (verdict) {
                case Verdict.Accepted<T> a -> {
                    Map<String, String> repairs = new TreeMap<>(a.repairs());
                    if (truncationRetries > 0) repairs.put("truncationRetries", Integer.toString(truncationRetries));
                    return new VerifiedAnswer<>(a.value(), attempts, repairs, corrections);
                }
                case Verdict.Rejected<T> r -> {
                    if (corrections == MAX_CORRECTIONS) throw new InvalidAnswerException(codes(r.violations()), attempts);
                    round = question.withCorrection(CorrectionNote.from(r.violations()));   // from the ORIGINAL question; re-enters at the top (rule 5)
                }
            }
        }
    }

    /** One call. A structural failure becomes a Rejected value; every other OracleException propagates. */
    private <T> Verdict<T> attempt(Q q, Class<T> type, Verifier<T> verifier, List<Attempt> attempts) {
        try {
            RawAnswer raw = oracle.complete(q);
            attempts.add(raw.attempt());
            return verifier.verify(parser.parse(raw.payload(), type));
        } catch (StructuralViolationException e) {
            attempts.addAll(e.attempts());
            return new Verdict.Rejected<>(e.violations());
        }
    }

    private static String codes(List<Violation> violations) {
        return violations.stream().map(Violation::code).distinct().sorted().collect(Collectors.joining(","));
    }
}
