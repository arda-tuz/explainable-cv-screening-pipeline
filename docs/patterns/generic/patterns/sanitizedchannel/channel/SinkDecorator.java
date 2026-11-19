package patterns.sanitizedchannel.channel;

import java.util.Objects;

/** Pattern: Decorator (Decorator) - PAT-08 role in the generic form. */
public abstract class SinkDecorator implements Sink {
    protected final Sink inner;
    protected SinkDecorator(Sink inner) { this.inner = Objects.requireNonNull(inner); }
}
