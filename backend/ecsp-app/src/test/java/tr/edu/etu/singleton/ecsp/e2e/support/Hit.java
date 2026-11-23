package tr.edu.etu.singleton.ecsp.e2e.support;

import java.util.Objects;

/**
 * One canary found in one text (18.11.2): the canary and up to 40 characters of folded context around the hit with the
 * hit itself masked as {@code ***}. Not pattern code.
 */
public record Hit(Canary canary, int edits, String maskedContext) {
  public Hit {
    Objects.requireNonNull(canary);
    Objects.requireNonNull(maskedContext);
  }
}
