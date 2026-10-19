package tr.edu.etu.singleton.ecsp.api;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Forwards client-side routes of the React SPA (section 16.7) to index.html.
 * Presentation infrastructure, not a pattern participant. Paths with a dot (files) and the
 * reserved first segments api, v3, assets, swagger-ui, actuator, error are never matched.
 */
@Controller
public final class SpaForwardController {

  private static final String FIRST =
      "{first:(?!api$|v3$|assets$|swagger-ui$|actuator$|error$)[^.]+}";

  @GetMapping({
    "/",
    "/" + FIRST,
    "/" + FIRST + "/{second:[^.]+}",
    "/" + FIRST + "/{second:[^.]+}/{third:[^.]+}"
  })
  public String forward() {
    return "forward:/index.html";
  }
}
