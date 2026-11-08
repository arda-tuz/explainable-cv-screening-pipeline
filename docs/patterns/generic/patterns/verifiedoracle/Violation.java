package patterns.verifiedoracle;

import java.util.Objects;

/** Pattern: Verified Oracle (Violation) - PAT-20. Fixed vocabulary; knownId only for ids the CALLER generated. */
public record Violation(String code, String path, String knownId /* nullable */) {
    public Violation { Objects.requireNonNull(code); Objects.requireNonNull(path); }
    public static Violation of(String code, String path) { return new Violation(code, path, null); }
}
