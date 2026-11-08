package tr.edu.etu.singleton.ecsp.fixture;

import java.util.List;
import tr.edu.etu.singleton.ecsp.anonymization.PrivacyGate;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;

/** NC-03: must NOT compile, a gate with a weaker tree can't be built outside anonymization (2.7.4, PAT-21). */
final class ForgedPrivacyGate {
  PrivacyGate attempt(Lexicon lexicon, Fingerprinter fingerprinter) {
    return new PrivacyGate(null, List.of(), lexicon, fingerprinter, 0.3);
  }
}
