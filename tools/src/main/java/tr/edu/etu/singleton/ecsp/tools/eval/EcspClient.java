package tr.edu.etu.singleton.ecsp.tools.eval;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * REST client of the ECSP API (section 15) for the evaluation runs: bearer token on every request, JSON bodies, the
 * multipart upload with neutral part names (the same rule as the SPA, 16.4.5, R-FE-6), Markdown exports as text.
 */
final class EcspClient {

  /** A non-2xx answer; carries the HTTP status and the problem's errorCode only (never its detail text). */
  static final class ApiFailure extends IOException {
    private final int status;
    private final String errorCode;

    ApiFailure(int status, String errorCode) {
      super("HTTP " + status + " " + errorCode);
      this.status = status;
      this.errorCode = errorCode;
    }

    int status() {
      return status;
    }

    String errorCode() {
      return errorCode;
    }
  }

  private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(30); // synchronous OCR imports can take minutes
  private final HttpClient http;
  private final URI baseUri;
  private final String token;
  private final JsonMapper json;

  EcspClient(URI baseUri, String token) {
    this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    this.baseUri = Objects.requireNonNull(baseUri);
    this.token = Objects.requireNonNull(token);
    this.json = JsonMapper.builder().build();
  }

  JsonMapper json() {
    return json;
  }

  JsonNode get(String path) throws IOException, InterruptedException {
    return send(request(path).GET().build());
  }

  JsonNode post(String path, Object body) throws IOException, InterruptedException {
    return send(jsonRequest(path).POST(bodyOf(body)).build());
  }

  JsonNode put(String path, Object body) throws IOException, InterruptedException {
    return send(jsonRequest(path).PUT(bodyOf(body)).build());
  }

  /** text/markdown exports (15.8). */
  String getText(String path) throws IOException, InterruptedException {
    HttpResponse<String> response =
        http.send(
            request(path).header("Accept", "text/markdown, application/problem+json").GET().build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    check(response);
    return response.body();
  }

  /** POST /api/postings/{id}/applications: all files in one request, part names file-n.ext (15.6 U-1, U-2). */
  JsonNode upload(long postingId, List<Path> files) throws IOException, InterruptedException {
    String boundary = "ecsp-" + UUID.randomUUID();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    for (int i = 0; i < files.size(); i++) {
      Path file = files.get(i);
      String ext = extensionOf(file);
      String head =
          "--"
              + boundary
              + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"file-"
              + (i + 1)
              + "."
              + ext
              + "\"\r\nContent-Type: "
              + contentTypeOf(ext)
              + "\r\n\r\n";
      body.write(head.getBytes(StandardCharsets.US_ASCII));
      body.write(Files.readAllBytes(file));
      body.write("\r\n".getBytes(StandardCharsets.US_ASCII));
    }
    body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
    HttpRequest request =
        request("/api/postings/" + postingId + "/applications")
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
            .build();
    return send(request);
  }

  /**
   * One file in one part whose {@code filename} is {@code fileName}: the FILENAME canary upload of the SC-2 sweep
   * (18.10.6, 18.11.2 channel 10); every other upload keeps the neutral part names of {@link #upload}.
   */
  JsonNode uploadNamed(long postingId, Path file, String fileName)
      throws IOException, InterruptedException {
    String boundary = "ecsp-" + UUID.randomUUID();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    String head =
        "--"
            + boundary
            + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\""
            + fileName
            + "\"\r\nContent-Type: "
            + contentTypeOf(extensionOf(file))
            + "\r\n\r\n";
    body.write(head.getBytes(StandardCharsets.UTF_8));
    body.write(Files.readAllBytes(file));
    body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
    HttpRequest request =
        request("/api/postings/" + postingId + "/applications")
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
            .build();
    return send(request);
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(baseUri.resolve(path))
        .timeout(REQUEST_TIMEOUT)
        .header("Authorization", "Bearer " + token)
        .header("Accept", "application/json, application/problem+json");
  }

  private HttpRequest.Builder jsonRequest(String path) {
    return request(path).header("Content-Type", "application/json");
  }

  private HttpRequest.BodyPublisher bodyOf(Object body) {
    return HttpRequest.BodyPublishers.ofString(
        body == null ? "" : json.writeValueAsString(body), StandardCharsets.UTF_8);
  }

  private JsonNode send(HttpRequest request) throws IOException, InterruptedException {
    HttpResponse<String> response =
        http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    check(response);
    return response.body().isEmpty() ? json.nullNode() : json.readTree(response.body());
  }

  private void check(HttpResponse<String> response) throws ApiFailure {
    int status = response.statusCode();
    if (status >= 200 && status < 300) {
      return;
    }
    String code = "ERR-UNKNOWN";
    try {
      code = json.readTree(response.body()).path("errorCode").asString(code);
    } catch (RuntimeException e) {
      // not a problem document (proxy or container error page)
    }
    throw new ApiFailure(status, code);
  }

  private static String extensionOf(Path file) {
    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
    int dot = name.lastIndexOf('.');
    String ext = dot < 0 ? "" : name.substring(dot + 1);
    return List.of("pdf", "docx", "odt").contains(ext) ? ext : "bin";
  }

  private static String contentTypeOf(String ext) {
    return switch (ext) {
      case "pdf" -> "application/pdf";
      case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
      case "odt" -> "application/vnd.oasis.opendocument.text";
      default -> "application/octet-stream";
    };
  }
}
