package patterns.sanitizedchannel;

/** Pattern: Sanitized Channel (Sanitizer) - PAT-21. Local; issues the receipt (rule 3). */
public interface Sanitizer<R> {
    SanitizerResult sanitize(R raw);
}
