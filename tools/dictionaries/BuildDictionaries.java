import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Collator;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Dictionary generator of spec 9.14.2: a single-file Java 21 program (JDK only), run once from the repository root,
 * outputs committed. Not part of the Maven build (2.11).
 *
 * <pre>
 * java tools/dictionaries/BuildDictionaries.java --ssa names.zip --census Names_2010Census.csv \
 *     --out backend/ecsp-domain/src/main/resources/anonymization [--retrieved 2026-10-22]
 * </pre>
 *
 * (1) reads the locally downloaded SSA national baby names ({@code names.zip}, files {@code yobYYYY.txt}) and the
 * US Census 2010 surnames file B ({@code Names_2010Census.csv}); (2) keeps the top 5,000 given names by total count
 * 1940..2010 and the top 10,000 surnames by rank (name column only); (3) merges {@code supplement/<file>}; (4)
 * de-duplicates by the folded key of {@code Lexicon.entryKey} and sorts with {@code Collator.getInstance(Locale.ROOT)};
 * (5) writes {@code first-names.en.txt}, {@code surnames.en.txt} and {@code README.md}. The curated files are edited
 * by hand in the output directory; the README only records their entry counts.
 */
public final class BuildDictionaries {

  static final String VERSION = "1.0";
  static final int FIRST_NAMES = 5_000;
  static final int SURNAMES = 10_000;
  static final int FIRST_YEAR = 1940;
  static final int LAST_YEAR = 2010;
  static final int MAX_ENTRY_CHARS = 60;

  static final String SSA_URL = "https://www.ssa.gov/oact/babynames/names.zip";
  static final String CENSUS_URL = "https://www2.census.gov/topics/genealogy/2010surnames/names.zip";
  static final List<String> CURATED =
      List.of(
          "ambiguous-names.txt",
          "tech-name-collisions.txt",
          "org-words.txt",
          "role-words.txt",
          "reference-headings.txt",
          "section-headings.txt",
          "skills-allowlist.txt",
          "seed-noise.txt");

  public static void main(String[] args) throws IOException {
    Map<String, String> opt = options(args);
    Path ssa = Path.of(require(opt, "--ssa"));
    Path census = Path.of(require(opt, "--census"));
    Path out = Path.of(require(opt, "--out"));
    Path supplement = Path.of("tools", "dictionaries", "supplement");
    String retrieved = opt.getOrDefault("--retrieved", LocalDate.now().toString());

    List<String> first = merge(topGivenNames(ssa), supplement.resolve("first-names.en.txt"));
    List<String> last = merge(topSurnames(census), supplement.resolve("surnames.en.txt"));
    write(
        out.resolve("first-names.en.txt"),
        "Given names: US SSA national baby names, top "
            + FIRST_NAMES
            + " by total count "
            + FIRST_YEAR
            + ".."
            + LAST_YEAR
            + " (CC0), plus supplement/first-names.en.txt.",
        first);
    write(
        out.resolve("surnames.en.txt"),
        "Surnames: US Census 2010 surnames file B, top "
            + SURNAMES
            + " by rank, name column only (CC0), plus supplement/surnames.en.txt.",
        last);
    writeReadme(out, retrieved, first.size(), last.size());
    System.out.println("first-names.en.txt " + first.size() + ", surnames.en.txt " + last.size());
  }

  /** Top given names by total count over FIRST_YEAR..LAST_YEAR, both sexes summed. */
  static List<String> topGivenNames(Path zip) throws IOException {
    Map<String, Long> counts = new HashMap<>();
    try (ZipFile z = new ZipFile(zip.toFile(), StandardCharsets.US_ASCII)) {
      for (int year = FIRST_YEAR; year <= LAST_YEAR; year++) {
        ZipEntry e = z.getEntry("yob" + year + ".txt");
        if (e == null) throw new IllegalStateException("missing yob" + year + ".txt in " + zip);
        try (BufferedReader r =
            new BufferedReader(new InputStreamReader(z.getInputStream(e), StandardCharsets.US_ASCII))) {
          for (String line; (line = r.readLine()) != null; ) {
            String[] f = line.split(",");                                  // Name,Sex,Count
            if (f.length == 3) counts.merge(f[0].strip(), Long.parseLong(f[2].strip()), Long::sum);
          }
        }
      }
    }
    return counts.entrySet().stream()
        .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
        .limit(FIRST_NAMES)
        .map(Map.Entry::getKey)
        .toList();
  }

  /** Top surnames by rank; the name column only, title-cased ("SMITH" -> "Smith"). */
  static List<String> topSurnames(Path csv) throws IOException {
    List<String[]> rows = new ArrayList<>();
    try (Stream<String> lines = Files.lines(csv, StandardCharsets.UTF_8)) {
      lines.skip(1).forEach(l -> rows.add(l.split(",")));               // name,rank,count,...
    }
    return rows.stream()
        .filter(f -> f.length > 1 && f[1].strip().matches("\\d+") && Integer.parseInt(f[1].strip()) > 0)
        .sorted(Comparator.comparingInt((String[] f) -> Integer.parseInt(f[1].strip())))
        .limit(SURNAMES)
        .map(f -> titleCase(f[0].strip()))
        .toList();
  }

  /** Generated entries plus the supplement, de-duplicated by folded key (first spelling wins), Collator-sorted. */
  static List<String> merge(List<String> generated, Path supplementFile) throws IOException {
    Map<String, String> byKey = new LinkedHashMap<>();
    List<String> all = new ArrayList<>(generated);
    if (Files.exists(supplementFile)) all.addAll(Files.readAllLines(supplementFile, StandardCharsets.UTF_8));
    for (String raw : all) {
      String line = raw.strip();
      if (line.isEmpty() || line.startsWith("#")) continue;
      String key = entryKey(line);
      if (key.isEmpty() || key.length() > MAX_ENTRY_CHARS) throw new IllegalStateException("bad entry: " + line);
      byKey.putIfAbsent(key, line);
    }
    List<String> out = new ArrayList<>(byKey.values());
    out.sort(Collator.getInstance(Locale.ROOT));
    return out;
  }

