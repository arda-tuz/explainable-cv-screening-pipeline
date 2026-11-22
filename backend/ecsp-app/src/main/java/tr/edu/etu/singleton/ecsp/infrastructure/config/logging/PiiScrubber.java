package tr.edu.etu.singleton.ecsp.infrastructure.config.logging;

import java.util.regex.Pattern;

final class PiiScrubber {
  private static final int MAX = 2000;
  private static final Pattern EMAIL =
      Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
  private static final Pattern IBAN =
      Pattern.compile(
          "(?<![A-Za-z0-9])[A-Z]{2}\\d{2}(?:\\s?[A-Z0-9]{4}){2,7}(?:\\s?[A-Z0-9]{1,3})?(?![A-Za-z0-9])");
  private static final Pattern SSN =
      Pattern.compile("(?<![\\d-])\\d{3}-\\d{2}-\\d{4}(?![\\d-])"); // US SSN
  private static final Pattern NINO =
      Pattern.compile( // UK NINO
          "(?<![A-Za-z0-9])(?:[A-CEGHJ-PR-TW-Z]{2}|QQ)\\s?\\d{2}\\s?\\d{2}\\s?\\d{2}\\s?[A-D](?![A-Za-z0-9])");
  private static final Pattern PHONE =
      Pattern.compile(
          "(?<![\\w+])\\+\\d{1,3}[\\s.-]?\\(?\\d{1,4}\\)?(?:[\\s.-]?\\d{2,4}){2,4}(?!\\d)" // international
              + "|(?<![\\d+])\\(?0\\d{2,4}\\)?[\\s-]?\\d{3,4}[\\s-]?\\d{3,4}(?!\\d)" // UK national
              + "|(?<![\\d+])\\(?[2-9]\\d{2}\\)?[\\s.-]\\d{3}[\\s.-]\\d{4}(?!\\d)"); // NANP
  private static final Pattern DATE =
      Pattern.compile("(?<!\\d)\\d{1,2}[./-]\\d{1,2}[./-](?:19|20)\\d{2}(?!\\d)");

  static String scrub(String s) {
    if (s == null) return null;
    String r = ApiKeyMask.mask(s); // first: the key pattern (DEC-SECRETS-APIKEY)
    r = EMAIL.matcher(r).replaceAll("[EMAIL]");
    r =
        IBAN.matcher(r)
            .replaceAll(
                m ->
                    ibanChecksumOk(m.group())
                        ? "[IBAN]"
                        : java.util.regex.Matcher.quoteReplacement(m.group()));
    r = SSN.matcher(r).replaceAll("[ID_NUMBER]");
    r = NINO.matcher(r).replaceAll("[ID_NUMBER]");
    r = PHONE.matcher(r).replaceAll("[PHONE]");
    r = DATE.matcher(r).replaceAll("[DATE]");
    return r.length() > MAX
        ? r.substring(0, MAX) + "...[truncated " + (r.length() - MAX) + " chars]"
        : r;
  }

  /** ISO 13616 mod-97 check; keeps id runs such as "UC01 UC02 UC03" readable. */
  private static boolean ibanChecksumOk(String s) {
    String c = s.replaceAll("\\s", "");
    String rotated = c.substring(4) + c.substring(0, 4);
    int mod = 0;
    for (int i = 0; i < rotated.length(); i++) {
      int v = Character.digit(rotated.charAt(i), 36);
      mod = (v < 10 ? mod * 10 + v : mod * 100 + v) % 97;
    }
    return mod == 1;
  }
}
