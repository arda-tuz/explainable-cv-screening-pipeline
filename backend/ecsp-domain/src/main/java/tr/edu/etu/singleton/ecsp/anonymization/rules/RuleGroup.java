package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Pattern: Composite (Composite) - PAT-15. A named group, treated exactly like one rule; prunable by id. */
public final class RuleGroup implements AnonymizationRule {
  private final String id;
  private final List<AnonymizationRule> children;

  public RuleGroup(String id, List<? extends AnonymizationRule> children) {
    this.id = Objects.requireNonNull(id);
    this.children = List.copyOf(children);
  }

  public static RuleGroup of(String id, AnonymizationRule... children) {
    return new RuleGroup(id, List.of(children));
  }

  @Override
  public String id() {
    return id;
  }

  @Override
  public List<Span> detect(AnonymizationInput input) {
    List<Span> spans = new ArrayList<>();
    for (AnonymizationRule child : children) spans.addAll(child.detect(input));
    return List.copyOf(spans);
  }

  public List<AnonymizationRule> children() {
    return children;
  }

  public RuleGroup without(Set<String> disabledIds) {
    return new RuleGroup(
        id,
        children.stream()
            .filter(c -> !disabledIds.contains(c.id()))
            .map(c -> c instanceof RuleGroup g ? g.without(disabledIds) : c)
            .toList());
  }
}
