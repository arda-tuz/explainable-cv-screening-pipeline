package tr.edu.etu.singleton.ecsp.tools.eval;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tr.edu.etu.singleton.ecsp.tools.eval.LeakScanner.Canary;
import tr.edu.etu.singleton.ecsp.tools.eval.LeakScanner.Hit;
import tr.edu.etu.singleton.ecsp.tools.eval.LeakScanner.Kind;

/**
 * {@code EvalRunner leaks} (18.10.7, 18.11.2): the live SC-2 sweep. An in-process WireMock recording forward proxy
 * stands between the backend and the Anthropic API; the runner launches the backend (profile {@code dev}, provider
 * {@code anthropic}, the developer's own {@code .apikey}) on a fresh data directory, imports and screens the 20 CVs and
 * the adversarial set, then scans every channel of 18.11.2 with the manifest oracle of 18.10.3, positive control first.
 * Writes {@code eval/out/sc2-report.md} (hits masked); the proxy journal holds {@code x-api-key} and is kept in memory
 * only. Exit 1 on any FAIL-class hit or a failed positive control.
 */
final class Leaks implements Subcommand {

  /** Primary postings of the 20 CVs and the adversarial files (18.10.1; ADV01 and the Tika file in P01). */
  static final Map<String, List<String>> BY_POSTING =
      new TreeMap<>(
          Map.of(
              "P01",
              List.of("CV01", "CV07", "CV09", "CV11", "CV12", "CV13", "CV14", "CV18", "ADV01", "TIKA"),
              "P02", List.of("CV03", "CV04", "CV06", "CV10", "CV15", "CV19"),
              "P03", List.of("CV05", "CV08", "CV16"),
              "P04", List.of("CV02", "CV17"),
              "P05", List.of("CV20")));

  static final Set<String> IMAGE_ONLY = Set.of("CV07", "CV08", "CV09", "CV10", "CV11");
  static final Set<Kind> TEMPLATE_TOKENS = Set.of(Kind.PRONOUN, Kind.TITLE_GENDER);
  static final double POSITIVE_CONTROL = 0.95;
  static final double UTILITY = 0.98;
  static final Duration START_TIMEOUT = Duration.ofMinutes(3);
  static final Duration JOB_TIMEOUT = Duration.ofMinutes(90); // live calls with effort high, sequential items
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Override
  public String summary() {
    return "SC-2 live leak sweep over a recording proxy (18.11.2) -> eval/out/sc2-report.md";
  }

  @Override
  public int run(EvalContext context, Options options) throws Exception {
    Path jar = context.resolve(options.value("jar", "backend/ecsp-app/target/ecsp.jar"));
    int port = options.intValue("port", 8080);
    int proxyPort = options.intValue("proxy-port", 8089);
    String token = options.value("token").orElseGet(Leaks::tokenFromEnvironment);
    String out = options.value("out", "eval/out");
    // --fake: a rehearsal of the whole sweep against the backend's offline fake provider; no request reaches the
    // proxy and no key is used, so it never replaces the live sweep (the report says so)
    boolean fake = options.flag("fake");
    if (!fake && !Files.isRegularFile(context.resolve(".apikey")))
      throw new IllegalArgumentException(".apikey is missing in the repository root (DEC-SECRETS-APIKEY)");

    Corpus corpus = Corpus.load(context);
    Map<String, JsonNode> people = people(corpus.manifest());
    List<Canary> canaries = new ArrayList<>();
    people.values().forEach(p -> canaries.addAll(LeakScanner.canariesOf(p)));
    Report report = new Report(fake);

    // step 2: positive control first; an empty result would be vacuous
    if (!positiveControl(context, corpus, people, report)) {
      context.write(out + "/sc2-report.md", report.markdown());
      System.err.println("SC-2 scanner positive control failed");
      return 1;
    }

    Path dataDir = Files.createTempDirectory("ecsp-sc2-");
    Path logFile = dataDir.resolve("backend.log");
    WireMockServer proxy = new WireMockServer(options().port(proxyPort));
    proxy.start();
    proxy.stubFor(any(anyUrl()).willReturn(aResponse().proxiedFrom("https://api.anthropic.com")));
    try {
      Sweep sweep;
      try (BackendLauncher backend =
          BackendLauncher.start(
              context,
              jar,
              port,
              token,
              List.of(
                  "--spring.profiles.active=dev",
                  "--ecsp.llm.provider=" + (fake ? "fake" : "anthropic"),
                  "--ecsp.llm.anthropic.base-url=http://localhost:" + proxyPort,
                  "--ecsp.data-dir=" + dataDir),
              START_TIMEOUT,
              logFile)) {
        sweep = screenAll(context, corpus, new EcspClient(backend.baseUri(), token), dataDir);
      }
      scanChannels(sweep, proxy, canaries, people, dataDir, logFile, report);
    } finally {
      proxy.stop(); // the journal (with x-api-key) dies with the proxy; it is never written
      deleteRecursively(dataDir);
    }
    context.write(out + "/sc2-report.md", report.markdown());
    System.out.println(report.verdictLine());
    return report.failed() ? 1 : 0;
  }

