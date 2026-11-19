package patterns.sanitizedchannel.channel;

/** The external sink port (in ECSP: LlmClient). */
public interface Sink {
    String send(Message message);
}
