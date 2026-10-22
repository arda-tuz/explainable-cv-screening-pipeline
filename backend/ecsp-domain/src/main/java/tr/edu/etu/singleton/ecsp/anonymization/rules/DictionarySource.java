package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.List;

/** Consumer-owned source of the vendored dictionaries (DEC-PAT-08). Raw lines, UTF-8, in file order. */
public interface DictionarySource {
  List<String> lines(String resourceName);
}