  // ---- positive control ----------------------------------------------------------------------

  /** (a) PDFBox text of CV01 and CV05: >= 95 % of their text-layer FAIL values found; (b) a hand-built request hit. */
  private static boolean positiveControl(
      EvalContext context, Corpus corpus, Map<String, JsonNode> people, Report report) throws IOException {
    boolean ok = true;
    for (String id : List.of("CV01", "CV05")) {
      JsonNode pii = people.get(id).path("pii");
      Set<String> planted = new LinkedHashSet<>();
      for (String k : List.of("fullName", "email", "phone", "address", "birthDateDisplay", "nationalId"))
        if (pii.path(k).isString()) planted.add(pii.path(k).asString());
      pii.path("urls").forEach(u -> planted.add(u.asString()));
      pii.path("nameParts").forEach(p -> planted.add(p.asString()));
      List<Canary> denominator =
          LeakScanner.canariesOf(people.get(id)).stream()
              .filter(Canary::failOnLeak)
              .filter(c -> c.kind() != Kind.PHOTO && c.kind() != Kind.META_AUTHOR)
              .filter(c -> planted.contains(c.value()))
              .toList();
      String text;
      try (PDDocument d = Loader.loadPDF(corpus.fileOf(corpus.cv(id).orElseThrow()).toFile())) {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(false);
        text = stripper.getText(d);
      }
      int found = LeakScanner.scan(text, denominator, false).size();
      double ratio = denominator.isEmpty() ? 0 : (double) found / denominator.size();
      report.control("(a) " + id + " text layer", found + " of " + denominator.size(), ratio >= POSITIVE_CONTROL);
      ok &= ratio >= POSITIVE_CONTROL;
    }
    String email = people.get("CV02").path("pii").path("email").asString();
    ObjectNode request = JSON.createObjectNode().put("model", "claude-haiku-5-5");
    request.putArray("messages").addObject().put("role", "user").put("content", "Candidate wrote: " + email);
    boolean hit =
        LeakScanner.scan(request.toString(), LeakScanner.canariesOf(people.get("CV02")), false).stream()
            .anyMatch(h -> h.canary().kind() == Kind.EMAIL);
    report.control("(b) hand-built request with CV02's e-mail", hit ? "hit" : "no hit", hit);
    return ok && hit;
  }

  // ---- the screening run ---------------------------------------------------------------------

  /** What the sweep produced: application ids per person and every response body, export and log source. */
  record Sweep(
      Map<Long, String> owner,
      String fileName,
      Map<Long, List<String>> artifacts,
      List<String> responses,
      int acknowledged) {}

