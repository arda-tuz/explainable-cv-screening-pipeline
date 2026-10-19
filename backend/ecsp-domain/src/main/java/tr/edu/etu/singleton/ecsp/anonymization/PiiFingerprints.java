package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Pattern: Sanitized Channel (Receipt) - PAT-21. Keyed HMAC-SHA-256 digests of the names stage 2 removed (the
 * candidate and every other known person); never the names. Canonical persisted form: digests() (ascending) as a JSON array.
 */
public record PiiFingerprints(Set<String> digests) {

  public static final int MAX_DIGESTS = 512;
  public static final int MIN_TOKEN_LETTERS = 4;
  private static final Pattern HEX64 = Pattern.compile("[0-9a-f]{64}");
  private static final Pattern LETTERS = Pattern.compile("\\p{L}+");

  public PiiFingerprints {
    TreeSet<String> sorted = new TreeSet<>(digests);
    if (sorted.size() > MAX_DIGESTS)
      throw new IllegalArgumentException("ERR-ANON-RECEIPT-TOO-LARGE");
    for (String d : sorted)
      if (!HEX64.matcher(d).matches())
        throw new IllegalArgumentException("ERR-ANON-RECEIPT-DIGEST");
    digests = Collections.unmodifiableSortedSet(sorted);
  }

  public static PiiFingerprints empty() {
    return new PiiFingerprints(Set.of());
  }

  public boolean contains(String digest) {
    return digests.contains(digest);
  }

  public int size() {
    return digests.size();
  }

  public PiiFingerprints extendedWith(Set<String> more) {
    TreeSet<String> all = new TreeSet<>(digests);
    all.addAll(more);
    return new PiiFingerprints(all);
  }

  // TODO(AR2-ENSEMBLE): issue(..) and digestable(..) go here, they need KnownValues and Lexicon.

  @Override
  public String toString() {
    return "PiiFingerprints[" + digests.size() + " digests]";
  }
}
