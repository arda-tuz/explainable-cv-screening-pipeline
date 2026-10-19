package tr.edu.etu.singleton.ecsp.kernel;

public record PostingId(long value) {
  public PostingId {
    Invariants.atLeast(value, 1L, "PostingId.value");
  }
}
