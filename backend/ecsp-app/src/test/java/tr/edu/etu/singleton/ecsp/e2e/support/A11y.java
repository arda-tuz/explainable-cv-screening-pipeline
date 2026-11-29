package tr.edu.etu.singleton.ecsp.e2e.support;

import com.deque.html.axecore.playwright.AxeBuilder;
import com.deque.html.axecore.results.AxeResults;
import com.deque.html.axecore.results.Rule;
import com.microsoft.playwright.Page;
import java.util.List;

/** axe-core scan of 18.12.1 / 16.17.2: zero violations for the WCAG 2.2 AA tag set. Not pattern code. */
public final class A11y {
  static final List<String> TAGS = List.of("wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa");

  /**
   * Settled: no finite CSS transition or animation still runs (the endless {@code ecsp-spin} and skeleton shimmer are
   * ignored) and every open dialog is fully opaque, so a modal that is still fading in is never measured.
   */
  private static final String SETTLED =
      "() => document.getAnimations().every(a => a.playState !== 'running'"
          + " || a.effect.getComputedTiming().iterations === Infinity)"
          + " && [...document.querySelectorAll('[role=dialog]')].every(d => {"
          + " for (let e = d; e; e = e.parentElement)"
          + " if (parseFloat(getComputedStyle(e).opacity) < 1) return false;"
          + " return true; })";

  private A11y() {}

  /** Fails with every violated rule id, its impact and node count; {@code state} names the page state scanned. */
  public static void assertNoViolations(Page page, String state) {
    // a dialog or drawer that is still fading in is measured half transparent (color-contrast on
    // its own
    // texts); scan only once every CSS transition and animation of the page has finished
    page.waitForFunction(SETTLED);
    AxeResults results = new AxeBuilder(page).withTags(TAGS).analyze();
    List<Rule> violations = results.getViolations();
    if (violations == null || violations.isEmpty()) return;
    StringBuilder b =
        new StringBuilder("axe-core: " + violations.size() + " violation(s) in state " + state);
    for (Rule r : violations)
      b.append("\n  ")
          .append(r.getId())
          .append(" (")
          .append(r.getImpact())
          .append(", ")
          .append(r.getNodes() == null ? 0 : r.getNodes().size())
          .append(" node(s)): ")
          .append(r.getHelp())
          .append(" -> ")
          .append(firstTargets(r));
    throw new AssertionError(b.toString());
  }

  /** The selectors of the first three offending nodes (18.12.1). */
  private static String firstTargets(Rule r) {
    if (r.getNodes() == null) return "[]";
    return r.getNodes().stream()
        .limit(3)
        .map(n -> String.valueOf(n.getTarget()))
        .toList()
        .toString();
  }
}
