package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.kernel.RequirementKind;

public record Requirement(String id, String text, RequirementKind kind) {
  public static final Pattern ID = Pattern.compile("R[1-9][0-9]{0,3}");
  public static final int MAX_TEXT = 300;

  public Requirement {
    matches(id, ID, "Requirement.id");
    text = singleLine(notNull(text, "Requirement.text").strip(), MAX_TEXT, "Requirement.text");
    notNull(kind, "Requirement.kind");
  }

  /** "R12" -> 12. */
  public int number() {
    return Integer.parseInt(id.substring(1));
  }
}
