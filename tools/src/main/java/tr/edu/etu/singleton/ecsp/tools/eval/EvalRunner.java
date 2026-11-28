package tr.edu.etu.singleton.ecsp.tools.eval;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code EvalRunner <subcommand> [options]} (spec 2.11, 18.10.7): the evaluation runner of ecsp-tools. Exit code 0 only if
 * the must-pass criteria of the subcommand hold. Every path is resolved against the system property {@code
 * ecsp.tools.repo-root} (set by the exec-maven-plugin execution {@code eval}), never against the working directory.
 *
 * <p>Subcommands: {@code metrics} (SC-3, SC-6 spread, SC-7, NFR-02/06/08; {@link LiveMetrics}) and {@code user-study}
 * (SC-8, 18.11.8); {@code leaks} (SC-2) registers itself in {@link #SUBCOMMANDS} in its own work package.
 */
public final class EvalRunner {

  /** Subcommand name to implementation, in help order (a later work package adds its entry here only). */
  static final Map<String, Subcommand> SUBCOMMANDS = new LinkedHashMap<>();

  static {
    SUBCOMMANDS.put("metrics", new LiveMetrics());
    SUBCOMMANDS.put("user-study", new UserStudy());
    SUBCOMMANDS.put("leaks", new Leaks());
  }

  private EvalRunner() {}

  public static void main(String[] args) {
    System.exit(run(args));
  }

  static int run(String[] args) {
    if (args.length == 0 || args[0].equals("--help")) {
      printUsage();
      return args.length == 0 ? 2 : 0;
    }
    Subcommand subcommand = SUBCOMMANDS.get(args[0]);
    if (subcommand == null) {
      System.err.println("Unknown subcommand: " + args[0]);
      printUsage();
      return 2;
    }
    try {
      Options options = Options.parse(List.of(Arrays.copyOfRange(args, 1, args.length)));
      return subcommand.run(new EvalContext(repoRoot()), options);
    } catch (IllegalArgumentException e) {
      System.err.println(e.getMessage());
      return 2;
    } catch (Exception e) {
      // class name only: messages of library exceptions may quote request or response bodies (17.3.1 L1)
      System.err.println("EvalRunner failed: " + e.getClass().getName());
      return 1;
    }
  }

  static Path repoRoot() {
    String root = System.getProperty("ecsp.tools.repo-root");
    if (root == null || root.isBlank()) {
      throw new IllegalArgumentException(
          "System property ecsp.tools.repo-root is not set; run through exec:java@eval (spec 2.11)");
    }
    return Path.of(root).toAbsolutePath().normalize();
  }

  private static void printUsage() {
    System.err.println("usage: EvalRunner <subcommand> [options]");
    SUBCOMMANDS.forEach((name, s) -> System.err.println("  " + name + "  " + s.summary()));
  }
}
