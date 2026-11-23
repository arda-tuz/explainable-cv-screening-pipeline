package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.util.Set;

/**
 * Read-only test-scope bridge to the package-private keyword sets of {@link SchemaTransformer} (10.7.2), used by
 * rule CC-7 of the fake Claude (18.3.3). Not pattern code.
 */
public final class SchemaKeywords {
  private SchemaKeywords() {}

  /** {@code SchemaTransformer.FAIL}: keywords the provider rejects. */
  public static Set<String> fail() {
    return SchemaTransformer.FAIL;
  }

  /** {@code SchemaTransformer.STRIP_SILENT}: keywords the transformer removes without a note. */
  public static Set<String> stripSilent() {
    return SchemaTransformer.STRIP_SILENT;
  }
}
