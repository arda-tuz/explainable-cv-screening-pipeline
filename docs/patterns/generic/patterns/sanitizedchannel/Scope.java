package patterns.sanitizedchannel;

import java.util.Objects;

/** Pattern: Sanitized Channel (scope of one owner) - PAT-21. Owner + receipt + clearance. */
public record Scope(String owner, Receipt receipt, Clearance clearance) {
    public Scope { Objects.requireNonNull(owner); Objects.requireNonNull(receipt); Objects.requireNonNull(clearance); }
}
