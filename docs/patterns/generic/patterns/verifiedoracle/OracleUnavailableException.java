package patterns.verifiedoracle;

import java.util.List;

/** Oracle unreachable, out of budget or blocked: not correctable. */
public final class OracleUnavailableException extends OracleException {
    public OracleUnavailableException(String code, List<Attempt> attempts) { super(code, attempts); }
    @Override public OracleUnavailableException withPriorAttempts(List<Attempt> prior) {
        return new OracleUnavailableException(code(), prepend(prior));
    }
}
