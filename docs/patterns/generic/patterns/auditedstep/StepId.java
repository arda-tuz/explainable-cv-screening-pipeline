package patterns.auditedstep;

/** Pattern: Audited Step (StepId) - PAT-09. FINAL labels the snapshot taken after the last step. */
public record StepId(String name) {
    public static final StepId FINAL = new StepId("FINAL");
    public StepId {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("STEP_ID_BLANK");
    }
}
