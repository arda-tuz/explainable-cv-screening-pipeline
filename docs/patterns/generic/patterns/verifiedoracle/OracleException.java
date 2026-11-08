package patterns.verifiedoracle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Pattern: Verified Oracle (Failure family) - PAT-20. Message = code only; every failure carries all attempts. */
public abstract sealed class OracleException extends RuntimeException
        permits OracleUnavailableException, InvalidAnswerException {
    private final String code;
    private final List<Attempt> attempts;

    protected OracleException(String code, List<Attempt> attempts) {
        super(code);
        this.code = Objects.requireNonNull(code);
        this.attempts = List.copyOf(attempts);
    }
    public final String code() { return code; }
    public final List<Attempt> attempts() { return attempts; }

    /** Same failure (same concrete type and code) with the attempts the caller already paid for in front. */
    public abstract OracleException withPriorAttempts(List<Attempt> prior);

    protected final List<Attempt> prepend(List<Attempt> prior) {
        List<Attempt> all = new ArrayList<>(prior);
        all.addAll(attempts);
        return all;
    }
}
