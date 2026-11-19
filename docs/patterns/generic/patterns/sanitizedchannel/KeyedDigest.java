package patterns.sanitizedchannel;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Keyed one-way digest (HMAC-SHA-256, JDK javax.crypto). Without the key a digest reveals nothing useful. */
@FunctionalInterface
public interface KeyedDigest {
    String digest(String text);

    static KeyedDigest hmacSha256(byte[] key) {
        SecretKeySpec spec = new SecretKeySpec(key.clone(), "HmacSHA256");
        return text -> {
            try {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(spec);
                return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("HMAC_UNAVAILABLE", e);
            }
        };
    }
}
