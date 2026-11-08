package patterns.verifiedoracle;

/** Pattern: Verified Oracle (attempt evidence) - PAT-20. One paid call; ids, outcome and cost only. */
public record Attempt(String questionId, String outcome, long costMicros) { }
