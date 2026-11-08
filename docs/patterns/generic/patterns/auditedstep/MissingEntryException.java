package patterns.auditedstep;

/** Thrown when a trail has no entry for a step (no snapshot to replay from, no record to show). Message = code only. */
public final class MissingEntryException extends RuntimeException {
    public MissingEntryException(String code) { super(code); }
}
