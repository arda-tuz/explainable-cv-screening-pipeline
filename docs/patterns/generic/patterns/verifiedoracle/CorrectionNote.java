package patterns.verifiedoracle;

import java.util.List;

/** Pattern: Verified Oracle (Corrector) - PAT-20. The only corrective text: codes, paths, caller-known ids. */
public final class CorrectionNote {
    private final String text;
    private CorrectionNote(String text) { this.text = text; }

    public static CorrectionNote from(List<Violation> violations) {
        if (violations.isEmpty()) throw new IllegalArgumentException("NOTHING_TO_CORRECT");
        StringBuilder sb = new StringBuilder("Your previous answer was rejected for these reasons:\n");
        violations.stream().limit(20).forEach(v -> sb.append("- ").append(v.code()).append(" at ").append(v.path())
                .append(v.knownId() == null ? "" : " (" + v.knownId() + ")").append('\n'));
        return new CorrectionNote(sb.append("Return a corrected, complete answer that conforms to the schema.").toString());
    }
    public String text() { return text; }
    @Override public String toString() { return "CorrectionNote[" + text.length() + " chars]"; }
}
