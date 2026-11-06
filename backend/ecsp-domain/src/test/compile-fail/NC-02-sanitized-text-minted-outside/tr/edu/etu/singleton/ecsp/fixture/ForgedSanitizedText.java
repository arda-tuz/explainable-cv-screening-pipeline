package tr.edu.etu.singleton.ecsp.fixture;

import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.anonymization.SanitizedText;

/** NC-02: must NOT compile, raw text can't become SanitizedText without the gate (2.7.4, PAT-21). */
final class ForgedSanitizedText {
  SanitizedText attempt(String rawCv, PrivacyScope scope) {
    return new SanitizedText(rawCv, scope);
  }
}
