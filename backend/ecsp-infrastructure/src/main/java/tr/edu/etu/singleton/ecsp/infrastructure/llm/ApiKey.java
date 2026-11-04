package tr.edu.etu.singleton.ecsp.infrastructure.llm;

/**
 * The Anthropic API key as an opaque value (DEC-SECRETS-APIKEY). toString() is "***"; equals/hashCode are identity
 * (never compared, never used as a map key). The value is read only where the x-api-key header is set.
 */
public final class ApiKey {
  private final char[] value;

  ApiKey(char[] value) {
    if (value.length == 0) throw new IllegalArgumentException("empty key");
    this.value = value.clone();
  }

  /** The x-api-key header value; called only by ClaudeLlmAdapter and ClaudeBatchLlmAdapter when building a request. */
  String headerValue() {
    return new String(value);
  }

  @Override
  public String toString() {
    return "***";
  }
}
