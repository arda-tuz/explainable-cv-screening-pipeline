package patterns.sanitizedchannel;

import java.util.HashSet;
import java.util.Set;

/** Pattern: Sanitized Channel (RedactionReceipt) - PAT-21. Digests of removed values only. */
public record Receipt(Set<String> digests) {
    public Receipt { digests = Set.copyOf(digests); }
    public Receipt extendedWith(Set<String> more) {
        Set<String> all = new HashSet<>(digests); all.addAll(more); return new Receipt(all);
    }
}
