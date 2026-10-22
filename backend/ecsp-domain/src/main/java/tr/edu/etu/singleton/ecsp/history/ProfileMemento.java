package tr.edu.etu.singleton.ecsp.history;

import java.time.Instant;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * Pattern: Memento (Memento, narrow interface) - PAT-04; Audited Step (Snapshot) - PAT-09.
 * Implemented only by the private nested records of CandidateProfileBuilder (wide interface, section 7).
 * Not sealed on purpose: a sealed type's permitted subclasses must share its package in the unnamed module, and a
 * private nested record cannot be named in a permits clause (PAT-04, 4.8). restore() rejects
 * foreign implementations at run time (ERR-MEMENTO-FOREIGN).
 */
public interface ProfileMemento {
  Stage before(); // the stage this snapshot was taken before; COMPLETED = final snapshot

  ApplicationId applicationId();

  boolean isRedacted(); // true before PARSING and ANONYMIZATION (FR-04.4); never restorable

  Instant createdAt();

  Optional<RedactedSummary> redactedSummary(); // present iff isRedacted()
}
