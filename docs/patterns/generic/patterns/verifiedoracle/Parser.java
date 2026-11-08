package patterns.verifiedoracle;

/** Pattern: Verified Oracle (Parser) - PAT-20. Mapping failures are StructuralViolationException (one loop). */
public interface Parser {
    <T> T parse(String payload, Class<T> type);
}
