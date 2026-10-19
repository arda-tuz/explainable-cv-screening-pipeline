package tr.edu.etu.singleton.ecsp.infrastructure.config.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Checks the single shared access token on /api/** in constant time (DEC-OPS-05). Not pattern code. */
final class AccessTokenFilter extends OncePerRequestFilter {
  private static final System.Logger LOG = System.getLogger(AccessTokenFilter.class.getName());
  private static final String PREFIX = "Bearer ";
  private final byte[] expectedDigest;

  AccessTokenFilter(String token) {
    this.expectedDigest = sha256(Objects.requireNonNull(token).trim());
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !request.getRequestURI().startsWith("/api/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    String header = req.getHeader(HttpHeaders.AUTHORIZATION);
    if (header != null && header.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
      String presented = header.substring(PREFIX.length()).trim();
      // equal-length SHA-256 digests: no length leak, constant-time comparison
      if (!presented.isEmpty() && MessageDigest.isEqual(sha256(presented), expectedDigest)) {
        SecurityContext ctx = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
        ctx.setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                "ecsp-client", null, List.of(new SimpleGrantedAuthority("ROLE_API"))));
        SecurityContextHolder.getContextHolderStrategy().setContext(ctx);
      } else {
        LOG.log(
            System.Logger.Level.WARNING,
            "event=auth.rejected reason=invalid-token path=" + req.getRequestURI());
      }
    }
    chain.doFilter(
        req,
        res); // no valid token: request stays anonymous; authorization answers via the entry point
  }

  private static byte[] sha256(String s) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 missing from the JDK", e);
    }
  }
}
