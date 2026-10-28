package tr.edu.etu.singleton.ecsp.tools.eval;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** {@code --name value} options and {@code --flag} switches of a subcommand (18.10.7 table). */
final class Options {
  private final Map<String, String> values;
  private final Set<String> flags;

  private Options(Map<String, String> values, Set<String> flags) {
    this.values = Map.copyOf(values);
    this.flags = Set.copyOf(flags);
  }

  /** A token after {@code --name} that does not start with {@code --} is its value; otherwise the name is a flag. */
  static Options parse(List<String> args) {
    Map<String, String> values = new HashMap<>();
    Set<String> flags = new HashSet<>();
    for (int i = 0; i < args.size(); i++) {
      String token = args.get(i);
      if (!token.startsWith("--") || token.length() == 2) {
        throw new IllegalArgumentException("Unexpected argument: " + token);
      }
      String name = token.substring(2);
      if (i + 1 < args.size() && !args.get(i + 1).startsWith("--")) {
        values.put(name, args.get(++i));
      } else {
        flags.add(name);
      }
    }
    return new Options(values, flags);
  }

  String value(String name, String defaultValue) {
    return values.getOrDefault(name, defaultValue);
  }

  Optional<String> value(String name) {
    return Optional.ofNullable(values.get(name));
  }

  int intValue(String name, int defaultValue) {
    String raw = values.get(name);
    if (raw == null) {
      return defaultValue;
    }
    try {
      return Integer.parseInt(raw);
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("--" + name + " needs a whole number");
    }
  }

  boolean flag(String name) {
    return flags.contains(name);
  }
}
