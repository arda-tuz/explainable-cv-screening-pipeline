package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** Pattern: Sanitized Channel (reviewer clearance) - PAT-21. Finding keys a human reviewer acknowledged (rule 5). */
public record Clearance(Set<String> acknowledgedKeys) {

  public static final int MAX_KEYS = 512;

  public Clearance {
    TreeSet<String> sorted = new TreeSet<>(acknowledgedKeys);
    if (sorted.size() > MAX_KEYS)
      throw new IllegalArgumentException("ERR-ANON-CLEARANCE-TOO-LARGE");
    for (String k : sorted)
      if (!PiiFinding.KEY.matcher(k).matches())
        throw new IllegalArgumentException("ERR-ANON-FINDING-KEY");
    acknowledgedKeys = Collections.unmodifiableSortedSet(sorted);
  }

  public static Clearance none() {
    return new Clearance(Set.of());
  }

  /** The review flow passes the union of the stored keys and the newly acknowledged ones (clearance accumulates). */
  public static Clearance confirmedByReviewer(Set<String> keys) {
    return new Clearance(keys);
  }

  public boolean acknowledges(PiiFinding finding) {
    return acknowledgedKeys.contains(finding.key());
  }

  @Override
  public String toString() {
    return "Clearance[" + acknowledgedKeys.size() + " keys]";
  }
}
