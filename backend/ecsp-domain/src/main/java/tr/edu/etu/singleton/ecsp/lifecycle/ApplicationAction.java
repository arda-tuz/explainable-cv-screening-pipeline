package tr.edu.etu.singleton.ecsp.lifecycle;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Pattern: State (action vocabulary) - PAT-12. Actions the UI may offer (section 16 R-FE-3). Declaration order = button
 * order.
 */
public enum ApplicationAction {
  REVIEW,
  SCREEN,
  RETRY,
  RESCORE,
  EXPLAIN,
  WHAT_IF;

  /** Unmodifiable set iterating in declaration order (Set.of would iterate in a per-JVM random order, R-DM-6). */
  public static Set<ApplicationAction> setOf(ApplicationAction... actions) {
    EnumSet<ApplicationAction> set = EnumSet.noneOf(ApplicationAction.class);
    Collections.addAll(set, actions);
    return Collections.unmodifiableSet(set);
  }
}
