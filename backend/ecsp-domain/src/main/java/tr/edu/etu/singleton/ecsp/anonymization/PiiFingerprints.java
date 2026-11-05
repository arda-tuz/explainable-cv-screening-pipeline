package tr.edu.etu.singleton.ecsp.anonymization;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import tr.edu.etu.singleton.ecsp.anonymization.rules.Lexicon;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;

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

  /**
   * Rule 3 of PAT-21, over every known name (9.15.1): CANDIDATE values first, then PERSON values. Per value: every
   * digestable token (and hyphen part), and for >= 2 tokens the full name and the reversed order, for >= 3 tokens
   * also first + last. Stops at MAX_DIGESTS (the anonymizer then reports ANONYMIZER_ERROR).
   */
  static PiiFingerprints issue(KnownValues known, Lexicon lexicon, Fingerprinter f) {
    Set<String> d = new TreeSet<>();
    for (String value : known.nameValues()) {
      List<String> t = List.of(value.split(" "));
      List<String> keys = new ArrayList<>();
      for (String token : t) {
        if (digestable(token, lexicon)) keys.add(token);
        if (token.contains("-"))
          for (String part : token.split("-")) if (digestable(part, lexicon)) keys.add(part);
      }
      if (t.size() >= 2) {
        keys.add(String.join(" ", t));
        keys.add(t.get(t.size() - 1) + " " + String.join(" ", t.subList(0, t.size() - 1)));
        if (t.size() >= 3) keys.add(t.get(0) + " " + t.get(t.size() - 1));
      }
      for (String k : keys) {
        if (d.size() >= MAX_DIGESTS) return new PiiFingerprints(d);
        d.add(f.hmacHex(k));
      }
    }
    return new PiiFingerprints(d);
  }

  static boolean digestable(String folded, Lexicon lexicon) {
    return folded.length() >= MIN_TOKEN_LETTERS
        && LETTERS.matcher(folded).matches()
        && !lexicon.isAmbiguous(folded)
        && !lexicon.isTech(folded);
  }

  @Override
  public String toString() {
    return "PiiFingerprints[" + digests.size() + " digests]";
  }
}
