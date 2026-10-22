package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** Pattern: Composite (assembly) - PAT-15. Two trees over the same stateless leaves. */
public final class RuleCatalog {

  private RuleCatalog() {}

  /** Recall-oriented: tier 1 always (pruning only by explicit configuration), tier 2 toggleable as a unit or per leaf. */
  public static AnonymizationRule anonymizerTree(Leaves l, Set<String> disabledIds) {
    RuleGroup contact =
        RuleGroup.of("contact", l.email(), l.obfuscatedEmail(), l.phones(), l.urls(), l.address());
    RuleGroup tier1 =
        RuleGroup.of(
            "tier-1",
            contact,
            l.ids(),
            l.birthAndAge(),
            l.protectedLines(),
            l.candidateName(),
            l.persons(),
            RuleGroup.of("gendered-en", l.pronounsEn(), l.titlesEn(), l.genderedNounsEn()));
    return RuleGroup.of("anonymizer", tier1, l.tier2()).without(disabledIds);
  }

  /** Precision-oriented, never pruned: every finding of this tree is HARD (blocks at egress, quarantines at the source). */
  public static AnonymizationRule guardTree(Leaves l) {
    return RuleGroup.of(
        "guard-high-precision",
        l.email(),
        l.obfuscatedEmail(),
        l.ssnUs(),
        l.ninoUk(),
        l.iban(),
        l.strictPhones(),
        l.profileUrls(),
        l.labeledDob(),
        l.agePhrase(),
        l.labeledAddress(),
        l.titleBeforeName());
  }

  /** Every id in the unpruned anonymizer tree, groups included (startup validation of ecsp.anonymization.disabled-rules). */
  public static Set<String> ruleIds(Leaves l) {
    Set<String> ids = new TreeSet<>();
    collect(anonymizerTree(l, Set.of()), ids);
    return Collections.unmodifiableSet(ids);
  }

  private static void collect(AnonymizationRule r, Set<String> ids) {
    ids.add(r.id());
    if (r instanceof RuleGroup g) g.children().forEach(c -> collect(c, ids));
  }
}
