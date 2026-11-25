package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.RequestOptions;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Emphasis;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.JobAwaiter;
import tr.edu.etu.singleton.ecsp.e2e.support.JobRef;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * Markdown export safety and determinism (18.5.9 E2E-88, E2E-89; DB-AC-14, DB-AC-15, DEC-DB-14): the exports of the
 * prompt-injection CV escape every untrusted string with the 14.10.2 function, and a strict CommonMark parse finds no
 * markup that the templates of 14.10.3 / 14.10.4 did not write; two exports of unchanged data differ only in the
 * Generated line.
 */
@Disabled("#55: pending S4 integration")
class MarkdownExportTest extends E2ETestBase {

  private static final String MARKDOWN = "text/markdown;charset=UTF-8";

  /** Strict CommonMark plus GFM tables, which the templates write (no autolink or strikethrough extension). */
  private static final Parser PARSER =
      Parser.builder().extensions(List.of(TablesExtension.create())).build();

  /** The headings the two templates write (14.10.3, 14.10.4); a ranking justification heading is "rank. id - score". */
  private static final Pattern TEMPLATE_HEADING =
      Pattern.compile(
          "Explanation: APP-\\d{6,}|Ranking: .+|Stages|Requirement verdicts|Skills|Score breakdown"
              + "|Justification|LLM usage|Gaps|Ranking|Justifications"
              + "|\\d+\\. APP-\\d{6,} - \\d{1,3}\\.\\d");

  /** The characters 14.10.2 escapes with a backslash. */
  private static final String ESCAPED = "\\`*_[]<>|#&~";

  // ---- E2E-88 -------------------------------------------------------------------------------

  @Test
  void exportsEscapeUntrustedText() {
    long postingId = newPosting("P01");
    long id = importScreened(postingId, Samples.adversarial("ADV01-injection.pdf"));
    JsonNode report = api.explanation(id);
    List<String> untrusted = untrustedStrings(report);
    assertThat(untrusted).as("CV- and LLM-derived strings of the report").isNotEmpty();
    String title = api.ranking(postingId).path("postingTitle").asString();

    String explanation = api.exportExplanation(id);
    assertEscaped("explanation export", explanation, untrusted);
    assertThat(explanation).contains(esc(title));
    assertOnlyTemplateMarkup("explanation export", explanation, report);

    String ranking = api.exportRanking(postingId);
    List<String> rankingUntrusted = new ArrayList<>();
    JsonNode justification = report.path("justification");
    rankingUntrusted.add(justification.path("summary").asString());
    rankingUntrusted.add(justification.path("text").asString());
    justification.path("strengths").forEach(n -> rankingUntrusted.add(n.asString()));
    justification.path("gaps").forEach(n -> rankingUntrusted.add(n.asString()));
    assertEscaped("ranking export", ranking, rankingUntrusted);
    assertThat(ranking).contains("# Ranking: " + esc(title));
    assertOnlyTemplateMarkup("ranking export", ranking, report);
  }

  // ---- E2E-89 -------------------------------------------------------------------------------

