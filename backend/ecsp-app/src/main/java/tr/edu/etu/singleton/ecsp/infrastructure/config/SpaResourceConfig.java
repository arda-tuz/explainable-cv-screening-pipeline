package tr.edu.etu.singleton.ecsp.infrastructure.config;

import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Cache headers of the bundled SPA (17.2.5). Presentation infrastructure, not a pattern participant.
 * /assets/** holds Vite content-hashed files (cached for a year); /** serves index.html (also when
 * forwarded by SpaForwardController), favicon.svg and every other static file with no-cache.
 */
@Configuration(proxyBeanMethods = false)
public class SpaResourceConfig implements WebMvcConfigurer {

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    registry
        .addResourceHandler("/assets/**")
        .addResourceLocations("classpath:/static/assets/")
        .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    registry
        .addResourceHandler("/**")
        .addResourceLocations("classpath:/static/")
        .setCacheControl(CacheControl.noCache());
  }
}
