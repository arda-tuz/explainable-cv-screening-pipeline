package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The vendored dictionaries, folded (TextFold) at load time. Immutable; shared by the stateless leaves, the
 * name detector and the receipt. toString prints sizes only.
 */
public record Lexicon(
    Set<String> firstNames,
    Set<String> surnames,
    Set<String> ambiguousNames,
    Set<String> techCollisions,
    Set<String> orgWords,
    Set<String> roleWords,
    Set<String> referenceHeadings,
    Set<String> sectionHeadings,
    Set<String> skills,
    Set<String> seedNoise) {

  public static final int MAX_ENTRY_CHARS = 60;

  public Lexicon {
    firstNames = Set.copyOf(firstNames);
    surnames = Set.copyOf(surnames);
    ambiguousNames = Set.copyOf(ambiguousNames);
    techCollisions = Set.copyOf(techCollisions);
    orgWords = Set.copyOf(orgWords);
    roleWords = Set.copyOf(roleWords);
    referenceHeadings = Set.copyOf(referenceHeadings);
    sectionHeadings = Set.copyOf(sectionHeadings);
    skills = Set.copyOf(skills);
    seedNoise = Set.copyOf(seedNoise);
  }

  public static Lexicon load(DictionarySource source) {
    Objects.requireNonNull(source);
    Set<String> first = parse(source, "first-names.en.txt");
    Set<String> last = parse(source, "surnames.en.txt");
    Set<String> references = parse(source, "reference-headings.txt");
    Set<String> headings = parse(source, "section-headings.txt");
    headings.addAll(references);
    return new Lexicon(
        first,
        last,
        parse(source, "ambiguous-names.txt"),
        parse(source, "tech-name-collisions.txt"),
        parse(source, "org-words.txt"),
        parse(source, "role-words.txt"),
        references,
        headings,
        parse(source, "skills-allowlist.txt"),
        parse(source, "seed-noise.txt"));
  }

  /** Folded form of one dictionary line: NFKC + normalization, fold, single spaces. */
  public static String entryKey(String raw) {
    return TextFold.fold(TextNormalizer.normalize(raw).strip()).replaceAll("[ \\t]+", " ");
  }

  private static Set<String> parse(DictionarySource source, String name) {
    Set<String> out = new HashSet<>();
    List<String> lines = source.lines(name);
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i).strip();
      if (line.isEmpty() || line.startsWith("#")) continue;
      String key = entryKey(line);
      if (key.isEmpty() || key.length() > MAX_ENTRY_CHARS)
        throw new IllegalStateException("ERR-ANON-DICTIONARY-ENTRY: " + name + ":" + (i + 1));
      out.add(key);
    }
    return out;
  }

  public boolean isFirstName(String folded) {
    return firstNames.contains(folded);
  }

  public boolean isSurname(String folded) {
    return surnames.contains(folded);
  }

  public boolean isAmbiguous(String folded) {
    return ambiguousNames.contains(folded);
  }

  public boolean isTech(String folded) {
    return techCollisions.contains(folded);
  }

  public boolean isOrgWord(String folded) {
    return orgWords.contains(folded);
  }

  public boolean isRoleWord(String folded) {
    return roleWords.contains(folded);
  }

  public boolean isReferenceHeading(String folded) {
    return referenceHeadings.contains(folded);
  }

  public boolean isSectionHeading(String folded) {
    return sectionHeadings.contains(folded);
  }

  public boolean isSkill(String folded) {
    return skills.contains(folded);
  }

  public boolean isSeedNoise(String folded) {
    return seedNoise.contains(folded);
  }

  /** A word or phrase that is never a person name in a CV: technology, skill, institution, role or heading. */
  public boolean isAllowlisted(String folded) {
    return techCollisions.contains(folded)
        || skills.contains(folded)
        || orgWords.contains(folded)
        || roleWords.contains(folded)
        || sectionHeadings.contains(folded);
  }

  @Override
  public String toString() {
    return "Lexicon[first="
        + firstNames.size()
        + ", surnames="
        + surnames.size()
        + ", ambiguous="
        + ambiguousNames.size()
        + ", tech="
        + techCollisions.size()
        + ", org="
        + orgWords.size()
        + ", role="
        + roleWords.size()
        + ", headings="
        + sectionHeadings.size()
        + ", skills="
        + skills.size()
        + ", seedNoise="
        + seedNoise.size()
        + "]";
  }
}
