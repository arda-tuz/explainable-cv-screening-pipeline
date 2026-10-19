package tr.edu.etu.singleton.ecsp.infrastructure.config.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 401 as RFC 9457 problem JSON with exactly the members of the API section's ProblemDetailDto
 * (type, title, status, detail, instance, errorCode, fieldErrors, requestId; 15.3, DEC-API-03). Not pattern code.
 */
final class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {
  /** Same sentence as ErrorTexts["ERR-AUTH-REQUIRED"] (15.3.3); AccessTokenGateTest compares the two. */
  static final String DETAIL =
      "A valid access token is required. Open /login and enter the ECSP access token.";

  @Override
  public void commence(HttpServletRequest req, HttpServletResponse res, AuthenticationException e)
      throws IOException {
    // RequestIdFilter (HIGHEST_PRECEDENCE, 17.3.5) has already set the header on this response
    String requestId = Objects.requireNonNullElse(res.getHeader("X-Request-Id"), "");
    String body =
        "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,"
            + "\"detail\":\""
            + DETAIL
            + "\","
            + "\"instance\":\""
            + json(req.getRequestURI())
            + "\","
            + "\"errorCode\":\"ERR-AUTH-REQUIRED\",\"fieldErrors\":[],"
            + "\"requestId\":\""
            + json(requestId)
            + "\"}";
    res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    res.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    res.setContentType("application/problem+json");
    res.setCharacterEncoding("UTF-8");
    res.getWriter().write(body);
  }

  /** Minimal JSON string escaping (RFC 8259 section 7) for the two dynamic values. */
  static String json(String s) {
    StringBuilder b = new StringBuilder(s.length() + 8);
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> b.append("\\\"");
        case '\\' -> b.append("\\\\");
        default -> {
          if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
          else b.append(c);
        }
      }
    }
    return b.toString();
  }
}