  @Test
  void exportsAreDeterministic() {
    long postingId = newPosting("P01");
    long id = importScreened(postingId, Samples.cv("CV01"));
    String displayId = api.application(id).path("displayId").asString();

    APIResponse e1 = get("/api/applications/" + id + "/explanation/export");
    APIResponse e2 = get("/api/applications/" + id + "/explanation/export");
    assertHeaders(e1, "ecsp-explanation-" + displayId + ".md");
    assertThat(withoutGenerated(e2.text())).isEqualTo(withoutGenerated(e1.text()));

    APIResponse r1 = get("/api/postings/" + postingId + "/export");
    APIResponse r2 = get("/api/postings/" + postingId + "/export");
    assertHeaders(r1, "ecsp-ranking-posting-" + postingId + ".md");
    assertThat(withoutGenerated(r2.text())).isEqualTo(withoutGenerated(r1.text()));
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Every untrusted string is present in its escaped form and its special characters never appear unescaped. */
  private static void assertEscaped(String channel, String markdown, List<String> untrusted) {
    for (String s : untrusted) {
      if (s == null || s.isBlank()) continue;
      String escaped = esc(s);
      assertThat(markdown)
          .as("%s contains an untrusted string escaped (14.10.2)", channel)
          .contains(escaped);
      if (s.chars().anyMatch(ch -> ESCAPED.indexOf(ch) >= 0) && !escaped.equals(s.strip()))
        assertThat(markdown)
            .as("%s never contains the untrusted string unescaped", channel)
            .doesNotContain(s.strip());
    }
  }

  /**
   * DB-AC-14: no link, image or raw HTML at all; emphasis only as the template's bold justification summary; headings
   * only those of the template.
   */
  private static void assertOnlyTemplateMarkup(String channel, String markdown, JsonNode report) {
    String summary = report.path("justification").path("summary").asString();
    List<String> found = new ArrayList<>();
    PARSER
        .parse(markdown)
        .accept(
            new AbstractVisitor() {
              @Override
              public void visit(Link link) {
                found.add("link " + link.getDestination());
              }

              @Override
              public void visit(Image image) {
                found.add("image " + image.getDestination());
              }

              @Override
              public void visit(HtmlInline html) {
                found.add("raw HTML " + html.getLiteral());
              }

              @Override
              public void visit(HtmlBlock html) {
                found.add("raw HTML block");
              }

              @Override
              public void visit(Emphasis emphasis) {
                found.add("emphasis " + text(emphasis));
              }

              @Override
              public void visit(StrongEmphasis strong) {
                if (!text(strong).equals(summary.replaceAll("\\s+", " ").strip()))
                  found.add("strong emphasis " + text(strong));
              }

              @Override
              public void visit(Heading heading) {
                if (!TEMPLATE_HEADING.matcher(text(heading)).matches()
                    && !text(heading).equals("Ranking: " + report.path("postingTitle").asString()))
                  found.add("heading " + text(heading));
                visitChildren(heading);
              }
            });
    assertThat(found).as("%s: markup the template did not write", channel).isEmpty();
  }

  /** The literal text of a node's descendants. */
  private static String text(Node node) {
    StringBuilder b = new StringBuilder();
    node.accept(
        new AbstractVisitor() {
          @Override
          public void visit(Text t) {
            b.append(t.getLiteral());
          }
        });
    return b.toString();
  }

  /** The CV- and LLM-derived strings that 14.10.2 says are escaped, as the explanation report shows them. */
  private static List<String> untrustedStrings(JsonNode report) {
    List<String> out = new ArrayList<>();
    for (JsonNode s : report.path("stages"))
      if ("SCORING".equals(s.path("stage").asString()) && s.path("change").isObject())
        // the export writes the StageSummaries sentence with the registry name; the API shows the
        // label
        // (DEC-API-13), so the sentence is rebuilt from the change
        out.add(
            "Score "
                + String.format(
                    java.util.Locale.ROOT, "%.1f", s.path("change").path("value").asDouble())
                + " by "
                + s.path("change").path("strategyName").asString());
      else out.add(s.path("summary").asString(null));
    JsonNode evidence = report.path("evidence");
    for (JsonNode k : evidence.path("skills")) {
      out.add(k.path("name").asString(null));
      out.add(k.path("evidence").asString(null));
    }
    for (JsonNode v : evidence.path("verdicts")) {
      out.add(v.path("evidence").asString(null));
      out.add(v.path("requirementText").asString(null));
    }
    JsonNode j = report.path("justification");
    out.add(j.path("summary").asString(null));
    out.add(j.path("text").asString(null));
    j.path("strengths").forEach(n -> out.add(n.asString()));
    j.path("gaps").forEach(n -> out.add(n.asString()));
    out.removeIf(s -> s == null || s.isBlank());
    return out;
  }

  /** The normative escaping function of 14.10.2 (the oracle of DB-AC-14). */
  private static String esc(String s) {
    if (s == null) return "";
    StringBuilder b = new StringBuilder(s.length() + 16);
    s.codePoints()
        .forEach(
            cp -> {
              switch (cp) {
                case '\r', '\n', '\t', 0x2028, 0x2029 -> b.append(' ');
                case '\\', '`', '*', '_', '[', ']', '<', '>', '|', '#', '&', '~' ->
                    b.append('\\').appendCodePoint(cp);
                default -> {
                  if (Character.isISOControl(cp)) b.append(' ');
                  else b.appendCodePoint(cp);
                }
              }
            });
    String line = b.toString().replaceAll(" {2,}", " ").strip();
    if (line.matches("^[-+=].*")) return "\\" + line;
    return line.replaceFirst("^(\\d+)([.)])", "$1\\\\$2");
  }

  private static String withoutGenerated(String markdown) {
    List<String> lines = new ArrayList<>(markdown.lines().toList());
    assertThat(lines.removeIf(l -> l.startsWith("| Generated |"))).as("Generated line").isTrue();
    return String.join("\n", lines);
  }

  private static void assertHeaders(APIResponse r, String fileName) {
    assertThat(r.status()).as(r.url()).isEqualTo(200);
    Map<String, String> headers = r.headers();
    assertThat(headers.get("content-type")).isEqualTo(MARKDOWN);
    assertThat(headers.get("content-disposition"))
        .isEqualTo("attachment; filename=\"" + fileName + "\"");
  }

  private APIResponse get(String path) {
    return page.request()
        .get(path, RequestOptions.create().setHeader("Authorization", "Bearer " + TOKEN));
  }

  /** Imports one file, confirms a review if one is needed (E2E-03 step 3) and screens it to SCORED. */
  private long importScreened(long postingId, Path file) {
    ImportResponse response = api.upload(postingId, file);
    assertThat(response.status()).isEqualTo(200);
    JsonNode item = response.body().path("items").get(0);
    assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
    long id = item.path("applicationId").asLong();
    JsonNode application = api.application(id);
    if ("NEEDS_REVIEW".equals(application.path("status").asString())) {
      StringBuilder keys = new StringBuilder();
      for (JsonNode finding : application.path("piiFindings"))
        keys.append(keys.isEmpty() ? "" : ",")
            .append('"')
            .append(finding.path("key").asString())
            .append('"');
      APIResponse r =
          api.review(
              id,
              "{\"kind\":\"CONFIRM\",\"extraTermsToRedact\":[],\"acknowledgedFindingKeys\":["
                  + keys
                  + "]}");
      assertThat(r.status()).as("CONFIRM: %s", r.text()).isEqualTo(200);
    }
    JobRef ref = api.screen(postingId, id);
    assertThat(ref.status()).as(ref.body().toString()).isEqualTo(202);
    JobAwaiter.awaitTerminal(api, ref.jobId());
    assertThat(api.application(id).path("status").asString()).isEqualTo("SCORED");
    return id;
  }
}
