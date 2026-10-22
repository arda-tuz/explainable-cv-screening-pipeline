package tr.edu.etu.singleton.ecsp.anonymization.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/** Demonstrates PAT-15 Composite. */
@Tag("locale-sensitive")
class RuleGroupTest {

  private static final Leaves LEAVES = Leaves.standard(new EmptyDictionarySource());
  private static final List<String> PHONE_LEAVES =
      List.of("phone-intl", "phone-uk", "phone-nanp", "phone-labeled");

  @Test
  void withoutTier2RemovesTheSubtreeAndLeavesTheOriginalUnchanged() {
    RuleGroup original = (RuleGroup) RuleCatalog.anonymizerTree(LEAVES, Set.of());
    Set<String> before = idsOf(original);

    RuleGroup pruned = original.without(Set.of("tier-2"));

    assertThat(idsOf(pruned))
        .doesNotContain("tier-2", "marital-line", "life-event", "gendered-org")
        .contains("tier-1", "contact", "email");
    assertThat(idsOf(original)).isEqualTo(before).contains("tier-2", "marital-line");
    assertThat(pruned).isNotSameAs(original);
  }

  @Test
  void withoutPhonesRemovesTheNestedGroupInsideContact() {
    RuleGroup pruned = (RuleGroup) RuleCatalog.anonymizerTree(LEAVES, Set.of("phones"));

    RuleGroup contact = childGroup(childGroup(pruned, "tier-1"), "contact");
    assertThat(contact.children())
        .extracting(AnonymizationRule::id)
        .containsExactly("email", "email-obfuscated", "urls", "address");
    assertThat(idsOf(pruned)).doesNotContain("phones").doesNotContainAnyElementsOf(PHONE_LEAVES);
    assertThat(RuleCatalog.ruleIds(LEAVES))
        .hasSize(59)
        .contains("phones")
        .containsAll(PHONE_LEAVES);
  }

  @Test
  void groupSpansAreTheChildrenSpansInChildOrder() {
    Span first = new Span(10, 12, TokenType.EMAIL, 96, "b");
    Span second = new Span(0, 4, TokenType.PHONE, 85, "a");
    Span third = new Span(5, 8, TokenType.URL, 93, "c");
    RuleGroup inner = RuleGroup.of("inner", new FixedRule("a", second), new FixedRule("c", third));
    RuleGroup outer = RuleGroup.of("outer", new FixedRule("b", first), inner);

    List<Span> spans = outer.detect(new AnonymizationInput("x".repeat(20), Set.of()));

    assertThat(spans).containsExactly(first, second, third);
  }

  private static Set<String> idsOf(AnonymizationRule rule) {
    Set<String> ids = new TreeSet<>();
    collect(rule, ids);
    return ids;
  }

  private static void collect(AnonymizationRule rule, Set<String> ids) {
    ids.add(rule.id());
    if (rule instanceof RuleGroup g) g.children().forEach(c -> collect(c, ids));
  }

  private static RuleGroup childGroup(RuleGroup parent, String id) {
    return parent.children().stream()
        .filter(c -> c.id().equals(id))
        .map(RuleGroup.class::cast)
        .findFirst()
        .orElseThrow();
  }

  /** A leaf that reports fixed spans, so the order of a group's result is observable. */
  private static final class FixedRule implements AnonymizationRule {
    private final String id;
    private final List<Span> spans;

    FixedRule(String id, Span... spans) {
      this.id = id;
      this.spans = List.of(spans);
    }

    @Override
    public String id() {
      return id;
    }

    @Override
    public List<Span> detect(AnonymizationInput input) {
      return spans;
    }
  }

  /** Every dictionary empty: the tree shape does not depend on dictionary content. */
  private static final class EmptyDictionarySource implements DictionarySource {
    @Override
    public List<String> lines(String resourceName) {
      return List.of();
    }
  }
}