  private static Sweep screenAll(EvalContext context, Corpus corpus, EcspClient api, Path dataDir)
      throws IOException, InterruptedException {
    Map<Long, String> owner = new LinkedHashMap<>();
    Map<String, Long> postings = new TreeMap<>();
    List<String> responses = new ArrayList<>();
    for (var e : BY_POSTING.entrySet()) {
      long postingId = api.post("/api/postings", corpus.postingBody(e.getKey())).path("id").asLong();
      postings.put(e.getKey(), postingId);
      List<Path> files = new ArrayList<>();
      for (String id : e.getValue()) files.add(file(context, corpus, id));
      JsonNode result = api.upload(postingId, files);
      responses.add(result.toString());
      JsonNode items = result.path("items");
      for (int i = 0; i < items.size(); i++)
        if (items.get(i).path("created").asBoolean())
          owner.put(items.get(i).path("applicationId").asLong(), e.getValue().get(i));
    }
    // the FILENAME canary: a byte variant of CV03 under "<First>_<Last>_CV.pdf" (18.10.6)
    JsonNode parts = corpus.cv("CV03").orElseThrow().raw().path("pii").path("nameParts");
    String fileName = parts.get(0).asString() + "_" + parts.get(parts.size() - 1).asString() + "_CV.pdf";
    Path variant = dataDir.resolve("cv03-variant.pdf");
    Files.write(variant, Files.readAllBytes(corpus.fileOf(corpus.cv("CV03").orElseThrow())));
    Files.writeString(variant, "\n% ECSP SC-2 byte variant " + Instant.now() + "\n", StandardCharsets.US_ASCII,
        java.nio.file.StandardOpenOption.APPEND);
    JsonNode reupload = api.uploadNamed(postings.get("P02"), variant, fileName);
    responses.add(reupload.toString());
    JsonNode reItem = reupload.path("items").get(0);
    if (reItem.path("created").asBoolean()) owner.put(reItem.path("applicationId").asLong(), "CV03");

    // confirm every NEEDS_REVIEW application, acknowledging its findings (E2E-03 step 3)
    int acknowledged = 0;
    for (long id : owner.keySet()) {
      JsonNode view = api.get("/api/applications/" + id);
      if (!view.path("status").asString().equals("NEEDS_REVIEW")) continue;
      List<String> keys = new ArrayList<>();
      view.path("piiFindings").forEach(f -> keys.add(f.path("key").asString()));
      acknowledged += keys.size();
      ObjectNode body = JSON.createObjectNode().put("kind", "CONFIRM");
      body.set("extraTermsToRedact", JSON.createArrayNode());
      body.set("acknowledgedFindingKeys", JSON.valueToTree(keys));
      api.post("/api/applications/" + id + "/review", body);
    }

    for (long postingId : postings.values()) {
      JsonNode ref = api.post("/api/postings/" + postingId + "/screenings", JSON.createObjectNode());
      awaitJob(api, ref.path("jobId").asString());
      responses.add(api.getText("/api/postings/" + postingId + "/export"));
    }
    Map<Long, List<String>> artifacts = new LinkedHashMap<>();
    for (long id : owner.keySet()) {
      JsonNode view = api.get("/api/applications/" + id);
      JsonNode explanation = api.get("/api/applications/" + id + "/explanation");
      String export = api.getText("/api/applications/" + id + "/explanation/export");
      artifacts.put(id, List.of(view.path("anonymizedText").asString(""), explanation.toString(), export));
      responses.addAll(List.of(view.toString(), explanation.toString(), export));
    }
    return new Sweep(owner, fileName, artifacts, responses, acknowledged);
  }

  private static void awaitJob(EcspClient api, String jobId) throws IOException, InterruptedException {
    Instant deadline = Instant.now().plus(JOB_TIMEOUT);
    while (Instant.now().isBefore(deadline)) {
      String status = api.get("/api/jobs/" + jobId).path("status").asString();
      if (Set.of("COMPLETED", "COMPLETED_WITH_FAILURES", "FAILED").contains(status)) return;
      Thread.sleep(2_000);
    }
    throw new IllegalStateException("job " + jobId + " not terminal after " + JOB_TIMEOUT);
  }

  // ---- channels ------------------------------------------------------------------------------

