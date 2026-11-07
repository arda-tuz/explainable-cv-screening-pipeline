package patterns.verifiedoracle;

import java.util.List;

/** The answer hit the output limit; re-asked once with a doubled limit (rule 8). */
public final class TruncatedAnswerException extends InvalidAnswerException {
    public TruncatedAnswerException(List<Attempt> attempts) { super("TRUNCATED", attempts); }
    @Override public TruncatedAnswerException withPriorAttempts(List<Attempt> prior) {
        return new TruncatedAnswerException(prepend(prior));
    }
}
