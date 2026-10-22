package tr.edu.etu.singleton.ecsp.anonymization.rules;

/** A leaf exceeded its character-inspection budget (pathological input). Message = error code only (J-9). */
public final class RuleBudgetExceededException extends RuntimeException {
  public static final String CODE = "ERR-ANON-RULE-BUDGET";

  public RuleBudgetExceededException() {
    super(CODE, null, false, false);
  }
}