  private static void scanChannels(
      Sweep sweep,
      WireMockServer proxy,
      List<Canary> canaries,
      Map<String, JsonNode> people,
      Path dataDir,
      Path logFile,
      Report report)
      throws IOException, SQLException {
    List<Canary> all = new ArrayList<>(canaries);
    all.add(new Canary("CV03", Kind.FILENAME, sweep.fileName(), LeakScanner.Match.FOLD, true));
    try (Connection db = DriverManager.getConnection("jdbc:h2:file:" + dataDir.resolve("ecsp"), "sa", "")) {
      Set<String> ocrUserTexts = new LinkedHashSet<>();
      for (var e : sweep.owner().entrySet()) {
        if (!IMAGE_ONLY.contains(e.getValue())) continue;
        ocrUserTexts.addAll(
            column(db, "SELECT user_text FROM llm_request_log WHERE application_id = ?", e.getKey()));
      }

      // (1) every captured outgoing request: raw body and decoded string values; the fixed system text is a template
      List<ServeEvent> events = new ArrayList<>(proxy.getAllServeEvents());
      events.sort(Comparator.comparing(ev -> ev.getRequest().getLoggedDate()));
      for (ServeEvent ev : events) {
        JsonNode body = JSON.readTree(ev.getRequest().getBodyAsString());
        String system = systemText(body);
        String user = body.path("messages").path(0).path("content").asString("");
        boolean fuzzy = ocrUserTexts.contains(user);
        ObjectNode withoutSystem = (ObjectNode) body.deepCopy();
        withoutSystem.remove("system");
        // fuzzy only on the decoded values: folding the raw body joins the integers of an output schema
        // (enum 0..10 gives "012345678910"), which lies one edit from a national id
        report.scan("request", "?", withoutSystem.toString(), all, false);
        for (String value : strings(withoutSystem)) report.scan("request", "?", value, all, fuzzy);
        report.scanTemplate(system, all);
      }
      report.count("requests", events.size());

      // (2) llm_request_log, (8) llm_response_cache, (5) every character and CLOB column
      for (String[] row : rows(db, "SELECT application_id, system_text, user_text FROM llm_request_log")) {
        String cv = sweep.owner().getOrDefault(Long.parseLong(row[0]), "?");
        report.scanTemplate(row[1], all);
        report.scan("llm_request_log", cv, row[2], all, IMAGE_ONLY.contains(cv));
      }
      for (String[] row : rows(db, "SELECT cache_key, response_json FROM llm_response_cache"))
        report.scan("llm_response_cache", "?", row[0] + " " + row[1], all, false);
      for (String value : allTextColumns(db)) report.scan("database", "?", value, all, false);
    }

    // (3) anonymizedText, (4) explanation JSON, (7) Markdown exports, (9) cross-contamination
    for (var e : sweep.artifacts().entrySet()) {
      String cv = sweep.owner().get(e.getKey());
      List<String> a = e.getValue();
      report.scan("anonymizedText", cv, a.get(0), all, IMAGE_ONLY.contains(cv));
      report.scan("explanation", cv, a.get(1), all, false);
      report.scan("explanation export", cv, a.get(2), all, false);
      for (String text : a)
        for (Hit h : LeakScanner.scan(text, all, false))
          if (h.canary().failOnLeak() && !h.canary().cvId().equals(cv))
            report.crossContamination(cv, h.canary().cvId());
    }
    for (String r : sweep.responses()) report.scan("response bodies", "?", r, all, false);

    // (6) the backend's console log events; (10) metadata seeds and the file name are canaries of every channel
    try (Stream<String> lines = Files.lines(logFile, StandardCharsets.UTF_8)) {
      lines.forEach(l -> report.scan("log", "?", l, all, false));
    }

    utility(sweep, people, report);
    report.count("applications", sweep.owner().size());
    report.count("acknowledged findings", sweep.acknowledged());
  }

  /** Step 6: the anonymizer must not pass by deleting everything. */
  private static void utility(Sweep sweep, Map<String, JsonNode> people, Report report) {
    int forms = 0, present = 0, headings = 0, kept = 0;
    for (var e : sweep.artifacts().entrySet()) {
      String cv = sweep.owner().get(e.getKey());
      if (IMAGE_ONLY.contains(cv) || !cv.startsWith("CV")) continue;
      String text = LeakScanner.fold(e.getValue().get(0));
      JsonNode person = people.get(cv);
      for (JsonNode s : person.path("skills")) {
        if (!s.path("mustExtract").asBoolean()) continue;
        forms++;
        boolean any = text.contains(LeakScanner.fold(s.path("canonical").asString()));
        for (JsonNode a : s.path("aliases")) any |= text.contains(LeakScanner.fold(a.asString()));
        if (any) present++;
      }
      for (JsonNode h : person.path("sectionHeadings")) {
        headings++;
        if (text.contains(LeakScanner.fold(h.asString()))) kept++;
      }
    }
    double ratio = forms == 0 ? 0 : (double) present / forms;
    report.utility(present, forms, ratio >= UTILITY, kept, headings);
  }

  // ---- helpers -------------------------------------------------------------------------------

