package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Channel 5 of 18.11.2: every character and CLOB column of the database through JDBC ({@link
 * TestDb#textColumnValues()}), never the raw {@code .mv.db} file. In {@code llm_request_log.system_text}, the released
 * prompt text, the template-wording kinds {@code PRONOUN} and {@code TITLE_GENDER} are not asserted (18.10.3, change
 * requests #207, #210); every other kind is. Not pattern code.
 */
public final class DbPiiScanner {
  private static final String SYSTEM_TEXT = "LLM_REQUEST_LOG.SYSTEM_TEXT";
  private static final Set<Canary.Kind> TEMPLATE_WORDING =
      Set.of(Canary.Kind.PRONOUN, Canary.Kind.TITLE_GENDER);

  /** Every hit of {@code canaries} in any text column value (exact matching). */
  public List<Hit> scan(TestDb db, List<Canary> canaries) {
    List<Canary> withoutWording =
        canaries.stream().filter(c -> !TEMPLATE_WORDING.contains(c.kind())).toList();
    List<Hit> hits = new ArrayList<>();
    for (Map.Entry<String, List<String>> column : db.textColumnValues().entrySet()) {
      List<Canary> applied = column.getKey().equals(SYSTEM_TEXT) ? withoutWording : canaries;
      for (String value : column.getValue()) hits.addAll(PiiAssertions.leaks(value, applied, 0));
    }
    return List.copyOf(hits);
  }
}
