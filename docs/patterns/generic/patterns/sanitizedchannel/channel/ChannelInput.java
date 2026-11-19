package patterns.sanitizedchannel.channel;

import java.util.Objects;
import patterns.sanitizedchannel.ClearedValue;

/** Pattern: Sanitized Channel (ChannelInput, origin-tagged) - PAT-21. */
public sealed interface ChannelInput permits ChannelInput.Trusted, ChannelInput.Candidate {
    String name();
    String text();
    enum Origin { SYSTEM, POSTING, JAVA_DERIVED }
    record Trusted(String name, String text, Origin origin) implements ChannelInput {
        public Trusted { Objects.requireNonNull(name); Objects.requireNonNull(text); Objects.requireNonNull(origin); }
    }
    record Candidate(String name, ClearedValue value) implements ChannelInput {
        public Candidate { Objects.requireNonNull(name); Objects.requireNonNull(value); }
        @Override public String text() { return value.value(); }
        @Override public String toString() { return "Candidate[" + name + "]"; }
    }
}
