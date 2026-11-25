package tr.edu.etu.singleton.ecsp.application.export;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import tr.edu.etu.singleton.ecsp.explanation.ExplainedVerdict;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationEvidence;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationGap;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationReport;
import tr.edu.etu.singleton.ecsp.explanation.GapSubject;
import tr.edu.etu.singleton.ecsp.explanation.LlmTotals;
import tr.edu.etu.singleton.ecsp.explanation.StageExplanation;
import tr.edu.etu.singleton.ecsp.history.ScreeningRun;
import tr.edu.etu.singleton.ecsp.history.StageRecord;
import tr.edu.etu.singleton.ecsp.posting.RubricParameters;
import tr.edu.etu.singleton.ecsp.posting.StrategyParameters;
import tr.edu.etu.singleton.ecsp.posting.WeightedParameters;
import tr.edu.etu.singleton.ecsp.profile.CriterionContribution;
import tr.edu.etu.singleton.ecsp.profile.Justification;
import tr.edu.etu.singleton.ecsp.profile.RequirementVerdict;
import tr.edu.etu.singleton.ecsp.profile.Score;
import tr.edu.etu.singleton.ecsp.profile.Skill;

/**
 * Markdown for the ranking (FR-02.7) and the explanation (UC-04). Stateless, no constructor arguments (3.5.3 reads
 * `new MarkdownExporter()`, 13.13). Visitor replaced by the sealed switch in StageSummaries (4.29.1); not a pattern participant.
 */
public final class MarkdownExporter {

  private static final DateTimeFormatter INSTANT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
          .withZone(ZoneOffset.UTC);
  private static final String DISCLAIMER =
      "> Decision support only: ECSP ranks anonymized applications by the configured strategy; the"
          + " HR specialist decides. Candidates are identified by application id only.";
  private static final String POSTING_EDITED =
      "> The posting (requirements or strategy) was changed after this run judged the"
          + " requirements.";

  /** Ranking template and rules of 14.10.3. */
  public String ranking(RankingDocument document) {
    Objects.requireNonNull(document);
    List<RankingDocument.Row> rows = document.rows();
    long ranked = rows.stream().filter(r -> r.rank() != null).count();
    StringBuilder b = new StringBuilder(4096);
    line(b, "# Ranking: " + esc(document.postingTitle()));
    line(b, "");
    line(b, "| Field | Value |");
    line(b, "|---|---|");
    line(b, row("Posting", "#" + document.postingId().value()));
    line(
        b, row("Strategy", esc(document.strategyLabel()) + " (`" + document.strategyName() + "`)"));
    line(b, row("Generated", INSTANT.format(document.generatedAt())));
    line(
        b,
        row(
            "Applications",
            rows.size()
                + " total, "
                + ranked
                + " scored, "
                + (rows.size() - ranked)
                + " not scored"));
    line(b, "");
    line(b, DISCLAIMER);
    line(b, "");
    line(b, "## Ranking");
    line(b, "");
    line(b, "| Rank | Application | Score | Scored with | Status |");
    line(b, "|---:|---|---:|---|---|");
    for (RankingDocument.Row r : rows) {
      boolean isRanked = r.rank() != null;
      line(
          b,
          row(
              isRanked ? String.valueOf(r.rank()) : "-",
              r.applicationId().displayId(),
              isRanked ? one(r.profile().score().value()) : "-",
              isRanked
                  ? esc(r.scoredWithLabel()) + (r.strategyOutdated() ? " (outdated)" : "")
                  : "-",
              r.status().name()));
    }
    line(b, "");
    line(b, "## Justifications");
    if (ranked == 0) {
      line(b, "");
      line(b, "No application of this posting has been scored yet.");
    }
    for (RankingDocument.Row r : rows) {
      if (r.rank() == null) continue;
      Score score = r.profile().score();
      line(b, "");
      line(
          b, "### " + r.rank() + ". " + r.applicationId().displayId() + " - " + one(score.value()));
      line(b, "");
      justification(b, r.profile().justification());
      line(b, "");
      line(b, "Score breakdown (" + esc(r.scoredWithLabel()) + "):");
      line(b, "");
      breakdown(b, score);
    }
    return b.toString();
  }

