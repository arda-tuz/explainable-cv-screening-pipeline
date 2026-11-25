package tr.edu.etu.singleton.ecsp.sandbox;

import tr.edu.etu.singleton.ecsp.anonymization.PrivacyScope;
import tr.edu.etu.singleton.ecsp.history.ReadableTrail;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Invariants;
import tr.edu.etu.singleton.ecsp.lifecycle.ApplicationLifecycle;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;

/**
 * Pattern: Audited Step (OfficialView, Sandboxed variant) - PAT-09.
 * Read-only view of the official run, loaded by ScreeningService in a read-only transaction (DEC-ARC-04); no load method.
 */
public record OfficialRun(
    ApplicationId applicationId,
    JobPosting posting,
    ReadableTrail trail,
    CandidateProfile profile,
    ApplicationLifecycle lifecycle,
    PrivacyScope privacyScope) {
  public OfficialRun {
    Invariants.notNull(applicationId, "OfficialRun.applicationId");
    Invariants.notNull(posting, "OfficialRun.posting");
    Invariants.notNull(trail, "OfficialRun.trail");
    Invariants.notNull(profile, "OfficialRun.profile");
    Invariants.notNull(lifecycle, "OfficialRun.lifecycle");
    Invariants.notNull(privacyScope, "OfficialRun.privacyScope");
    Invariants.check(
        profile.id().equals(applicationId) && lifecycle.id().equals(applicationId),
        "OfficialRun",
        "profile and lifecycle must belong to the application");
  }

  @Override
  public String toString() {
    return "OfficialRun[" + applicationId.displayId() + "]";
  } // J-12
}