  /**
   * The key of Lexicon.entryKey for a one-line entry: NFKC, invisible characters removed, typographic spaces and
   * dashes unified, strip, TextFold (one char to one char), single spaces. Kept in step with spec 9.5 and 9.14.4.
   */
  static String entryKey(String raw) {
    String t = Normalizer.normalize(raw, Normalizer.Form.NFKC);
    t = t.replaceAll("[\\u200B\\u200C\\u200D\\u2060\\uFEFF\\u00AD]", "");
    t = t.replaceAll("[\\u00A0\\u2007\\u202F\\u2000-\\u200A\\u205F\\u3000]", " ");
    t = t.replaceAll("[\\u2010-\\u2015\\u2212]", "-");
    return fold(t.strip()).replaceAll("[ \\t]+", " ");
  }

  /** TextFold of spec 9.5.2. */
  static String fold(String s) {
    StringBuilder b = new StringBuilder(s.length());
    for (char c : s.toCharArray()) {
      b.append(
          switch (c) {
            case 'I', 'î', 'Î', 'í', 'Í', 'ì', 'Ì', 'ï', 'Ï' -> 'i';
            case 'ç', 'Ç' -> 'c';
            case 'ö', 'Ö', 'ó', 'Ó', 'ò', 'Ò', 'ô', 'Ô', 'õ', 'Õ', 'ø', 'Ø' -> 'o';
            case 'ü', 'Ü', 'û', 'Û', 'ú', 'Ú', 'ù', 'Ù' -> 'u';
            case 'â', 'Â', 'á', 'Á', 'à', 'À', 'ä', 'Ä', 'ã', 'Ã', 'å', 'Å' -> 'a';
            case 'é', 'É', 'è', 'È', 'ê', 'Ê', 'ë', 'Ë' -> 'e';
            case 'ñ', 'Ñ' -> 'n';
            case 'ý', 'Ý', 'ÿ' -> 'y';
            default -> Character.toLowerCase(c);
          });
    }
    return b.toString();
  }

  /** "MCDONALD" -> "Mcdonald", "SMITH-JONES" -> "Smith-Jones" (the spelling is cosmetic: lookups use the key). */
  static String titleCase(String upper) {
    StringBuilder b = new StringBuilder(upper.length());
    boolean start = true;
    for (char c : upper.toCharArray()) {
      b.append(start ? Character.toUpperCase(c) : Character.toLowerCase(c));
      start = !Character.isLetter(c);
    }
    return b.toString();
  }

  static void write(Path file, String header, List<String> entries) throws IOException {
    List<String> lines = new ArrayList<>();
    lines.add("# " + header);
    lines.add("# Generated by tools/dictionaries/BuildDictionaries.java " + VERSION + " (spec 9.14.2); do not edit by hand.");
    lines.addAll(entries);
    Files.write(file, lines, StandardCharsets.UTF_8);
  }

  static void writeReadme(Path out, String retrieved, int firstCount, int lastCount) throws IOException {
    StringBuilder md = new StringBuilder();
    md.append("# Anonymization dictionaries\n\n")
        .append("Read by `anonymization.rules.ClasspathDictionarySource` (spec 9.14). UTF-8, one entry per line, `#` starts a ")
        .append("comment line; entries are folded at load time (`Lexicon.entryKey`). Generated by ")
        .append("`tools/dictionaries/BuildDictionaries.java` ").append(VERSION).append(" on ").append(retrieved).append(".\n\n")
        .append("| File | Source | Retrieved | Licence | Entries |\n|---|---|---|---|---|\n")
        .append("| `first-names.en.txt` | US SSA national baby names, top ").append(FIRST_NAMES).append(" by total count ")
        .append(FIRST_YEAR).append("..").append(LAST_YEAR).append(" (").append(SSA_URL)
        .append("), plus `tools/dictionaries/supplement/first-names.en.txt` | ").append(retrieved).append(" | CC0 | ")
        .append(firstCount).append(" |\n")
        .append("| `surnames.en.txt` | US Census 2010 surnames file B, top ").append(SURNAMES)
        .append(" by rank, name column only (").append(CENSUS_URL)
        .append("), plus `tools/dictionaries/supplement/surnames.en.txt` | ").append(retrieved).append(" | CC0 | ")
        .append(lastCount).append(" |\n");
    for (String f : CURATED) {
      long n;
      try (Stream<String> lines = Files.lines(out.resolve(f), StandardCharsets.UTF_8)) {
        n = lines.map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).count();
      }
      md.append("| `").append(f).append("` | team-curated (spec 9.14.3), edited by hand | - | team | ").append(n).append(" |\n");
    }
    Files.writeString(out.resolve("README.md"), md.toString(), StandardCharsets.UTF_8);
  }

  static Map<String, String> options(String[] args) {
    Map<String, String> opt = new HashMap<>();
    for (int i = 0; i + 1 < args.length; i += 2) opt.put(args[i], args[i + 1]);
    return opt;
  }

  static String require(Map<String, String> opt, String name) {
    String v = opt.get(name);
    if (v == null) {
      System.err.println(
          "usage: java tools/dictionaries/BuildDictionaries.java --ssa names.zip --census Names_2010Census.csv"
              + " --out backend/ecsp-domain/src/main/resources/anonymization [--retrieved YYYY-MM-DD]");
      System.exit(2);
    }
    return v;
  }
}
