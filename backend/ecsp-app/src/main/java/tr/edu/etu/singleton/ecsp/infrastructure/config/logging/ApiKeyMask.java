package tr.edu.etu.singleton.ecsp.infrastructure.config.logging;

import java.util.regex.Pattern;

/** Masks the Anthropic key pattern in any log text. Not pattern code. */
public final class ApiKeyMask {
  static final Pattern KEY = Pattern.compile("sk-ant-[A-Za-z0-9_-]{20,}");

  private ApiKeyMask() {}

  public static String mask(String s) {
    return s == null ? null : KEY.matcher(s).replaceAll("sk-ant-***");
  }
}
