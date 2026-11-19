package patterns.sanitizedchannel.channel;

import java.util.List;
import java.util.function.UnaryOperator;
import patterns.sanitizedchannel.Gatekeeper;

/** Pattern: Sanitized Channel (BoundaryAssembler) - PAT-21. The only constructor of the chain; the guard is always outermost. */
public final class BoundaryAssembler {
    private BoundaryAssembler() { }

    /** innerLayers are applied innermost first (e.g. log, retry, cache); the guard cannot be omitted or moved inward. */
    public static Sink assemble(Sink transport, Gatekeeper gate, List<UnaryOperator<Sink>> innerLayers) {
        Sink s = transport;
        for (UnaryOperator<Sink> layer : innerLayers) s = layer.apply(s);
        return new BoundaryGuard(s, gate);
    }
}
