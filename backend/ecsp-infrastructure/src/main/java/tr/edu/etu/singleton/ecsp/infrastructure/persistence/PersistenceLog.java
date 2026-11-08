package tr.edu.etu.singleton.ecsp.infrastructure.persistence;

/** The single place that logs persistence decode failures (AD-DB-3). */
final class PersistenceLog {
  private static final System.Logger LOG =
      System.getLogger("tr.edu.etu.singleton.ecsp.persistence");

  private PersistenceLog() {}

  static IllegalStateException decodeFailed(String table, Object rowId, String code) {
    LOG.log(
        System.Logger.Level.WARNING,
        "event=persistence.decode.failed table={0} id={1} code={2}",
        table,
        rowId,
        code);
    return new IllegalStateException(code);
  }
}
