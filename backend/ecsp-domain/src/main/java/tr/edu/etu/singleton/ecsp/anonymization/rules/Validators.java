package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;

/** Pure validation functions used by PatternRule leaves (no state, no I/O). */
final class Validators {

  private Validators() {}

  static final Predicate<String> ANY = s -> true;

  /** ISO 13616 IBAN: length 15..34, mod 97 == 1 after moving the first four characters to the end. */
  static boolean iban(String raw) {
    String s = raw.replace(" ", "").replace("-", "").toUpperCase(Locale.ROOT);
    if (s.length() < 15 || s.length() > 34) return false;
    String r = s.substring(4) + s.substring(0, 4);
    int rem = 0;
    for (int i = 0; i < r.length(); i++) {
      char c = r.charAt(i);
      int v;
      if (c >= '0' && c <= '9') v = c - '0';
      else if (c >= 'A' && c <= 'Z') v = c - 'A' + 10;
      else return false;
      rem = (v >= 10 ? rem * 100 + v : rem * 10 + v) % 97;
    }
    return rem == 1;
  }

  /**
   * The obfuscated pattern also reads a plain address. That one belongs to the email rule alone, otherwise switching
   * email off changes nothing and a leftover address shows up as two findings.
   */
  static boolean obfuscatedEmail(String raw) {
    return !PiiPatterns.EMAIL.matcher(raw).matches();
  }

  enum MarkerKind {
    STREET,
    ROAD,
    AVENUE,
    LANE,
    DRIVE,
    FLAT,
    APARTMENT,
    SUITE,
    UNIT,
    FLOOR,
    BUILDING,
    PO_BOX,
    POSTCODE
  }

  /** A segment is an address iff it carries at least two distinct marker kinds (a single marker never triggers). */
  static boolean addressSegment(String segment) {
    Set<MarkerKind> kinds = EnumSet.noneOf(MarkerKind.class);
    Matcher m = PiiPatterns.ADDRESS_MARKER.matcher(segment);
    while (m.find()) kinds.add(kindOf(TextFold.fold(m.group()).replaceAll("[^a-z]", "")));
    return kinds.size() >= 2;
  }

  private static MarkerKind kindOf(String w) {
    if (w.equals("street") || w.equals("st")) return MarkerKind.STREET;
    if (w.equals("road") || w.equals("rd")) return MarkerKind.ROAD;
    if (w.equals("avenue") || w.equals("ave")) return MarkerKind.AVENUE;
    if (w.equals("lane") || w.equals("ln")) return MarkerKind.LANE;
    if (w.equals("drive") || w.equals("dr")) return MarkerKind.DRIVE;
    if (w.equals("flat")) return MarkerKind.FLAT;
    if (w.startsWith("apartment") || w.equals("apt")) return MarkerKind.APARTMENT;
    if (w.equals("suite") || w.equals("ste")) return MarkerKind.SUITE;
    if (w.equals("unit") || w.equals("room")) return MarkerKind.UNIT;
    if (w.equals("floor") || w.equals("fl")) return MarkerKind.FLOOR;
    if (w.equals("building") || w.equals("bldg") || w.equals("halls"))
      return MarkerKind.BUILDING; // halls of residence
    if (w.endsWith("box")) return MarkerKind.PO_BOX; // po box, p.o. box
    return MarkerKind.POSTCODE; // postcode, post code, zip, zip code
  }
}
