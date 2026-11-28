package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** Every string value of a JSON document, depth-first (18.2.4). Not pattern code. */
public final class JsonStrings {
  private JsonStrings() {}

  public static List<String> allTextValues(JsonNode root) {
    List<String> out = new ArrayList<>();
    collect(root, out);
    return List.copyOf(out);
  }

  private static void collect(JsonNode n, List<String> out) {
    if (n == null) return;
    if (n.isString()) out.add(n.asString());
    for (JsonNode child : n) collect(child, out);
  }
}
