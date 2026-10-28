package tr.edu.etu.singleton.ecsp.tools.eval;

/** One subcommand of {@link EvalRunner}; the returned value is the process exit code (0 = must-pass criteria hold). */
interface Subcommand {

  /** One line for the usage text. */
  String summary();

  int run(EvalContext context, Options options) throws Exception;
}
