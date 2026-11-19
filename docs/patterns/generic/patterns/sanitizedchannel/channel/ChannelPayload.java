package patterns.sanitizedchannel.channel;

import java.util.List;
import java.util.Objects;

/** Pattern: Sanitized Channel (ChannelPayload) - PAT-21. Rendered text + the tagged inputs it was built from. */
public final class ChannelPayload {
    private final String text;
    private final List<ChannelInput> inputs;

    ChannelPayload(String text, List<ChannelInput> inputs) {             // package-private: only ChannelBuilder
        this.text = Objects.requireNonNull(text); this.inputs = List.copyOf(inputs);
    }
    public String text() { return text; }
    public List<ChannelInput> inputs() { return inputs; }
    public List<ChannelInput.Candidate> candidateInputs() {
        return inputs.stream().<ChannelInput.Candidate>mapMulti((i, sink) -> {
            if (i instanceof ChannelInput.Candidate c) sink.accept(c);
        }).toList();
    }
    @Override public boolean equals(Object o) { return o instanceof ChannelPayload p && text.equals(p.text) && inputs.equals(p.inputs); }
    @Override public int hashCode() { return Objects.hash(text, inputs); }
    @Override public String toString() { return "ChannelPayload[" + inputs.size() + " inputs]"; }
}
