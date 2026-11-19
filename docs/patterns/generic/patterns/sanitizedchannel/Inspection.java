package patterns.sanitizedchannel;

import java.util.List;

/** Pattern: Sanitized Channel (Gatekeeper verdict at the source) - PAT-21. */
public sealed interface Inspection {
    record Clean() implements Inspection { }
    record Quarantined(List<Finding> findings) implements Inspection {
        public Quarantined { findings = List.copyOf(findings); }
    }
}
