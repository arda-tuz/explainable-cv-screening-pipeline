package patterns.sanitizedchannel;

/** Pattern: Sanitized Channel (finding) - PAT-21. Rule id + keyed finding key; never the matched text. */
public record Finding(String ruleId, String key, boolean hard) { }
