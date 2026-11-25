package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.RequestOptions;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
    assertThat(report.path("gaps")).isEmpty();
    String displayId = report.path("displayId").asString();
    assertOnlyTemplateMarkup(
        "explanation export",
        explanation,
        report,
        List.of(
            "1 Explanation: " + displayId,
            "2 Stages",
            "2 Requirement verdicts",
            "2 Skills",
            "2 Score breakdown",
            "2 Justification",
            "2 LLM usage"));

    String ranking = api.exportRanking(postingId);
    List<String> rankingUntrusted = new ArrayList<>();
    JsonNode justification = report.path("justification");
    rankingUntrusted.add(justification.path("summary").asString());
    rankingUntrusted.add(justification.path("text").asString());
    justification.path("strengths").forEach(n -> rankingUntrusted.add(n.asString()));
    justification.path("gaps").forEach(n -> rankingUntrusted.add(n.asString()));
    assertEscaped("ranking export", ranking, rankingUntrusted);
    assertThat(ranking).contains("# Ranking: " + esc(title));
    assertOnlyTemplateMarkup(
        "ranking export",
        ranking,
        report,
        List.of(
            "1 Ranking: " + title,
            "2 Ranking",
            "2 Justifications",
            "3 1. "
                + displayId
                + " - "
                + String.format(
                    java.util.Locale.ROOT, "%.1f", report.path("score").path("value").asDouble())));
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

  /** Every untrusted string is present in its 14.10.2 form; the strict parse below finds any markup it could start. */
  private static void assertEscaped(String channel, String markdown, List<String> untrusted) {
    for (String s : untrusted) {
      if (s == null || s.isBlank()) continue;
      String escaped = esc(s);
      assertThat(markdown)
          .as("%s contains an untrusted string escaped (14.10.2)", channel)
          .contains(escaped);
      if (!escaped.equals(s.strip()))
        assertThat(markdown.replace(escaped, ""))
            .as("%s has no unescaped occurrence of an untrusted string", channel)
            .doesNotContain(s.strip());
    }
  }

  /**
   * DB-AC-14: no link, image, raw HTML or emphasis at all; exactly the template's headings (level, text, order) and
   * exactly one bold node, the justification summary.
   */
  private static void assertOnlyTemplateMarkup(
      String channel, String markdown, JsonNode report, List<String> headings) {
    String summary =
        report.path("justification").path("summary").asString().replaceAll("\\s+", " ").strip();
    List<String> found = new ArrayList<>();
    List<String> seenHeadings = new ArrayList<>();
    List<String> bold = new ArrayList<>();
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
                bold.add(text(strong));
              }

              @Override
              public void visit(Heading heading) {
                seenHeadings.add(heading.getLevel() + " " + text(heading));
              }
            });
    assertThat(found).as("%s: markup the template did not write", channel).isEmpty();
    assertThat(seenHeadings).as("%s: headings", channel).containsExactlyElementsOf(headings);
    assertThat(bold).as("%s: bold text", channel).containsExactly(summary);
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
        // the export writes the StageSummaries sentence with the registry name, the API the
        // label (DEC-API-13): the sentence is rebuilt from the change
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

  /** DB-AC-15: the raw export without its one table line whose first cell is {@code Generated}. */
  private static String withoutGenerated(String markdown) {
    java.util.regex.Matcher m =
        java.util.regex.Pattern.compile("(?m)^\\| Generated \\|[^\n]*\n").matcher(markdown);
    assertThat(m.find()).as("Generated line").isTrue();
    String rest = markdown.substring(0, m.start()) + markdown.substring(m.end());
    assertThat(m.find()).as("one Generated line").isFalse();
    return rest;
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