  /** Explanation template and rules of 14.10.4. */
  public String explanation(ExplanationReport report, Instant generatedAt) {
    Objects.requireNonNull(report);
    Objects.requireNonNull(generatedAt);
    StringBuilder b = new StringBuilder(8192);
    line(b, "# Explanation: " + report.displayId());
    line(b, "");
    line(b, "| Field | Value |");
    line(b, "|---|---|");
    line(b, row("Posting", esc(report.postingTitle()) + " (#" + report.postingId().value() + ")"));
    line(b, row("Status", report.status().name()));
    line(b, row("Official run", officialRun(report.officialRun())));
    if (report.score() != null)
      line(
          b,
          row(
              "Score",
              one(report.score().value()) + " by `" + report.score().strategyName() + "`"));
    line(b, row("Generated", INSTANT.format(generatedAt)));
    line(b, "");
    line(b, "## Stages");
    line(b, "");
    line(b, "| # | Stage | Result | What changed | Source | Duration | LLM calls | Cost (USD) |");
    line(b, "|---:|---|---|---|---|---:|---:|---:|");
    for (StageExplanation s : report.stages()) stageRow(b, s);

    ExplanationEvidence evidence = report.evidence();
    if (evidence != null) {
      line(b, "");
      line(b, "## Requirement verdicts");
      line(b, "");
      if (report.postingEditedAfterRun()) {
        line(b, POSTING_EDITED);
        line(b, "");
      }
      line(b, "| Requirement | Kind | Text | Verdict | Strength | Evidence |");
      line(b, "|---|---|---|---|---:|---|");
      for (ExplainedVerdict e : evidence.verdicts()) {
        RequirementVerdict v = e.verdict();
        line(
            b,
            row(
                v.requirementId(),
                e.kind() == null ? "-" : e.kind().name(),
                e.requirementText() == null
                    ? "(removed from the posting)"
                    : esc(e.requirementText()),
                v.verdict().name(),
                two(v.strength()),
                v.evidence() == null ? "-" : esc(v.evidence())));
      }
      line(b, "");
      line(b, "## Skills");
      line(b, "");
      List<Skill> skills = evidence.skills().skills();
      if (skills.isEmpty()) line(b, "- none");
      for (Skill k : skills)
        line(
            b,
            "- "
                + esc(k.name())
                + " ("
                + k.level().name()
                + (k.years() == null ? "" : ", " + one(k.years()) + " years")
                + "): \""
                + esc(k.evidence())
                + "\"");
    }
    if (report.score() != null) {
      line(b, "");
      line(b, "## Score breakdown");
      line(b, "");
      breakdown(b, report.score());
    }
    if (report.justification() != null) {
      line(b, "");
      line(b, "## Justification");
      line(b, "");
      justification(b, report.justification());
    }
    LlmTotals t = report.totals();
    line(b, "");
    line(b, "## LLM usage");
    line(b, "");
    line(
        b,
        t.calls()
            + " calls ("
            + t.cachedCalls()
            + " from cache), "
            + t.inputTokens()
            + " input and "
            + t.outputTokens()
            + " output tokens, "
            + six(t.costUsd())
            + " USD; models: "
            + (t.models().isEmpty() ? "-" : String.join(", ", t.models()))
            + ".");
    if (!report.gaps().isEmpty()) {
      line(b, "");
      line(b, "## Gaps");
      line(b, "");
      for (ExplanationGap g : report.gaps())
        line(
            b,
            "- Stage "
                + g.stage().name()
                + ": "
                + subjectText(g.subject())
                + " missing or unreadable (`"
                + g.errorCode()
                + "`)");
      line(b, "");
      line(b, "> This application is flagged for re-screening.");
    }
    return b.toString();
  }

  /** 14.10.2, the one escaping method (4.29.1): every string the exporter did not write itself, exactly once. */
  private static String esc(String s) {
    if (s == null) return "";
    StringBuilder b = new StringBuilder(s.length() + 16);
    s.codePoints()
        .forEach(
            cp -> {
              switch (cp) {
                case '\r', '\n', '\t', 0x2028, 0x2029 ->
                    b.append(' '); // one line: tables and bullets stay intact
                case '\\', '`', '*', '_', '[', ']', '<', '>', '|', '#', '&', '~' ->
                    b.append('\\').appendCodePoint(cp);
                default -> {
                  if (Character.isISOControl(cp)) b.append(' ');
                  else b.appendCodePoint(cp);
                }
              }
            });
    String line = b.toString().replaceAll(" {2,}", " ").strip();
    if (line.matches("^[-+=].*")) return "\\" + line; // list / setext / thematic break
    return line.replaceFirst("^(\\d+)([.)])", "$1\\\\$2"); // "1." / "1)" ordered-list marker
  }

