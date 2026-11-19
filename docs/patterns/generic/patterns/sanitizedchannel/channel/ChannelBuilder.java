package patterns.sanitizedchannel.channel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pattern: Sanitized Channel (ChannelBuilder, sole payload builder) - PAT-21. Strict single-pass rendering. */
public final class ChannelBuilder {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([a-z][a-z0-9_]*)}}");

    public ChannelPayload render(String template, List<ChannelInput> inputs) {
        Map<String, ChannelInput> byName = new HashMap<>();
        for (ChannelInput i : inputs)
            if (byName.put(i.name(), i) != null) throw new IllegalArgumentException("INPUT_DUPLICATE");
        Set<String> used = new HashSet<>();
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            ChannelInput input = byName.get(m.group(1));
            if (input == null) throw new IllegalArgumentException("PLACEHOLDER_UNDECLARED");
            used.add(input.name());
            m.appendReplacement(out, Matcher.quoteReplacement(input.text()));   // values are never re-scanned: "{{x}}" in data stays inert
        }
        m.appendTail(out);
        if (!used.equals(byName.keySet())) throw new IllegalArgumentException("INPUT_UNUSED");
        return new ChannelPayload(out.toString(), inputs);
    }
}
