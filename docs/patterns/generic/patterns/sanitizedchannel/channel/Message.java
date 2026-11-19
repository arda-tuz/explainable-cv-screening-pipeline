package patterns.sanitizedchannel.channel;

import java.util.Objects;

/** Pattern: Sanitized Channel (Channel message) - PAT-21. Carries the owner the payload claims to belong to. */
public record Message(String owner, ChannelPayload payload) {
    public Message { Objects.requireNonNull(owner); Objects.requireNonNull(payload); }
}
