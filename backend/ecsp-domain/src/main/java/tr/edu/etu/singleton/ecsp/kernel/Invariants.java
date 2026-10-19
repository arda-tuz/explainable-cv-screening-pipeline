package tr.edu.etu.singleton.ecsp.kernel;

import java.util.*;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Compact-constructor checks with code-only messages (R-DM-3). Not a pattern participant. */
public final class Invariants {

  public static final String CODE = "ERR-INVARIANT";

  /** Every ECSP error code: "ERR-" followed by upper-case words joined by "-", e.g. ERR-LLM-HTTP-529. */
  public static final Pattern ERROR_CODE = Pattern.compile("ERR-[A-Z0-9]+(-[A-Z0-9]+)*");

  private Invariants() {}

  public static <T> T notNull(T value, String where) {
    if (value == null) throw new NullPointerException(CODE + " " + where + ": must not be null");
    return value;
  }

  public static String notBlank(String value, String where) {
    notNull(value, where);
    if (value.isBlank()) throw violation(where, "must not be blank");
    return value;
  }

  public static String maxLength(String value, int max, String where) {
    notNull(value, where);
    if (value.length() > max) throw violation(where, "must be at most " + max + " chars");
    return value;
  }

  /** Non-blank, at most max UTF-16 chars (the unit the TypeScript front-end counts too). */
  public static String boundedText(String value, int max, String where) {
    return maxLength(notBlank(value, where), max, where);
  }

  /** boundedText(..) plus: no CR or LF. */
  public static String singleLine(String value, int max, String where) {
    boundedText(value, max, where);
    if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0)
      throw violation(where, "must be a single line");
    return value;
  }

  /** Like singleLine but blank is allowed (optional short texts such as a summary). */
  public static String lineOrEmpty(String value, int max, String where) {
    maxLength(value, max, where);
    if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0)
      throw violation(where, "must be a single line");
    return value;
  }

  public static String matches(String value, Pattern pattern, String where) {
    notNull(value, where);
    if (!pattern.matcher(value).matches())
      throw violation(where, "must match " + pattern.pattern());
    return value;
  }

  /** Rejects NaN and infinities because the comparison is false for them. */
  public static double inRange(double value, double min, double max, String where) {
    if (!(value >= min && value <= max))
      throw violation(where, "must be within [" + min + ", " + max + "]");
    return value;
  }

  public static Double inRangeOrNull(Double value, double min, double max, String where) {
    if (value != null) inRange(value, min, max, where);
    return value;
  }

  public static int atLeast(int value, int min, String where) {
    if (value < min) throw violation(where, "must be >= " + min);
    return value;
  }

  public static long atLeast(long value, long min, String where) {
    if (value < min) throw violation(where, "must be >= " + min);
    return value;
  }

  public static <T> List<T> listCopy(List<T> value, int maxSize, String where) {
    notNull(value, where);
    if (value.size() > maxSize)
      throw violation(where, "must have at most " + maxSize + " elements");
    for (T element : value) notNull(element, where + "[]");
    return List.copyOf(value);
  }

  public static <K extends Enum<K>, V> Map<K, V> enumMapCopy(
      Map<K, V> value, Class<K> keyType, String where) {
    notNull(value, where);
    EnumMap<K, V> copy = new EnumMap<>(keyType);
    value.forEach((k, v) -> copy.put(notNull(k, where + ".key"), notNull(v, where + ".value")));
    return Collections.unmodifiableMap(copy);
  }

  public static <V> Map<String, V> sortedMapCopy(Map<String, V> value, String where) {
    notNull(value, where);
    TreeMap<String, V> copy = new TreeMap<>();
    value.forEach((k, v) -> copy.put(notNull(k, where + ".key"), notNull(v, where + ".value")));
    return Collections.unmodifiableMap(copy);
  }

  public static <E extends Enum<E>> Set<E> enumSetCopy(
      Collection<E> value, Class<E> type, String where) {
    notNull(value, where);
    EnumSet<E> copy = EnumSet.noneOf(type);
    for (E e : value) copy.add(notNull(e, where + "[]"));
    return Collections.unmodifiableSet(copy);
  }

  public static void check(boolean condition, String where, String rule) {
    if (!condition) throw violation(where, rule);
  }

  public static IllegalArgumentException violation(String where, String rule) {
    return new IllegalArgumentException(CODE + " " + where + ": " + rule);
  }
}
