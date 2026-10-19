package tr.edu.etu.singleton.ecsp.kernel;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class Fingerprinter {

  private static final String ALGORITHM = "HmacSHA256";
  private static final HexFormat HEX = HexFormat.of(); // lower-case hex

  private final SecretKeySpec key;

  /** secret = CFG ecsp.privacy.hmac-key (env ECSP_PII_HMAC_KEY), 32..256 chars (section 17), used as UTF-8 bytes. */
  public Fingerprinter(String secret) {
    Invariants.notNull(secret, "Fingerprinter.secret");
    Invariants.check(
        secret.length() >= 32 && secret.length() <= 256,
        "Fingerprinter.secret",
        "length must be 32..256 chars");
    this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    newMac(); // fail fast at assembly time
  }

  /** 64 lower-case hex chars = HMAC-SHA-256(key, UTF-8 bytes of input). Thread-safe: a new Mac per call. */
  public String hmacHex(String input) {
    Invariants.notNull(input, "Fingerprinter.input");
    return HEX.formatHex(newMac().doFinal(input.getBytes(StandardCharsets.UTF_8)));
  }

  private Mac newMac() {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      return mac;
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(
          Invariants.CODE + " Fingerprinter: " + ALGORITHM + " unavailable", e);
    }
  }

  @Override
  public String toString() {
    return "Fingerprinter[" + ALGORITHM + "]";
  } // never the key
}
