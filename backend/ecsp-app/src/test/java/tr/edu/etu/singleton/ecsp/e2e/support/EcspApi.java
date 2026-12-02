package tr.edu.etu.singleton.ecsp.e2e.support;

import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Typed REST helper over a Playwright {@link APIRequestContext} whose bearer header is preset (18.2.4). {@link
 * #upload} never sends an original file name: parts are named {@code file-<n>.<ext>} (SUP-2, FE-AC-04). Not pattern
 * code.
 */
public final class EcspApi {
  /**
   * An import extracts and anonymizes every file in the request, so a batch with image-only PDFs
   * (OCR) takes longer than the 30 s request default (EB-4, change request #220).
   */
  private static final double IMPORT_TIMEOUT_MS = 180_000;

  private final APIRequestContext request;

  public EcspApi(APIRequestContext request) {
    this.request = Objects.requireNonNull(request);
  }

  /** {@code POST /api/postings}; returns the new posting id (fails on any other status than 2xx). */
  public long createPosting(PostingRequest posting) {
    ObjectNode body = FakeClaudeTransformer.MAPPER.createObjectNode();
    body.put("title", posting.title());
    body.put("description", posting.description());
    body.put("minYearsExperience", posting.minYearsExperience());
    ArrayNode reqs = body.putArray("requirements");
    for (PostingRequest.Requirement r : posting.requirements()) {
      ObjectNode o = reqs.addObject();
      if (r.id() == null) o.putNull("id");
      else o.put("id", r.id());
      o.put("text", r.text());
      o.put("kind", r.kind());
    }
    APIResponse r = request.post("/api/postings", json(body.toString()));
    return ok(r).path("id").asLong();
  }

  /** One multipart request with every file; parts named {@code file-1.pdf}, {@code file-2.docx}, ... */
  public ImportResponse upload(long postingId, Path... files) {
    FormData form = FormData.create();
    for (int i = 0; i < files.length; i++)
      form.append("files", payload(files[i], "file-" + (i + 1) + extension(files[i])));
    return importResult(postingId, form);
  }

  /** One part whose {@code filename} is {@code fileName} (the FILENAME canary case, 18.11.2). */
  public ImportResponse uploadWithFileName(long postingId, Path file, String fileName) {
    return importResult(postingId, FormData.create().append("files", payload(file, fileName)));
  }

  /** Each part keeps its own file name (SEC-AC-06 one-batch variant only). */
  public ImportResponse uploadKeepingFileNames(long postingId, Path... files) {
    FormData form = FormData.create();
    for (Path f : files) form.append("files", payload(f, f.getFileName().toString()));
    return importResult(postingId, form);
  }

  /** {@code POST /api/postings/{id}/screenings}; no ids = every pending application. */
  public JobRef screen(long postingId, Long... applicationIds) {
    ObjectNode body = FakeClaudeTransformer.MAPPER.createObjectNode();
    if (applicationIds.length > 0) {
      ArrayNode ids = body.putArray("applicationIds");
      for (Long id : applicationIds) ids.add(id);
    }
    return jobRef(
        request.post("/api/postings/" + postingId + "/screenings", json(body.toString())));
  }

  public JsonNode job(String jobId) {
    return ok(request.get("/api/jobs/" + jobId));
  }

  public JsonNode application(long id) {
    return ok(request.get("/api/applications/" + id));
  }

  public JsonNode explanation(long id) {
    return ok(request.get("/api/applications/" + id + "/explanation"));
  }

  public JsonNode ranking(long postingId) {
    return ok(request.get("/api/postings/" + postingId + "/ranking"));
  }

  public APIResponse putStrategy(long postingId, String json) {
    return request.put("/api/postings/" + postingId + "/strategy", json(json));
  }

  public JobRef rescore(long postingId) {
    return jobRef(request.post("/api/postings/" + postingId + "/rescorings"));
  }

  public APIResponse whatIf(long id, String json) {
    return request.post("/api/applications/" + id + "/what-if", json(json));
  }

  public APIResponse review(long id, String json) {
    return request.post("/api/applications/" + id + "/review", json(json));
  }

  public String exportRanking(long postingId) {
    return okText(request.get("/api/postings/" + postingId + "/export"));
  }

  public String exportExplanation(long id) {
    return okText(request.get("/api/applications/" + id + "/explanation/export"));
  }

  public JsonNode systemInfo() {
    return ok(request.get("/api/system/info"));
  }

  public void dispose() {
    request.dispose();
  }

  // ---- helpers -------------------------------------------------------------------------------

  private ImportResponse importResult(long postingId, FormData form) {
    APIResponse r =
        request.post(
            "/api/postings/" + postingId + "/applications",
            RequestOptions.create().setMultipart(form).setTimeout(IMPORT_TIMEOUT_MS));
    return new ImportResponse(r.status(), parse(r));
  }

  private static JobRef jobRef(APIResponse r) {
    JsonNode body = parse(r);
    String jobId = body.path("jobId").isString() ? body.path("jobId").asString() : null;
    return new JobRef(r.status(), jobId, body);
  }

  private static RequestOptions json(String body) {
    return RequestOptions.create().setHeader("Content-Type", "application/json").setData(body);
  }

  private static JsonNode ok(APIResponse r) {
    if (r.status() / 100 != 2)
      throw new AssertionError(r.url() + " answered " + r.status() + ": " + r.text());
    return parse(r);
  }

  private static String okText(APIResponse r) {
    if (r.status() / 100 != 2)
      throw new AssertionError(r.url() + " answered " + r.status() + ": " + r.text());
    return r.text();
  }

  private static JsonNode parse(APIResponse r) {
    JsonNode n = FakeClaudeTransformer.parse(r.text());
    return n == null ? FakeClaudeTransformer.MAPPER.createObjectNode() : n;
  }

  private static FilePayload payload(Path file, String partName) {
    try {
      return new FilePayload(partName, mime(file), Files.readAllBytes(file));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String extension(Path file) {
    String n = file.getFileName().toString();
    int dot = n.lastIndexOf('.');
    return dot < 0 ? "" : n.substring(dot).toLowerCase(Locale.ROOT);
  }

  private static String mime(Path file) {
    return switch (extension(file)) {
      case ".pdf" -> "application/pdf";
      case ".docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
      case ".odt" -> "application/vnd.oasis.opendocument.text";
      default -> "application/octet-stream";
    };
  }
}
