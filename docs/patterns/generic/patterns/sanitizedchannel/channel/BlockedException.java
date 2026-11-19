package patterns.sanitizedchannel.channel;

import java.util.List;
import java.util.Objects;

/** Fail-closed result of the boundary: code, input name and rule ids only; never matched text. */
public final class BlockedException extends RuntimeException {
    private final String input;
    private final List<String> ruleIds;
    public BlockedException(String code, String input, List<String> ruleIds) {
        super(code); this.input = Objects.requireNonNull(input); this.ruleIds = List.copyOf(ruleIds);
    }
    public String input() { return input; }
    public List<String> ruleIds() { return ruleIds; }
}
