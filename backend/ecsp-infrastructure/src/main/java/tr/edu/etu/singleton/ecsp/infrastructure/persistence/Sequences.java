package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

import jakarta.persistence.EntityManager;

/** {@code NEXT VALUE FOR <seq>} (DEC-DB-04). Not a pattern participant. */
final class Sequences {
  private Sequences() {}

  static long next(EntityManager em, String sequence) {
    if (!sequence.matches("[a-z_]+_seq"))
      throw new IllegalArgumentException("ERR-INVARIANT Sequences: bad name");
    return ((Number) em.createNativeQuery("SELECT NEXT VALUE FOR " + sequence).getSingleResult())
        .longValue();
  }
}
