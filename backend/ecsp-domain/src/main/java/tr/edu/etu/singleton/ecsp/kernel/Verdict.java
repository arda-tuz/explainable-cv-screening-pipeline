package tr.edu.etu.singleton.ecsp.kernel;

public enum Verdict {
  MET(1.0),
  PARTIAL(0.5),
  NOT_MET(0.0);

  private final double credit;

  Verdict(double credit) {
    this.credit = credit;
  }

  /** 12.3, F-1: credit 1.0 / 0.5 / 0.0. */
  public double credit() {
    return credit;
  }
}