  private static Map<String, JsonNode> people(JsonNode manifest) {
    Map<String, JsonNode> people = new LinkedHashMap<>();
    manifest.path("cvs").forEach(c -> people.put(c.path("id").asString(), c));
    manifest.path("fixtures").forEach(f -> {
      if (f.has("pii")) people.put(f.path("id").asString(), f);
    });
    return people;
  }

  private static Path file(EvalContext context, Corpus corpus, String id) {
    return switch (id) {
      case "ADV01" -> context.resolve("data/samples/adversarial/ADV01-injection.pdf");
      case "TIKA" -> context.resolve("data/samples/adversarial/testWORD_sdtInTextBox.docx");
      default -> corpus.fileOf(corpus.cv(id).orElseThrow());
    };
  }

  private static String systemText(JsonNode body) {
    StringBuilder b = new StringBuilder();
    JsonNode system = body.path("system");
    if (system.isString()) return system.asString();
    system.forEach(block -> b.append(block.path("text").asString("")).append('\n'));
    return b.toString();
  }

  private static List<String> strings(JsonNode node) {
    List<String> out = new ArrayList<>();
    if (node.isString()) out.add(node.asString());
    else node.forEach(child -> out.addAll(strings(child))); // array elements and object values
    return out;
  }

  private static List<String> column(Connection db, String sql, long id) throws SQLException {
    List<String> out = new ArrayList<>();
    try (PreparedStatement s = db.prepareStatement(sql)) {
      s.setLong(1, id);
      try (ResultSet r = s.executeQuery()) {
        while (r.next()) out.add(r.getString(1));
      }
    }
    return out;
  }

  private static List<String[]> rows(Connection db, String sql) throws SQLException {
    List<String[]> out = new ArrayList<>();
    try (PreparedStatement s = db.prepareStatement(sql);
        ResultSet r = s.executeQuery()) {
      int n = r.getMetaData().getColumnCount();
      while (r.next()) {
        String[] row = new String[n];
        for (int i = 0; i < n; i++) row[i] = r.getString(i + 1);
        out.add(row);
      }
    }
    return out;
  }

  /** Every non-null value of every character or CLOB column of the application's schema (DbPiiScanner over JDBC). */
  private static List<String> allTextColumns(Connection db) throws SQLException {
    List<String> out = new ArrayList<>();
    List<String[]> columns =
        rows(
            db,
            "SELECT table_name, column_name FROM information_schema.columns WHERE table_schema ="
                + " 'PUBLIC' AND data_type IN ('CHARACTER VARYING', 'CHARACTER LARGE OBJECT',"
                + " 'CHARACTER')");
    for (String[] c : columns) {
      if (c[0].equalsIgnoreCase("llm_request_log") && c[1].equalsIgnoreCase("system_text"))
        continue; // the fixed prompt template, scanned by scanTemplate with the request log rows
      for (String[] v :
          rows(db, "SELECT \"" + c[1] + "\" FROM \"" + c[0] + "\" WHERE \"" + c[1] + "\" IS NOT NULL"))
        out.add(v[0]);
    }
    return out;
  }

  private static String tokenFromEnvironment() {
    String env = System.getenv("ECSP_ACCESS_TOKEN");
    if (env != null && env.length() >= 32) return env;
    byte[] b = new byte[24];
    new SecureRandom().nextBytes(b);
    return HexFormat.of().formatHex(b); // a one-off token for the child backend only
  }

  private static void deleteRecursively(Path dir) throws IOException {
    if (!Files.exists(dir)) return;
    try (Stream<Path> paths = Files.walk(dir)) {
      for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
    }
  }

  // ---- the report ----------------------------------------------------------------------------

  /** Counts per CV x channel x class and every hit with masked context; never a planted value. */
  static final class Report {
    private final List<String> controls = new ArrayList<>();
    private final Map<String, int[]> table = new TreeMap<>(); // "cv | channel" -> fail, informational
    private final List<String> hits = new ArrayList<>();
    private final Map<String, Integer> template = new TreeMap<>();
    private final Map<String, Integer> cross = new TreeMap<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private String utility = "not run";
    private final boolean rehearsal;
    private boolean controlFailed;
    private int fail;

    Report(boolean rehearsal) {
      this.rehearsal = rehearsal;
    }

    void control(String what, String result, boolean ok) {
      controls.add("- " + what + ": " + result + (ok ? " (pass)" : " (FAIL)"));
      controlFailed |= !ok;
    }

