package tr.edu.etu.singleton.ecsp.tools.eval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * SC-8 analysis of 18.11.8 (OQ-13 option a): a user rates the explanations understandable iff the median of their three
 * Q1 ratings is >= 4; {@code share = ok / n}; pass iff {@code share >= 0.80}. Ratings are 1..5 with 5 the most positive
 * answer ("Very understandable", "I agree strongly"). Writes {@code eval/out/sc8-report.md}.
 */
final class UserStudy implements Subcommand {

  static final String HEADER =
      "participant,order,explanation,q1,q2,q3,q4,q5,c1_correct,c2_correct,q6,comment";
  static final double THRESHOLD = 0.80;
  private static final double Z95 = 1.959963984540054;
  private static final String REPORT = "eval/out/sc8-report.md";

  /** One row of responses.csv: one participant rating one explanation. */
  record Response(
      String participant,
      String order,
      String explanation,
      int q1,
      int q2,
      int q3,
      int q4,
      int q5,
      boolean c1Correct,
      boolean c2Correct,
      Integer q6,
      String comment) {}

  /** The figures of the report; computed separately from the Markdown so they can be tested. */
  record Result(
      int users,
      int understandable,
      double share,
      double wilsonLow,
      double wilsonHigh,
      double topTwoBox,
      Map<String, int[]> q1ByExplanation,
      double[] medianQ2toQ5,
      double q6Share,
      double c1Accuracy,
      double c2Accuracy,
      List<String> comments) {

    boolean passed() {
      return share >= THRESHOLD;
    }
  }

  @Override
  public String summary() {
    return "SC-8 user-study analysis (18.11.8) -> " + REPORT;
  }

  @Override
  public int run(EvalContext context, Options options) throws IOException {
    String input = options.value("responses", "data/labels/user-study/responses.csv");
    Path path = context.resolve(input);
    if (!Files.isRegularFile(path)) {
      throw new IllegalArgumentException(input + " not found");
    }
    Result result = analyse(parse(Files.readAllLines(path)));
    context.write(REPORT, markdown(result, input));
    System.out.printf(
        Locale.ROOT,
        "SC-8 share %.2f of %d users, Wilson [%.2f, %.2f] -> %s%n",
        result.share(),
        result.users(),
        result.wilsonLow(),
        result.wilsonHigh(),
        result.passed() ? "PASS" : "FAIL");
    return result.passed() ? 0 : 1;
  }

  static List<Response> parse(List<String> lines) {
    if (lines.isEmpty() || !lines.get(0).strip().replace("﻿", "").equals(HEADER)) {
      throw new IllegalArgumentException("responses.csv: header must be " + HEADER);
    }
    List<Response> rows = new ArrayList<>();
    for (int i = 1; i < lines.size(); i++) {
      if (lines.get(i).isBlank()) {
        continue;
      }
      List<String> f = splitCsv(lines.get(i));
      if (f.size() != 12) {
        throw new IllegalArgumentException("responses.csv line " + (i + 1) + ": 12 fields expected");
      }
      int line = i + 1;
      rows.add(
          new Response(
              f.get(0),
              f.get(1),
              f.get(2),
              rating(f.get(3), line),
              rating(f.get(4), line),
              rating(f.get(5), line),
              rating(f.get(6), line),
              rating(f.get(7), line),
              bool(f.get(8), line),
              bool(f.get(9), line),
              f.get(10).isBlank() ? null : rating(f.get(10), line),
              f.get(11)));
    }
    if (rows.isEmpty()) {
      throw new IllegalArgumentException("responses.csv has no responses");
    }
    return rows;
  }

  static Result analyse(List<Response> rows) {
    Map<String, List<Response>> byUser = new TreeMap<>();
    rows.forEach(r -> byUser.computeIfAbsent(r.participant(), k -> new ArrayList<>()).add(r));
    int ok = 0;
    for (List<Response> own : byUser.values()) {
      if (median(own.stream().mapToInt(Response::q1).toArray()) >= 4) {
        ok++;
      }
    }
    int n = byUser.size();
    double share = (double) ok / n;
    double[] wilson = wilson(ok, n);

    Map<String, int[]> q1ByExplanation = new TreeMap<>();
    rows.forEach(r -> q1ByExplanation.computeIfAbsent(r.explanation(), k -> new int[5])[r.q1() - 1]++);
    double topTwoBox = rows.stream().filter(r -> r.q1() >= 4).count() / (double) rows.size();
    double[] medians = {
      median(rows.stream().mapToInt(Response::q2).toArray()),
      median(rows.stream().mapToInt(Response::q3).toArray()),
      median(rows.stream().mapToInt(Response::q4).toArray()),
      median(rows.stream().mapToInt(Response::q5).toArray())
    };

    // Q6 is asked once per participant: the first non-empty answer counts.
    Map<String, Integer> q6 = new LinkedHashMap<>();
    rows.stream().filter(r -> r.q6() != null).forEach(r -> q6.putIfAbsent(r.participant(), r.q6()));
    double q6Share = q6.isEmpty() ? Double.NaN : q6.values().stream().filter(v -> v >= 4).count() / (double) q6.size();

    double c1 = rows.stream().filter(Response::c1Correct).count() / (double) rows.size();
    double c2 = rows.stream().filter(Response::c2Correct).count() / (double) rows.size();
    List<String> comments =
        rows.stream().map(Response::comment).map(String::strip).filter(c -> !c.isEmpty()).distinct().toList();
    return new Result(
        n, ok, share, wilson[0], wilson[1], topTwoBox, q1ByExplanation, medians, q6Share, c1, c2, comments);
  }

