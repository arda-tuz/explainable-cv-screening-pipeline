package patterns.sanitizedchannel;

import java.util.Objects;

/** Pattern: Sanitized Channel (ClearedValue) - PAT-21. Opaque, owner-bound; only the Gatekeeper can mint one. */
public final class ClearedValue {
    private final String value;
    private final Scope scope;

    ClearedValue(String value, Scope scope) {                              // package-private: sole minter is Gatekeeper
        this.value = Objects.requireNonNull(value); this.scope = Objects.requireNonNull(scope);
    }
    public String owner() { return scope.owner(); }
    public String value() { return value; }
    Scope scope() { return scope; }
    @Override public boolean equals(Object o) { return o instanceof ClearedValue c && value.equals(c.value) && scope.equals(c.scope); }
    @Override public int hashCode() { return Objects.hash(value, scope); }
    @Override public String toString() { return "ClearedValue[" + scope.owner() + ", " + value.length() + " chars]"; }
}