  /** The configured parameters of 14.10.3: one exhaustive switch over the sealed type. */
  private static String parametersLine(StrategyParameters parameters) {
    return switch (parameters) {
      case WeightedParameters w ->
          "Required "
              + w.requiredWeightPct()
              + " % - Preferred "
              + w.preferredWeightPct()
              + " % - Experience "
              + w.experienceWeightPct()
              + " %";
      case RubricParameters r ->
          "Rubric "
              + r.criteria().stream()
                  .map(c -> "`" + c.key() + "` " + c.weightPct() + " %")
                  .collect(Collectors.joining(", "));
    };
  }

  // ---- shared blocks ----

  private static void justification(StringBuilder b, Justification j) {
    line(b, "**" + esc(j.summary()) + "**");
    line(b, "");
    line(b, esc(j.text()));
    line(b, "");
    line(b, "Strengths:");
    line(b, "");
    bullets(b, j.strengths());
    line(b, "");
    line(b, "Gaps:");
    line(b, "");
    bullets(b, j.gaps());
  }

  private static void breakdown(StringBuilder b, Score score) {
    line(b, "Configured parameters: " + parametersLine(score.parameters()));
    line(b, "");
    if (score.reason() != null) {
      line(b, "Knocked out: " + esc(score.reason()));
      return;
    }
    line(b, "| Criterion | Value | Weight | Points |");
    line(b, "|---|---:|---:|---:|");
    for (CriterionContribution c : score.contributions())
      line(
          b,
          row(
              esc(c.label()),
              two(c.rawValue()),
              Math.round(c.weight() * 100) + " %",
              one(c.points())));
    line(b, row("Total", "", "", one(score.value())));
  }

  private static void stageRow(StringBuilder b, StageExplanation s) {
    StageRecord r = s.record();
    String result =
        r == null ? "Not run" : r.succeeded() ? "Completed" : "Failed: " + r.errorCode();
    line(
        b,
        row(
            String.valueOf(s.number()),
            s.stage().name(),
            result,
            s.summary() == null ? "-" : esc(s.summary()),
            s.inherited() ? "run #" + s.inheritedFromRunNumber() : "this run",
            r == null ? "-" : r.duration().toMillis() + " ms",
            r == null ? "0" : String.valueOf(r.llmCalls().size()),
            r == null ? six(BigDecimal.ZERO) : six(r.costUsd())));
  }

  private static String officialRun(ScreeningRun run /* nullable */) {
    if (run == null) return "-";
    return "Run "
        + run.runNumber()
        + " ("
        + run.kind().name()
        + "), started "
        + INSTANT.format(run.startedAt())
        + ", "
        + (run.finishedAt() == null
            ? "still running"
            : "finished " + INSTANT.format(run.finishedAt()));
  }

  private static String subjectText(GapSubject subject) {
    return switch (subject) {
      case SNAPSHOT_BEFORE -> "snapshot before the stage";
      case RECORD -> "stage record";
      case FINAL_SNAPSHOT -> "final snapshot";
      case PROFILE -> "final profile";
    };
  }

  private static void bullets(StringBuilder b, List<String> items) {
    if (items.isEmpty()) line(b, "- none");
    for (String item : items) line(b, "- " + esc(item));
  }

  /** "| a | b |"; an empty cell is written as a single space, so no cell carries trailing blanks. */
  private static String row(String... cells) {
    StringBuilder r = new StringBuilder("|");
    for (String c : cells) r.append(c.isEmpty() ? " |" : " " + c + " |");
    return r.toString();
  }

  /** One output line; never ends with a blank (14.10.1), even when an escaped value is empty. */
  private static void line(StringBuilder b, String text) {
    b.append(text.stripTrailing()).append('\n');
  }

  private static String one(double v) {
    return String.format(Locale.ROOT, "%.1f", v);
  }

  private static String two(double v) {
    return String.format(Locale.ROOT, "%.2f", v);
  }

  private static String six(BigDecimal v) {
    return String.format(Locale.ROOT, "%.6f", v);
  }
}