  /** Wilson score interval for ok successes out of n at 95 %. */
  static double[] wilson(int ok, int n) {
    double p = (double) ok / n;
    double z2 = Z95 * Z95;
    double centre = (p + z2 / (2.0 * n)) / (1 + z2 / n);
    double half = Z95 * Math.sqrt(p * (1 - p) / n + z2 / (4.0 * n * n)) / (1 + z2 / n);
    return new double[] {Math.max(0, centre - half), Math.min(1, centre + half)};
  }

  static double median(int[] values) {
    int[] sorted = values.clone();
    Arrays.sort(sorted);
    int mid = sorted.length / 2;
    return sorted.length % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2.0;
  }

  static String markdown(Result r, String input) {
    StringBuilder md = new StringBuilder();
    md.append("# SC-8 user study\n\n");
    md.append("Input: `").append(input).append("`\n\n");
    md.append("| Criterion | Measured | Threshold | Result |\n|---|---|---|---|\n");
    md.append(
        String.format(
            Locale.ROOT,
            "| SC-8 | share %.2f of %d users (%d understandable), Wilson 95 %% [%.2f, %.2f] | >= 0.80 | %s |%n%n",
            r.share(),
            r.users(),
            r.understandable(),
            r.wilsonLow(),
            r.wilsonHigh(),
            r.passed() ? "PASS" : "FAIL"));
    md.append("Unit of analysis: per user, median of the three Q1 ratings >= 4 (OQ-13 a).\n\n");
    md.append("## Secondary figures\n\n");
    md.append(String.format(Locale.ROOT, "- Rating-level top-2-box share of Q1 (OQ-13 b): %.2f%n", r.topTwoBox()));
    md.append(
        String.format(
            Locale.ROOT,
            "- Medians Q2 %.1f, Q3 %.1f, Q4 %.1f, Q5 %.1f%n",
            r.medianQ2toQ5()[0],
            r.medianQ2toQ5()[1],
            r.medianQ2toQ5()[2],
            r.medianQ2toQ5()[3]));
    md.append(
        Double.isNaN(r.q6Share())
            ? "- Q6 share >= 4: no answers\n"
            : String.format(Locale.ROOT, "- Q6 share >= 4: %.2f%n", r.q6Share()));
    md.append(
        String.format(
            Locale.ROOT,
            "- Comprehension accuracy: C1 %.2f, C2 %.2f%n%n",
            r.c1Accuracy(),
            r.c2Accuracy()));
    md.append("## Q1 distribution per explanation\n\n| Explanation | 1 | 2 | 3 | 4 | 5 |\n|---|---|---|---|---|---|\n");
    r.q1ByExplanation()
        .forEach(
            (explanation, counts) -> {
              md.append("| ").append(explanation);
              for (int c : counts) {
                md.append(" | ").append(c);
              }
              md.append(" |\n");
            });
    md.append("\n## Free-text answers (Q7)\n\n");
    if (r.comments().isEmpty()) {
      md.append("None.\n");
    } else {
      r.comments().forEach(c -> md.append("- ").append(c.replace("\n", " ")).append('\n'));
      md.append("\nThemes are grouped manually from this list for the report.\n");
    }
    md.append("\n## Threats to validity\n\n");
    md.append("- Participants are computer science students, not recruiters.\n");
    md.append("- The UI and the explanations are in English, which is not the participants' first language.\n");
    md.append("- Classroom setting: participants know the authors (social desirability bias).\n");
    md.append("- Only three synthetic candidates were shown.\n");
    md.append("- Explanations were pre-screened and cached, not produced live.\n");
    return md.toString();
  }

  private static int rating(String raw, int line) {
    try {
      int value = Integer.parseInt(raw.strip());
      if (value >= 1 && value <= 5) {
        return value;
      }
    } catch (NumberFormatException e) {
      // falls through
    }
    throw new IllegalArgumentException("responses.csv line " + line + ": ratings are 1..5");
  }

  private static boolean bool(String raw, int line) {
    return switch (raw.strip().toLowerCase(Locale.ROOT)) {
      case "1", "true", "yes" -> true;
      case "0", "false", "no" -> false;
      default -> throw new IllegalArgumentException("responses.csv line " + line + ": c1/c2 are true/false");
    };
  }

  /** RFC 4180 fields of one line; quoted fields may contain commas and doubled quotes. */
  static List<String> splitCsv(String line) {
    List<String> fields = new ArrayList<>();
    StringBuilder field = new StringBuilder();
    boolean quoted = false;
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (quoted) {
        if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
          field.append('"');
          i++;
        } else if (c == '"') {
          quoted = false;
        } else {
          field.append(c);
        }
      } else if (c == '"') {
        quoted = true;
      } else if (c == ',') {
        fields.add(field.toString());
        field.setLength(0);
      } else {
        field.append(c);
      }
    }
    fields.add(field.toString());
    return fields;
  }
}
