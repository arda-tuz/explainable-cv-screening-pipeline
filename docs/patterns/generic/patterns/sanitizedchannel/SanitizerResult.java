package patterns.sanitizedchannel;

/** Output of the sanitizer: the sanitized document plus the keyed receipt of what was removed. */
public record SanitizerResult(SanitizedDocument document, Receipt receipt) { }
