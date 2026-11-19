package patterns.sanitizedchannel;

import java.util.Set;

/** Pattern: Sanitized Channel (Clearance) - PAT-21. Finding keys a human reviewer acknowledged (rule 5). */
public record Clearance(Set<String> acknowledgedKeys) {
    public Clearance { acknowledgedKeys = Set.copyOf(acknowledgedKeys); }
    public static Clearance none() { return new Clearance(Set.of()); }
    public static Clearance confirmedByReviewer(Set<String> keys) { return new Clearance(keys); }
    public boolean acknowledges(Finding f) { return acknowledgedKeys.contains(f.key()); }
}
