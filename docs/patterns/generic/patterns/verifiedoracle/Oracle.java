package patterns.verifiedoracle;

/** Pattern: Verified Oracle (Oracle) - PAT-20. Untrusted, non-deterministic; may throw any OracleException. */
public interface Oracle<Q extends Question<Q>> {
    RawAnswer complete(Q question);
}
