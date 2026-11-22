package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.ArrayList;
import java.util.List;

/**
 * Channel 5 of 18.11.2: every character and CLOB column of the database through JDBC ({@link
 * TestDb#allTextColumnValues()}), never the raw {@code .mv.db} file. Not pattern code.
 */
public final class DbPiiScanner {

  /** Every hit of {@code canaries} in any text column value (exact matching). */
  public List<Hit> scan(TestDb db, List<Canary> canaries) {
    List<Hit> hits = new ArrayList<>();
    for (String value : db.allTextColumnValues())
      hits.addAll(PiiAssertions.leaks(value, canaries, 0));
    return List.copyOf(hits);
  }
}
