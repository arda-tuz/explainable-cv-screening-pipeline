package patterns.verifiedoracle;

/** Pattern: Verified Oracle (Question) - PAT-20. Immutable; derivations return new questions with new ids. */
public interface Question<Q extends Question<Q>> {
    String id();
    int outputLimit();
    Q withCorrection(CorrectionNote note);       // id + "-c1"; the note is appended, so the cache key changes
    Q withOutputLimit(int limit);                // id + "-t1"
}
