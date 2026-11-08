package patterns.verifiedoracle;

import java.util.List;

/** Final failure about the answer itself (exhausted correction, refusal, second truncation). */
public non-sealed class InvalidAnswerException extends OracleException {
    public InvalidAnswerException(String code, List<Attempt> attempts) { super(code, attempts); }
    @Override public InvalidAnswerException withPriorAttempts(List<Attempt> prior) {
        return new InvalidAnswerException(code(), prepend(prior));
    }
}
