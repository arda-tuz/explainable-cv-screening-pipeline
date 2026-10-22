package tr.edu.etu.singleton.ecsp.anonymization.rules;

/**
 * A CharSequence that counts charAt calls and throws once a fixed budget is spent: the deterministic
 * replacement of a wall-clock regex deadline (java.util.regex has no timeout; J-6 forbids reading the clock).
 * One instance per detect call, never shared.
 */
final class BudgetedText implements CharSequence {
  static final long MAX_STEPS = 50_000_000L;

  private final String text;
  private long steps;

  private BudgetedText(String text) {
    this.text = text;
  }

  static BudgetedText of(String text) {
    return new BudgetedText(text);
  }

  @Override
  public char charAt(int index) {
    if (++steps > MAX_STEPS) throw new RuleBudgetExceededException();
    return text.charAt(index);
  }

  @Override
  public int length() {
    return text.length();
  }

  @Override
  public CharSequence subSequence(int start, int end) {
    return text.substring(start, end);
  }

  @Override
  public String toString() {
    return text;
  }

  long steps() {
    return steps;
  }
}
