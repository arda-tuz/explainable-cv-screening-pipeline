package patterns.sanitizedchannel;

import java.util.Objects;

/** Pattern: Sanitized Channel (sanitizer output type) - PAT-21. Minting accepts only this type, never raw text. */
public record SanitizedDocument(String text) {
    public SanitizedDocument { Objects.requireNonNull(text); }
    @Override public String toString() { return "SanitizedDocument[" + text.length() + " chars]"; }
}
