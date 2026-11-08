package tr.edu.etu.singleton.ecsp.fixture;

import tr.edu.etu.singleton.ecsp.port.CorrectionText;

/** NC-08: must NOT compile, a correction can't carry free text (2.7.4, PAT-20). */
final class ForgedCorrection {
  CorrectionText attempt() {
    return new CorrectionText("free text");
  }
}
