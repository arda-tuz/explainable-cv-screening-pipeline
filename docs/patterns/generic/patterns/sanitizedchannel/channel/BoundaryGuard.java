package patterns.sanitizedchannel.channel;

import java.util.List;
import java.util.Objects;
import patterns.sanitizedchannel.Finding;
import patterns.sanitizedchannel.Gatekeeper;

/** Pattern: Sanitized Channel (BoundaryGuard) - PAT-21; Decorator (ConcreteDecorator). Outermost, mandatory, package-private. */
final class BoundaryGuard extends SinkDecorator {
    private final Gatekeeper gate;

    BoundaryGuard(Sink inner, Gatekeeper gate) { super(inner); this.gate = Objects.requireNonNull(gate); }

    @Override public String send(Message message) {
        for (ChannelInput.Candidate c : message.payload().candidateInputs()) {
            if (!c.value().owner().equals(message.owner()))                       // provenance (team rule c)
                throw new BlockedException("PROVENANCE", c.name(), List.of());
            List<Finding> open = gate.scan(c.value());                            // the one egress scan
            if (!open.isEmpty())
                throw new BlockedException("BLOCKED", c.name(), open.stream().map(Finding::ruleId).distinct().sorted().toList());
        }
        return inner.send(message);                                               // trusted inputs are never scanned
    }
}