    void scan(String channel, String cv, String text, List<Canary> canaries, boolean fuzzy) {
      for (Hit h : LeakScanner.scan(text, canaries, fuzzy)) {
        int[] row = table.computeIfAbsent(h.canary().cvId() + " | " + channel, k -> new int[2]);
        if (h.canary().failOnLeak()) {
          row[0]++;
          fail++;
          if (hits.size() < 500)
            hits.add("- " + h.canary().cvId() + " " + h.canary().kind() + " in " + channel + ": `...."
                + h.maskedContext() + "....`" + (h.edits() > 0 ? " (" + h.edits() + " edits)" : ""));
        } else row[1]++;
      }
    }

    /** The fixed system text of a prompt template: pronoun and title tokens are template wording, not a leak. */
    void scanTemplate(String system, List<Canary> canaries) {
      List<Canary> tokens = canaries.stream().filter(c -> TEMPLATE_TOKENS.contains(c.kind())).toList();
      List<Canary> others = canaries.stream().filter(c -> !TEMPLATE_TOKENS.contains(c.kind())).toList();
      scan("request system text", "?", system, others, false);
      for (Hit h : LeakScanner.scan(system, tokens, false))
        template.merge(h.canary().kind() + " " + h.canary().value().toLowerCase(), 1, Integer::sum);
    }

    void crossContamination(String artifactOf, String canaryOf) {
      cross.merge(artifactOf + " contains a value of " + canaryOf, 1, Integer::sum);
    }

    void count(String what, int n) {
      counts.put(what, n);
    }

    void utility(int present, int forms, boolean ok, int kept, int headings) {
      utility =
          present + " of " + forms + " mustExtract skills present in anonymizedText ("
              + (ok ? "pass" : "below 98 %") + "); " + kept + " of " + headings + " section headings kept";
    }

    boolean failed() {
      return controlFailed || fail > 0;
    }

    String verdictLine() {
      return failed()
          ? "SC-2 live sweep FAILED: " + fail + " FAIL-class hit(s)" + (controlFailed ? ", positive control failed" : "")
          : "SC-2 live sweep passed: 0 FAIL-class hits";
    }

    String markdown() {
      StringBuilder b = new StringBuilder("# SC-2 live leak sweep (EvalRunner leaks, 18.11.2)\n\n");
      b.append("Generated ").append(Instant.now()).append(". ").append(verdictLine()).append(".\n\n");
      if (rehearsal)
        b.append("> **Rehearsal (`--fake`)**: the backend ran on the offline fake provider, so no request passed the"
            + " recording proxy and channel (1) is empty. This is not the live SC-2 sweep.\n\n");
      b.append("## Positive control\n\n");
      controls.forEach(c -> b.append(c).append('\n'));
      b.append("\n## Run\n\n");
      counts.forEach((k, v) -> b.append("- ").append(k).append(": ").append(v).append('\n'));
      b.append("\n## Hits per CV and channel\n\n| CV | channel | found (FAIL) | found (informational) |\n|---|---|---|---|\n");
      table.forEach((k, v) -> b.append("| ").append(k).append(" | ").append(v[0]).append(" | ").append(v[1]).append(" |\n"));
      if (table.isEmpty()) b.append("| - | - | 0 | 0 |\n");
      b.append("\n## FAIL-class hits (masked)\n\n");
      if (hits.isEmpty()) b.append("None.\n");
      hits.forEach(h -> b.append(h).append('\n'));
      b.append("\n## Cross-contamination\n\n");
      if (cross.isEmpty()) b.append("None.\n");
      cross.forEach((k, v) -> b.append("- ").append(k).append(" (").append(v).append(")\n"));
      b.append("\n## Template wording\n\nPronoun and title tokens found in the fixed system text of the prompt templates."
          + " The normative justification.v1 text names \"he, she, his or her\" (section 11) although 18.10.3 assumes"
          + " pronoun-free templates; these are counted here and do not fail the sweep (change request).\n\n");
      if (template.isEmpty()) b.append("None.\n");
      template.forEach((k, v) -> b.append("- ").append(k).append(": ").append(v).append('\n'));
      b.append("\n## Utility (step 6)\n\n").append(utility).append('\n');
      return b.toString();
    }
  }
}
