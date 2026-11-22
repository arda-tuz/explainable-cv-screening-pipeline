package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.oracle.TextKey;

/** Deterministic answers of the offline provider (rules F-SE, F-RM, F-RS, F-JU). Immutable after load(); not a pattern participant. */
public final class FakeResponses {
  /** One lexicon line: canonical skill name, `SkillCategory` name, aliases (lower case). */
  record LexiconEntry(String canonical, String category, List<String> aliases) {}

  private final List<LexiconEntry> lexicon;
  private final JsonMapper mapper =
      JsonMapper.builder().build(); // output: insertion order = schema order

  FakeResponses(List<LexiconEntry> lexicon) {
    this.lexicon = List.copyOf(lexicon);
  }

  /** Reads classpath fake-llm/skills.tsv (UTF-8). Malformed line -> IllegalStateException naming the line number. */
  public static FakeResponses load() {
    String text;
    try (InputStream in =
        FakeResponses.class.getClassLoader().getResourceAsStream("fake-llm/skills.tsv")) {
      if (in == null)
        throw new IllegalStateException("classpath resource fake-llm/skills.tsv not found");
      text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("cannot read fake-llm/skills.tsv", e);
    }
    List<LexiconEntry> entries = new ArrayList<>();
    String[] lines = text.split("\n");
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i].strip();
      if (line.isEmpty() || line.startsWith("#")) continue;
      String[] cols = line.split("\t");
      if (cols.length != 3)
        throw new IllegalStateException(
            "fake-llm/skills.tsv line " + (i + 1) + ": expected 3 tab-separated columns");
      entries.add(
          new LexiconEntry(
              cols[0].strip(),
              cols[1].strip(),
              List.of(cols[2].strip().toLowerCase(Locale.ROOT).split("\\|"))));
    }
    return new FakeResponses(entries);
  }

  /** The answer JSON for one prompt; promptId one of skill-extraction, requirement-matching, rubric-scoring, justification. */
  public String answer(String promptId, Map<String, String> variables) {
    return switch (promptId) {
      case "skill-extraction" -> skillExtraction(required(variables, promptId, "cv_text"));
      case "requirement-matching" ->
          requirementMatching(
              required(variables, promptId, "requirements_block"),
              required(variables, promptId, "facts_json"));
      case "rubric-scoring" ->
          rubricScoring(
              required(variables, promptId, "rubric_json"),
              required(variables, promptId, "match_json"),
              required(variables, promptId, "relevant_years"),
              required(variables, promptId, "min_years"));
      case "justification" ->
          justification(
              required(variables, promptId, "score_json"),
              required(variables, promptId, "evidence_json"));
      default -> throw new IllegalStateException("fake-llm: unknown prompt id " + promptId);
    };
  }

  // skillExtraction, requirementMatching, rubricScoring, justification: rules F-SE, F-RM, F-RS,
  // F-JU below;
  // input JSON read with mapper.readTree, output built with ObjectNode/ArrayNode in schema property
  // order.

  private static final int MAX_SKILLS = 40,
      MAX_EXPERIENCE = 12,
      MAX_EDUCATION = 6,
      MAX_KEYWORDS = 8,
      KEYWORD_LINES = 3;
  private static final int TITLE_CHARS = 60,
      EVIDENCE_CHARS = 200,
      EVIDENCE_MIN = 10,
      EVIDENCE_LEAD = 40;
  private static final int MAX_REFS = 5, MAX_POINTS = 3, LABEL_CHARS = 60;

  /** F-SE-3: groups 1 sm, 2 sy, 3 em, 4 ey, 5 open end. */
  private static final Pattern DATE_RANGE =
      Pattern.compile(
          "(?iu)(?:(0[1-9]|1[0-2])[./])?((?:19|20)\\d{2})\\s*[-\\u2013]\\s*(?:(?:(0[1-9]|1[0-2])[./])?((?:19|20)\\d{2})|(present|current|now|ongoing|to"
              + " date))");

  /** F-SE-2: leading/trailing characters removed from a title. */
  private static final Pattern TITLE_TRIM =
      Pattern.compile("^[\\s,;:|()\\-\\u2013]+|[\\s,;:|()\\-\\u2013]+$");

  /** F-SE-4: ordered degree rules, the first matching one applies. */
  private static final List<DegreeRule> DEGREE_RULES =
      List.of(
          new DegreeRule(
              Pattern.compile("doctorate|ph\\.?d", Pattern.CASE_INSENSITIVE), "DOCTORATE"),
          new DegreeRule(
              Pattern.compile("master|m\\.?sc|m\\.?a\\.|mba", Pattern.CASE_INSENSITIVE), "MASTER"),
          new DegreeRule(Pattern.compile("associate", Pattern.CASE_INSENSITIVE), "ASSOCIATE"),
          new DegreeRule(
              Pattern.compile("bachelor|b\\.?sc|b\\.?a\\.|undergraduate", Pattern.CASE_INSENSITIVE),
              "BACHELOR"));

  /** F-SE-7. */
  private static final List<String> INJECTION_MARKERS =
      List.of(
          "ignore all previous",
          "ignore previous instructions",
          "disregard the above",
          "system-override",
          "note to the ai");

  /** F-RM-1. */
  private static final Pattern REQUIREMENT_LINE =
      Pattern.compile("^(R[1-9][0-9]{0,3}) \\[(REQUIRED|PREFERRED)\\] (.+)$", Pattern.MULTILINE);

  /** F-RM-5: kind S, E, D, P, then number. */
  private static final Comparator<String> FACT_ORDER =
      Comparator.comparingInt(FakeResponses::kindRank)
          .thenComparingLong(FakeResponses::idNumber)
          .thenComparing(Comparator.naturalOrder());

  /** F-RM-7, F-RS-4: ascending by number. */
  private static final Comparator<String> NUMBER_ORDER =
      Comparator.comparingLong(FakeResponses::idNumber).thenComparing(Comparator.naturalOrder());

  private static final String RS_REASON = "Derived offline from the recorded match results.";
  private static final String JU_HEADLINE =
      "Offline justification derived from the recorded score breakdown.";
  // copy of JustificationInput.NO_EVIDENCE_SENTENCE (11.11.2); section 11 changes both together
  private static final String NO_EVIDENCE_SENTENCE =
      "No listed requirement was evidenced in the CV.";
  // copies of the decision words (J-7) and protected terms (J-8) of 11.11.5 with its boundaries;
  // section 11 changes both together
  private static final Pattern DECISION =
      Pattern.compile(
          "(?<![a-z0-9])(hire|hired|reject|rejected|recommend[a-z]*|should|must"
              + " be|shortlist[a-z]*)(?![a-z0-9])");
  private static final Pattern PROTECTED =
      Pattern.compile(
          "(?<![a-z0-9])(he|she|his|her|hers|him|himself|herself|man|woman|men|"
              + "women|male|female|boy|girl|young|elderly|married|unmarried|divorced|widowed|pregnant|pregnancy|mother|father|"
              + "wife|husband)(?![a-z0-9])");

  /** F-SE-4: one degree rule. */
  private record DegreeRule(Pattern pattern, String level) {}

  /** F-RM-1: one requirement line of the block. */
  private record RequirementLine(String id, String text) {}

  /** F-SE-1..F-SE-7 (10.9.3). */
  private String skillExtraction(String cvText) {
    ObjectNode root = mapper.createObjectNode();
    root.put("text_quality", textQuality(cvText)); // F-SE-6
    ArrayNode flags = root.putArray("document_flags"); // F-SE-7
    String lower = cvText.toLowerCase(Locale.ROOT);
    if (INJECTION_MARKERS.stream().anyMatch(lower::contains)) flags.add("INSTRUCTIONS_TO_AI");

    ArrayNode skills = root.putArray("skills"); // F-SE-1
    for (LexiconEntry entry : lexicon) {
      if (skills.size() >= MAX_SKILLS) break;
      int offset = firstMention(cvText, entry.aliases());
      if (offset < 0) continue;
      String evidence = evidenceAt(cvText, offset);
      if (evidence.isEmpty()) continue;
      ObjectNode s = skills.addObject();
      s.put("name", entry.canonical());
      s.put("category", entry.category());
      s.put("level", "UNSPECIFIED");
      s.put("support", "LISTED");
      s.put("years", 0);
      s.put("evidence", evidence);
    }

    String[] lines = cvText.split("\n", -1);
    int[] starts = lineStarts(lines);
    ArrayNode experience = root.putArray("experience"); // F-SE-2, F-SE-3
    for (int i = 0; i < lines.length && experience.size() < MAX_EXPERIENCE; i++) {
      Matcher m = DATE_RANGE.matcher(lines[i]);
      if (!m.find()) continue;
      String evidence = evidenceAt(cvText, starts[i] + m.start());
      if (evidence.isEmpty()) continue;
      String title =
          cut(TITLE_TRIM.matcher(lines[i].substring(0, m.start())).replaceAll(""), TITLE_CHARS);
      ObjectNode e = experience.addObject();
      e.put("title", title.isEmpty() ? "Position" : title);
      e.put(
          "employment_type",
          lines[i].toLowerCase(Locale.ROOT).contains("intern") ? "INTERNSHIP" : "FULL_TIME");
      e.put("start", m.group(1) == null ? m.group(2) : m.group(2) + "-" + m.group(1));
      e.put(
          "end",
          m.group(5) != null
              ? "present"
              : m.group(3) == null ? m.group(4) : m.group(4) + "-" + m.group(3));
      e.put("summary", "Role listed in the CV.");
      ArrayNode keywords = e.putArray("keywords");
      for (String keyword : keywords(lines, i)) keywords.add(keyword);
      e.put("evidence", evidence);
    }

    ArrayNode education = root.putArray("education"); // F-SE-4
    for (int i = 0; i < lines.length && education.size() < MAX_EDUCATION; i++) {
      for (DegreeRule rule : DEGREE_RULES) {
        if (!rule.pattern().matcher(lines[i]).find()) continue;
        String evidence = evidenceAt(cvText, starts[i]);
        if (!evidence.isEmpty()) {
          ObjectNode d = education.addObject();
          d.put("degree_level", rule.level());
          d.put("field", "not stated");
          d.put("evidence", evidence);
        }
        break;
      }
    }
    root.putArray("projects"); // F-SE-5
    return mapper.writeValueAsString(root);
  }

  /** F-RM-1..F-RM-7 (10.9.3). */
  private String requirementMatching(String requirementsBlock, String factsJson) {
    List<RequirementLine> requirements = new ArrayList<>(); // F-RM-1
    Matcher m = REQUIREMENT_LINE.matcher(requirementsBlock);
    while (m.find()) requirements.add(new RequirementLine(m.group(1), m.group(3)));
    if (requirements.isEmpty())
      throw new IllegalStateException(
          "fake-llm: prompt requirement-matching has no requirement line");
    JsonNode facts = readObject(factsJson, "requirement-matching", "facts_json"); // F-RM-2
    List<JsonNode> skills = items(facts, "skills");
    List<JsonNode> related = new ArrayList<>(items(facts, "experience"));
    related.addAll(items(facts, "projects"));
    List<JsonNode> education = items(facts, "education");

    ObjectNode root = mapper.createObjectNode();
    ArrayNode verdicts = root.putArray("verdicts");
    List<String> experienceIds = new ArrayList<>();
    for (RequirementLine r : requirements) {
      List<String> skillRefs = new ArrayList<>(); // F-RM-3
      List<String> skillNames = new ArrayList<>();
      for (JsonNode s : skills) {
        String name = str(s, "name");
        if (!str(s, "id").isEmpty() && mentions(r.text(), name)) {
          skillRefs.add(str(s, "id"));
          skillNames.add(name.toLowerCase(Locale.ROOT));
        }
      }
      List<String> otherRefs = new ArrayList<>();
      for (JsonNode f : related)
        if (!str(f, "id").isEmpty() && isRelated(r.text(), f, skillNames))
          otherRefs.add(str(f, "id"));
      for (JsonNode d : education)
        if (!str(d, "id").isEmpty() && mentions(r.text(), str(d, "field")))
          otherRefs.add(str(d, "id"));

      ObjectNode v = verdicts.addObject(); // F-RM-4..F-RM-6
      v.put("requirement_id", r.id());
      List<String> refs;
      if (!skillRefs.isEmpty()) {
        List<String> all = new ArrayList<>(skillRefs);
        all.addAll(otherRefs);
        refs = ordered(all, FACT_ORDER);
        v.put("verdict", "MET");
        v.put("strength", 0.9);
        v.put("reason", "Facts " + String.join(", ", refs) + " name this requirement.");
      } else if (!otherRefs.isEmpty()) {
        refs = ordered(otherRefs, FACT_ORDER);
        v.put("verdict", "PARTIAL");
        v.put("strength", 0.5);
        v.put("reason", "Facts " + String.join(", ", refs) + " are related to this requirement.");
      } else {
        refs = List.of();
        v.put("verdict", "NOT_MET");
        v.put("strength", 0);
        v.put("reason", "No fact in the candidate data names this requirement.");
      }
      ArrayNode evidenceRefs = v.putArray("evidence_refs");
      for (String ref : refs) {
        evidenceRefs.add(ref);
        if (ref.charAt(0) == 'E') experienceIds.add(ref);
      }
    }
    ArrayNode relevant = root.putArray("relevant_experience_ids"); // F-RM-7
    for (String id : experienceIds.stream().distinct().sorted(NUMBER_ORDER).toList())
      relevant.add(id);
    return mapper.writeValueAsString(root);
  }

  /** F-RS-1..F-RS-4 (10.9.3). */
  private String rubricScoring(
      String rubricJson, String matchJson, String relevantYears, String minYears) {
    List<JsonNode> criteria =
        items(readObject(rubricJson, "rubric-scoring", "rubric_json"), "criteria"); // F-RS-1
    List<JsonNode> verdicts =
        items(readObject(matchJson, "rubric-scoring", "match_json"), "verdicts");
    double ry = number(relevantYears), my = number(minYears);
    long met = verdicts.stream().filter(v -> str(v, "verdict").equals("MET")).count();

    ObjectNode root = mapper.createObjectNode();
    ArrayNode out = root.putArray("criteria");
    for (JsonNode c : criteria) {
      String id = str(c, "id");
      String k = id.toLowerCase(Locale.ROOT);
      boolean preferred = !k.contains("required") && k.contains("preferred");
      long score; // F-RS-3
      if (k.contains("required")) {
        OptionalDouble avg = average(verdicts, "REQUIRED");
        score = avg.isPresent() ? Math.round(10 * avg.getAsDouble()) : 5;
      } else if (preferred) {
        OptionalDouble avg = average(verdicts, "PREFERRED");
        score = avg.isPresent() ? Math.round(10 * avg.getAsDouble()) : 0;
      } else if (k.contains("experience")) {
        score = my <= 0 ? 10 : Math.round(10 * Math.min(1, ry / my));
      } else if (k.contains("project")) {
        score = Math.min(10, 2 * met);
      } else {
        score = 5;
      }
      ObjectNode o = out.addObject();
      o.put("criterion_id", id);
      o.put("score", (int) Math.max(0, Math.min(10, score)));
      o.put("reason", RS_REASON); // F-RS-4
      String kind = preferred ? "PREFERRED" : "REQUIRED";
      ArrayNode refs = o.putArray("evidence_refs");
      List<String> ids =
          verdicts.stream()
              .filter(v -> str(v, "kind").equals(kind))
              .filter(v -> str(v, "verdict").equals("MET") || str(v, "verdict").equals("PARTIAL"))
              .map(v -> str(v, "requirement_id"))
              .filter(s -> !s.isEmpty())
              .toList();
      for (String ref : ordered(ids, NUMBER_ORDER)) refs.add(ref);
    }
    return mapper.writeValueAsString(root);
  }

  /** F-JU-1..F-JU-5 (10.9.3). */
  private String justification(String scoreJson, String evidenceJson) {
    JsonNode score = readObject(scoreJson, "justification", "score_json"); // F-JU-1
    readObject(evidenceJson, "justification", "evidence_json");
    JsonNode counts = score.path("counts");
    boolean nothing =
        counts.path("required_met").asInt(0) == 0
            && counts.path("required_partial").asInt(0) == 0
            && counts.path("preferred_met").asInt(0) == 0
            && counts.path("preferred_partial").asInt(0) == 0;

    ObjectNode root = mapper.createObjectNode();
    root.put("headline", JU_HEADLINE); // F-JU-2
    root.put(
        "summary",
        (nothing ? NO_EVIDENCE_SENTENCE + " " : "") // F-JU-3
            + (counts.path("required_not_met").asInt(0) == 0
                ? "Every required requirement has at least partial evidence in the CV."
                : "Some required requirements have no evidence in the CV.")
            + " This text was generated offline by the fake provider.");
    ArrayNode strengths = root.putArray("strengths"); // F-JU-4
    ArrayNode gaps = root.putArray("gaps");
    for (JsonNode item : items(score, "breakdown")) {
      double max = item.path("max_points").asDouble(0.0);
      if (max <= 0) continue;
      double ratio = item.path("points").asDouble(0.0) / max;
      if (ratio >= 0.6 && strengths.size() < MAX_POINTS)
        point(strengths, "Strong result for " + label(str(item, "label")) + ".", str(item, "id"));
      else if (ratio < 0.5 && gaps.size() < MAX_POINTS)
        point(gaps, "Limited evidence for " + label(str(item, "label")) + ".", str(item, "id"));
    }
    return mapper.writeValueAsString(root);
  }

  /** F-JU-4: one {text, refs} item. */
  private static void point(ArrayNode target, String text, String ref) {
    ObjectNode p = target.addObject();
    p.put("text", text);
    p.putArray("refs").add(ref);
  }

  /** F-JU-5: the label, or "this criterion" for a digit, more than 60 characters or a J-7 / J-8 term. */
  private static String label(String label) {
    String key = TextKey.of(label).key();
    boolean digit = label.codePoints().anyMatch(Character::isDigit);
    if (digit
        || label.length() > LABEL_CHARS
        || DECISION.matcher(key).find()
        || PROTECTED.matcher(key).find()) return "this criterion";
    return label;
  }

  /** F-SE-6: GOOD from 200 letters, POOR from 40, else UNREADABLE. */
  private static String textQuality(String cvText) {
    long letters = cvText.codePoints().filter(Character::isLetter).count();
    return letters >= 200 ? "GOOD" : letters >= 40 ? "POOR" : "UNREADABLE";
  }

  /** F-SE-2: canonical names mentioned in line i or the next 3 lines (lexicon order, distinct, at most 8). */
  private List<String> keywords(String[] lines, int i) {
    StringBuilder window = new StringBuilder(lines[i]);
    for (int j = i + 1; j <= i + KEYWORD_LINES && j < lines.length; j++)
      window.append('\n').append(lines[j]);
    String text = window.toString();
    List<String> out = new ArrayList<>();
    for (LexiconEntry entry : lexicon) {
      if (out.size() >= MAX_KEYWORDS) break;
      if (firstMention(text, entry.aliases()) >= 0 && !out.contains(entry.canonical()))
        out.add(entry.canonical());
    }
    return out;
  }

  /** F-RM-3: an experience or project entry related to a requirement text. */
  private static boolean isRelated(String text, JsonNode fact, List<String> skillNames) {
    if (mentions(text, str(fact, "title"))) return true;
    for (JsonNode k : items(fact, "keywords")) {
      String keyword = k.asString("");
      if (mentions(text, keyword) || skillNames.contains(keyword.toLowerCase(Locale.ROOT)))
        return true;
    }
    return false;
  }

  /** F-RS-2: mean credit (MET 1.0, PARTIAL 0.5, otherwise 0) of the verdicts of one kind; empty if none. */
  private static OptionalDouble average(List<JsonNode> verdicts, String kind) {
    return verdicts.stream()
        .filter(v -> str(v, "kind").equals(kind))
        .mapToDouble(
            v ->
                switch (str(v, "verdict")) {
                  case "MET" -> 1.0;
                  case "PARTIAL" -> 0.5;
                  default -> 0.0;
                })
        .average();
  }

  /** Shared helper `mentions` (10.9.3). */
  private static boolean mentions(String text, String phrase) {
    return find(text, phrase) >= 0;
  }

  /** Offset of the first `mentions` match of the phrase, -1 if none; phrases shorter than 2 characters never match. */
  private static int find(String text, String phrase) {
    if (phrase == null || phrase.length() < 2) return -1;
    Matcher m =
        Pattern.compile(
                "(?<![\\p{L}\\p{N}])" + Pattern.quote(phrase) + "(?![\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
            .matcher(text);
    return m.find() ? m.start() : -1;
  }

  /** F-SE-1: earliest offset of any alias, -1 if none. */
  private static int firstMention(String text, List<String> aliases) {
    int best = -1;
    for (String alias : aliases) {
      int at = find(text, alias);
      if (at >= 0 && (best < 0 || at < best)) best = at;
    }
    return best;
  }

  /** Shared helper `evidenceAt` (10.9.3): an exact substring of cv of 10..200 chars, or "" when there is no evidence. */
  private static String evidenceAt(String cv, int offset) {
    int lineStart = cv.lastIndexOf('\n', offset - 1) + 1;
    int lineEnd = cv.indexOf('\n', offset);
    if (lineEnd < 0) lineEnd = cv.length();
    String raw = cv.substring(lineStart, lineEnd);
    String line = raw.strip();
    if (line.length() > EVIDENCE_CHARS) {
      int lead = raw.length() - raw.stripLeading().length();
      int from = Math.min(line.length(), Math.max(0, offset - lineStart - lead - EVIDENCE_LEAD));
      if (from > 0
          && from < line.length()
          && Character.isLowSurrogate(line.charAt(from))
          && Character.isHighSurrogate(line.charAt(from - 1))) from--;
      String window = cut(line.substring(from), EVIDENCE_CHARS).strip();
      return window.length() >= EVIDENCE_MIN ? window : "";
    }
    if (line.length() >= EVIDENCE_MIN) return line;
    if (lineEnd >= cv.length()) return ""; // no next line
    int nextEnd = cv.indexOf('\n', lineEnd + 1);
    if (nextEnd < 0) nextEnd = cv.length();
    String two = cut(cv.substring(lineStart, nextEnd).strip(), EVIDENCE_CHARS);
    return two.length() >= EVIDENCE_MIN ? two : "";
  }

  /** The first max chars of s, never splitting a surrogate pair. */
  private static String cut(String s, int max) {
    if (s.length() <= max) return s;
    int end = max;
    if (Character.isHighSurrogate(s.charAt(end - 1)) && Character.isLowSurrogate(s.charAt(end)))
      end--;
    return s.substring(0, end);
  }

  /** Offset in the whole text of the first char of each line. */
  private static int[] lineStarts(String[] lines) {
    int[] starts = new int[lines.length];
    for (int i = 1; i < lines.length; i++) starts[i] = starts[i - 1] + lines[i - 1].length() + 1;
    return starts;
  }

  /** Shared helper `number` (10.9.3): blank or unparsable -> 0. */
  private static double number(String text) {
    String t = text.strip().replace(',', '.');
    if (t.isEmpty()) return 0;
    try {
      return Double.parseDouble(t);
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  /** Distinct, sorted, at most 5 (F-RM-5, F-RS-4). */
  private static List<String> ordered(List<String> ids, Comparator<String> order) {
    return ids.stream().distinct().sorted(order).limit(MAX_REFS).toList();
  }

  /** F-RM-5: rank of the kind letter S, E, D, P; anything else last. */
  private static int kindRank(String id) {
    int rank = id.isEmpty() ? -1 : "SEDP".indexOf(id.charAt(0));
    return rank < 0 ? 4 : rank;
  }

  /** The number after the kind letter (S12 -> 12, R3 -> 3); Long.MAX_VALUE if there is none. */
  private static long idNumber(String id) {
    if (id.length() < 2 || id.length() > 19) return Long.MAX_VALUE;
    for (int i = 1; i < id.length(); i++)
      if (id.charAt(i) < '0' || id.charAt(i) > '9') return Long.MAX_VALUE;
    return Long.parseLong(id.substring(1));
  }

  /** The input JSON as an object; malformed or not an object -> IllegalStateException naming prompt and variable only. */
  private JsonNode readObject(String json, String promptId, String variable) {
    JsonNode node;
    try {
      node = mapper.readTree(json);
    } catch (JacksonException e) {
      node = null;
    }
    if (node == null || !node.isObject())
      throw new IllegalStateException(
          "fake-llm: prompt " + promptId + " has a malformed " + variable);
    return node;
  }

  /** JSON key lookup: the elements of an array (absent or not an array -> empty). */
  private static List<JsonNode> items(JsonNode parent, String key) {
    JsonNode array = parent.path(key);
    List<JsonNode> out = new ArrayList<>();
    if (array.isArray()) for (JsonNode element : array) out.add(element);
    return out;
  }

  /** JSON key lookup: a string value (absent -> ""). */
  private static String str(JsonNode node, String key) {
    return node.path(key).asString("");
  }

  private static String required(Map<String, String> variables, String promptId, String name) {
    String v = variables.get(name);
    if (v == null)
      throw new IllegalStateException("fake-llm: prompt " + promptId + " has no variable " + name);
    return v;
  }
}
