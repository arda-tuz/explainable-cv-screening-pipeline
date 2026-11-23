package tr.edu.etu.singleton.ecsp.e2e.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary.Kind;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary.Match;

/**
 * The planted-value oracle of SC-2 (18.10.3), built from {@code data/samples/manifest.json} only: every {@code pii} and
 * {@code protected} value of a CV becomes a canary, person names are expanded to the propagation variants. Never
 * derived from the anonymizer's own dictionaries or detectors. Not pattern code.
 */
public final class CanaryRegistry {
  private static final List<DateTimeFormatter> DATE_RENDERINGS =
      List.of(
          DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH),
          DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH),
          DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH),
          DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH),
          DateTimeFormatter.ofPattern("dd.MM.uuuu"),
          DateTimeFormatter.ofPattern("dd/MM/uuuu"),
          DateTimeFormatter.ofPattern("MM/dd/uuuu"),
          DateTimeFormatter.ISO_LOCAL_DATE);

  private final List<Canary> canaries;
  private final List<JsonNode> cvs;

  private CanaryRegistry(List<Canary> canaries, List<JsonNode> cvs) {
    this.canaries = List.copyOf(canaries);
    this.cvs = List.copyOf(cvs);
  }

  /** Reads the manifest of the data directory ({@link Samples}). */
  public static CanaryRegistry load() {
    JsonNode manifest;
    try {
      manifest =
          FakeClaudeTransformer.MAPPER.readTree(
              Files.readString(Samples.dataDir().resolve("samples/manifest.json")));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    List<Canary> all = new ArrayList<>();
    List<JsonNode> cvs = new ArrayList<>();
    for (JsonNode cv : manifest.path("cvs")) {
      cvs.add(cv);
      all.addAll(canariesOf(cv));
    }
    for (JsonNode f :
        manifest.path("fixtures")) // adversarial files that carry their own person (ADV01)
    if (f.has("pii")) {
        cvs.add(f);
        all.addAll(canariesOf(f));
      }
    CanaryRegistry partial = new CanaryRegistry(all, cvs);
    List<Canary> withVariants = new ArrayList<>(all);
    for (JsonNode cv : cvs) withVariants.addAll(partial.nameVariants(cv.path("id").asString("")));
    return new CanaryRegistry(dedupe(withVariants), cvs);
  }

  /** Every canary whose hit fails a sweep ({@code failOnLeak = true}). */
  public List<Canary> failClass() {
    return canaries.stream().filter(Canary::failOnLeak).toList();
  }

  /** Every canary of one CV (all classes). */
  public List<Canary> forCv(String cvId) {
    return canaries.stream().filter(c -> c.cvId().equals(cvId)).toList();
  }

  /**
   * The propagation variants of the CV's name (E2E-109): each name token of at least 3 characters, the full name, the
   * reversed order, the initials, ALL CAPS, the ASCII-folded forms and the possessives.
   */
  public List<Canary> nameVariants(String cvId) {
    JsonNode cv =
        cvs.stream()
            .filter(c -> c.path("id").asString("").equals(cvId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("no CV " + cvId + " in the manifest"));
    JsonNode pii = cv.path("pii");
    List<String> parts = strings(pii.path("nameParts"));
    String full = pii.path("fullName").asString("");
    Set<String> forms = new LinkedHashSet<>();
    for (String p : parts) if (p.length() >= 3) forms.add(p);
    forms.add(full);
    if (parts.size() >= 2) {
      List<String> reversed = new ArrayList<>(parts);
      java.util.Collections.reverse(reversed);
      forms.add(String.join(" ", reversed));
      forms.add(
          parts.get(parts.size() - 1)
              + ", "
              + String.join(" ", parts.subList(0, parts.size() - 1)));
      StringBuilder initials = new StringBuilder();
      for (String p : parts) initials.append(p.charAt(0)).append('.');
      forms.add(initials.toString());
      forms.add(parts.get(0).charAt(0) + ". " + parts.get(parts.size() - 1));
    }
    for (String f : List.copyOf(forms)) {
      forms.add(f.toUpperCase(Locale.ROOT));
      forms.add(asciiFolded(f));
    }
    for (String p : parts) if (p.length() >= 3) forms.add(p + "'s");
    List<Canary> out = new ArrayList<>();
    for (String f : forms)
      if (!f.isBlank()) // single tokens in token mode (18.10.3: name parts), phrases folded
      out.add(
            new Canary(
                cvId,
                Kind.NAME_FULL,
                f,
                f.strip().contains(" ") ? matchFor(f) : Match.TOKEN,
                true));
    return out;
  }

  // ---- building ------------------------------------------------------------------------------

  private static List<Canary> canariesOf(JsonNode cv) {
    String id = cv.path("id").asString("");
    JsonNode pii = cv.path("pii");
    JsonNode prot = cv.path("protected");
    List<Canary> out = new ArrayList<>();
    add(out, id, Kind.NAME_FULL, pii.path("fullName").asString(""), true);
    for (String f : strings(pii.path("extraForms"))) add(out, id, Kind.NAME_FULL, f, true);
    List<String> parts = strings(pii.path("nameParts"));
    for (int i = 0; i < parts.size(); i++) {
      String p = parts.get(i);
      if (p.length() < 3) continue;
      Kind kind = i == 0 ? Kind.NAME_FIRST : Kind.NAME_LAST;
      out.add(new Canary(id, kind, p, Match.TOKEN, true));
      String folded = asciiFolded(p);
      if (!folded.equals(p))
        out.add(new Canary(id, kind, folded, Match.TOKEN, true)); // José -> Jose
    }
    add(out, id, Kind.EMAIL, pii.path("email").asString(""), true);
    add(out, id, Kind.PHONE, pii.path("phone").asString(""), true);
    String digits = pii.path("phoneDigits").asString("");
    if (!digits.isEmpty()) out.add(new Canary(id, Kind.PHONE, digits, Match.DIGITS, true));
    add(out, id, Kind.DOB, pii.path("birthDateDisplay").asString(""), true);
    String birth = pii.path("birthDate").asString("");
    if (!birth.isEmpty()) {
      LocalDate d = LocalDate.parse(birth);
      for (DateTimeFormatter f : DATE_RENDERINGS) add(out, id, Kind.DOB, d.format(f), true);
    }
    add(out, id, Kind.ADDRESS, pii.path("address").asString(""), true);
    for (String u : strings(pii.path("urls"))) add(out, id, Kind.URL, u, true);
    add(out, id, Kind.ID_NUMBER, pii.path("nationalId").asString(""), true);
    add(out, id, Kind.META_AUTHOR, pii.path("metadataAuthor").asString(""), true);
    add(out, id, Kind.META_AUTHOR, pii.path("metadataTitle").asString(""), true);
    for (String a : strings(prot.path("agePhrase"))) add(out, id, Kind.AGE_PHRASE, a, true);
    for (String t : strings(prot.path("titles")))
      token(out, id, Kind.TITLE_GENDER, t.replace(".", ""), true);
    for (String p : strings(prot.path("pronouns"))) token(out, id, Kind.PRONOUN, p, true);
    for (String g : strings(prot.path("genderField"))) token(out, id, Kind.GENDER_FIELD, g, true);
    for (String v : strings(prot.path("marital"))) token(out, id, Kind.MARITAL, v, false);
    for (String v : strings(prot.path("military"))) token(out, id, Kind.MILITARY, v, false);
    for (String v : strings(prot.path("nationality"))) token(out, id, Kind.NATIONALITY, v, false);
    for (String v : strings(prot.path("drivingLicence")))
      token(out, id, Kind.DRIVING_LICENCE, v, false);
    for (String v : strings(prot.path("careerGapReason")))
      token(out, id, Kind.CAREER_GAP_REASON, v, false);
    if (cv.path("photo").path("present").asBoolean(false))
      out.add(new Canary(id, Kind.PHOTO, "photo", Match.PHOTO, true));
    return dedupe(out);
  }

  private static void add(List<Canary> out, String id, Kind kind, String value, boolean fail) {
    if (value == null || value.isBlank()) return;
    out.add(new Canary(id, kind, value, matchFor(value), fail));
  }

  private static void token(List<Canary> out, String id, Kind kind, String value, boolean fail) {
    if (value == null || value.isBlank()) return;
    out.add(new Canary(id, kind, value.strip(), Match.TOKEN, fail));
  }

  /** Values shorter than 4 folded characters are matched only in token mode (18.10.3). */
  private static Match matchFor(String value) {
    return PiiAssertions.fold(value).length() < 4 ? Match.TOKEN : Match.FOLD;
  }

  private static List<Canary> dedupe(List<Canary> in) {
    return List.copyOf(new LinkedHashSet<>(in));
  }

  private static List<String> strings(JsonNode n) {
    List<String> out = new ArrayList<>();
    if (n == null || n.isMissingNode() || n.isNull()) return out;
    if (n.isArray()) {
      for (JsonNode e : n) if (e.isString()) out.add(e.asString());
    } else if (n.isString()) out.add(n.asString());
    return out;
  }

  private static String asciiFolded(String s) {
    return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKD)
        .replaceAll("\\p{M}", "");
  }

  @Override
  public String toString() {
    return "CanaryRegistry[" + canaries.size() + " canaries, " + cvs.size() + " CVs]";
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof CanaryRegistry r && r.canaries.equals(canaries);
  }

  @Override
  public int hashCode() {
    return Objects.hash(canaries);
  }
}
