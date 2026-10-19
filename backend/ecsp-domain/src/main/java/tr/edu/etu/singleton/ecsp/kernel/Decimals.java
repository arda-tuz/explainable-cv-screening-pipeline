package tr.edu.etu.singleton.ecsp.kernel;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The one rounding rule of ECSP ("1 decimal", 12.3, F-11). scoring.Scores.round1 delegates here. */
public final class Decimals {
  private Decimals() {}

  /** BigDecimal.valueOf uses the shortest decimal representation, so 0.15 -> 0.2 and 86.45 -> 86.5 (HALF_UP). */
  public static double round1(double value) {
    if (!Double.isFinite(value))
      throw Invariants.violation("Decimals.round1", "value must be finite");
    return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
  }

  public static boolean hasAtMostOneDecimal(double value) {
    return Double.isFinite(value) && round1(value) == value;
  }
}
