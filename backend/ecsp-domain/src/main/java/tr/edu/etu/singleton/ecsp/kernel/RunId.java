package tr.edu.etu.singleton.ecsp.kernel;

public record RunId(long value) {
  public RunId {
    Invariants.atLeast(value, 1L, "RunId.value");
  }
}
