package patterns.sanitizedchannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pattern: Sanitized Channel (Detector) - PAT-21. High precision; shared by inspection and egress scan. Package-private. */
final class Detector {
    private static final Pattern EMAIL = Pattern.compile("(?<![\\p{L}\\p{N}_.])[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}.-]+\\.[\\p{L}]{2,}");
    private static final Pattern WORD = Pattern.compile("\\p{L}{4,}");
    private final KeyedDigest digest;

    Detector(KeyedDigest digest) { this.digest = Objects.requireNonNull(digest); }

    List<Finding> scan(String text, Receipt receipt) {
        List<Finding> out = new ArrayList<>();
        Matcher m = EMAIL.matcher(text);
        while (m.find()) out.add(finding("EMAIL", m.group(), true));
        Matcher w = WORD.matcher(text);
        while (w.find()) {                                                 // a removed name, recognized without storing it
            String token = w.group().toLowerCase(Locale.ROOT);
            if (receipt.digests().contains(digest.digest(token))) out.add(finding("RECEIPT_NAME", token, true));
        }
        return List.copyOf(out);
    }

    private Finding finding(String ruleId, String matched, boolean hard) {
        return new Finding(ruleId, ruleId + ":" + digest.digest(matched), hard);
    }
}
