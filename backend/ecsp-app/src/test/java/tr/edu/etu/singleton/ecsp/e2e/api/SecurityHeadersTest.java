package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;

/**
 * Response headers of 17.2.5 on the SPA shell, an API answer and a content-hashed asset (18.5.8 E2E-70, SEC-AC-03).
 * The expected values are the acceptance values of the table, written out here so that a change of the security
 * configuration is caught.
 */
@Disabled("#61: pending S4 integration")
class SecurityHeadersTest extends E2ETestBase {

  /** {@code SecurityConfiguration.CONTENT_SECURITY_POLICY} as listed in 17.2.3. */
  private static final String CONTENT_SECURITY_POLICY =
      String.join(
          "; ",
          "default-src 'self'",
          "script-src 'self'",
          "style-src 'self' 'unsafe-inline'",
          "img-src 'self' data: blob:",
          "font-src 'self'",
          "connect-src 'self'",
          "object-src 'none'",
          "base-uri 'self'",
          "form-action 'self'",
          "frame-ancestors 'none'");

  private static final String PERMISSIONS_POLICY =
      "camera=(), microphone=(), geolocation=(), payment=()";

  /** The Vite module bundle that index.html references (16.2.5). */
  private static final Pattern ASSET = Pattern.compile("/assets/[A-Za-z0-9._-]+\\.js");

  // ---- E2E-70 -------------------------------------------------------------------------------

  @Test
  void spaShellCarriesTheSecurityHeaders() {
    EntityExchangeResult<String> shell = get("/", false);

    assertThat(shell.getStatus().value()).isEqualTo(200);
    assertCommonHeaders("/", shell.getResponseHeaders());
    assertThat(cacheControl(shell.getResponseHeaders())).as("/").containsExactly("no-cache");
  }

  @Test
  void apiAnswerCarriesTheSecurityHeadersAndNoStore() {
    EntityExchangeResult<String> strategies = get("/api/strategies", true);

    assertThat(strategies.getStatus().value()).isEqualTo(200);
    assertCommonHeaders("/api/strategies", strategies.getResponseHeaders());
    assertThat(cacheControl(strategies.getResponseHeaders()))
        .as("/api/strategies")
        .containsExactlyInAnyOrder("no-cache", "no-store", "max-age=0", "must-revalidate");
  }

  @Test
  void hashedAssetCarriesTheSecurityHeadersAndImmutableCaching() {
    String path = assetPath();
    EntityExchangeResult<String> asset = get(path, false);

    assertThat(asset.getStatus().value()).isEqualTo(200);
    assertCommonHeaders(path, asset.getResponseHeaders());
    assertThat(cacheControl(asset.getResponseHeaders()))
        .as(path)
        .containsExactlyInAnyOrder("public", "max-age=31536000", "immutable");
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** The rows of 17.2.5 that apply to every response. */
  private static void assertCommonHeaders(String path, HttpHeaders headers) {
    assertThat(headers.getFirst("Content-Security-Policy"))
        .as("CSP of %s", path)
        .isEqualTo(CONTENT_SECURITY_POLICY);
    assertThat(headers.getFirst("X-Content-Type-Options"))
        .as("X-Content-Type-Options of %s", path)
        .isEqualTo("nosniff");
    assertThat(headers.getFirst("X-Frame-Options"))
        .as("X-Frame-Options of %s", path)
        .isEqualTo("DENY");
    assertThat(headers.getFirst("Referrer-Policy"))
        .as("Referrer-Policy of %s", path)
        .isEqualTo("no-referrer");
    assertThat(headers.getFirst("Permissions-Policy"))
        .as("Permissions-Policy of %s", path)
        .isEqualTo(PERMISSIONS_POLICY);
    assertThat(headers.getFirst("Cross-Origin-Opener-Policy"))
        .as("Cross-Origin-Opener-Policy of %s", path)
        .isEqualTo("same-origin");
    assertThat(headers.getFirst("X-Request-Id")).as("X-Request-Id of %s", path).isNotBlank();
    assertThat(headers.getFirst("Strict-Transport-Security"))
        .as("no HSTS over plain HTTP on %s", path)
        .isNull();
  }

  /** Every Cache-Control directive of the response, lower case; a second header would add its directives. */
  private static Set<String> cacheControl(HttpHeaders headers) {
    Set<String> directives = new TreeSet<>();
    for (String value : headers.getOrEmpty(HttpHeaders.CACHE_CONTROL))
      for (String directive : value.split(","))
        if (!directive.isBlank()) directives.add(directive.strip().toLowerCase(Locale.ROOT));
    return directives;
  }

  /** The hashed bundle path taken from the served index.html (the file name changes with every build). */
  private String assetPath() {
    String html = get("/", false).getResponseBody();
    assertThat(html).as("index.html").isNotNull();
    Matcher m = ASSET.matcher(html);
    assertThat(m.find()).as("index.html references a hashed bundle under /assets/").isTrue();
    return m.group();
  }

  private EntityExchangeResult<String> get(String path, boolean withToken) {
    return http.get()
        .uri(path)
        .headers(
            h -> {
              if (withToken) h.setBearerAuth(TOKEN);
            })
        .exchange()
        .returnResult(String.class);
  }
}
