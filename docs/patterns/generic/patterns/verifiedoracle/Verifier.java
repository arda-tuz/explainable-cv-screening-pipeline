package patterns.verifiedoracle;

/** Pattern: Verified Oracle (Verifier) - PAT-20. Pure: built with local evidence, no I/O, no clock. */
@FunctionalInterface
public interface Verifier<T> {
    Verdict<T> verify(T candidate);
}
