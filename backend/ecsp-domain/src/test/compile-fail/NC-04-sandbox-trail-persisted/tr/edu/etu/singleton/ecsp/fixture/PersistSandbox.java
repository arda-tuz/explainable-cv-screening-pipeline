package tr.edu.etu.singleton.ecsp.fixture;

import tr.edu.etu.singleton.ecsp.history.SandboxTrail;
import tr.edu.etu.singleton.ecsp.port.HistoryRepository;

/** NC-04: must NOT compile, a what-if trail can't reach the durable store (2.7.4, PAT-09, DEC-PAT-19). */
final class PersistSandbox {
  void attempt(HistoryRepository historyRepository, SandboxTrail sandboxTrail) {
    historyRepository.save(sandboxTrail);
  }
}
