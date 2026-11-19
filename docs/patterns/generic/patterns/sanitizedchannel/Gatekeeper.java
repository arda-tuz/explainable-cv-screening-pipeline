package patterns.sanitizedchannel;

import java.util.List;
import java.util.Objects;

/** Pattern: Sanitized Channel (Gatekeeper, sole minter) - PAT-21. Imports no channel type. */
public final class Gatekeeper {
    private final Detector detector;

    Gatekeeper(Detector detector) { this.detector = Objects.requireNonNull(detector); }    // package-private

    /** The only public way to build a gate: always the high-precision detector. Called by the composition root only. */
    public static Gatekeeper standard(KeyedDigest digest) { return new Gatekeeper(new Detector(digest)); }

    /** Rule 2: the one inspection at the source. */
    public Inspection inspect(Scope scope, SanitizedDocument doc) {
        List<Finding> open = openFindings(doc.text(), scope);
        return open.isEmpty() ? new Inspection.Clean() : new Inspection.Quarantined(open);
    }
    /** Rule 6: re-mint stored sanitizer output, owner-bound; no scan (the egress scan follows). */
    public ClearedValue mint(Scope scope, SanitizedDocument doc) { return new ClearedValue(doc.text(), scope); }
    /** Rule 6: a value derived from the oracle for the same owner; no scan (the egress scan follows). */
    public ClearedValue mintDerived(Scope scope, String derived) { return new ClearedValue(derived, scope); }
    /** Rule 4: the egress scan, used only by the BoundaryGuard. Empty = clean. */
    public List<Finding> scan(ClearedValue value) { return openFindings(value.value(), value.scope()); }

    private List<Finding> openFindings(String text, Scope scope) {
        return detector.scan(text, scope.receipt()).stream()
                .filter(Finding::hard)
                .filter(f -> !scope.clearance().acknowledges(f))
                .toList();
    }
}
