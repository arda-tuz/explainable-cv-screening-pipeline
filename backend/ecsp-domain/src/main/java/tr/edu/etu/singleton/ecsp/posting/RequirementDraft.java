package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;

/**
 * A requirement as edited by the user; id null = new row (section 16 RequirementDraft). Not
 * persisted.
 */
public record RequirementDraft(String id /* nullable */, String text, RequirementKind kind) {
  public RequirementDraft {
    notNull(text, "RequirementDraft.text");
    notNull(kind, "RequirementDraft.kind");
  }
}
