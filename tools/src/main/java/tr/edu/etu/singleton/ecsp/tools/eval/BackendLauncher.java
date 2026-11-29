package tr.edu.etu.singleton.ecsp.tools.eval;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Starts the backend under evaluation as a child process (18.10.7 "Who starts what"): {@code java -jar
 * backend/ecsp-app/target/ecsp.jar} with the subcommand's arguments, environment {@code ECSP_ACCESS_TOKEN} = the runner's
 * token, working directory = repository root (so {@code .apikey} resolves, DEC-SECRETS-APIKEY). Waits until {@code GET
 * /actuator/health} reports {@code UP} and stops the child on close, also after a failure.
 */
final class BackendLauncher implements AutoCloseable {

  /** Transport and profile of a launch (18.10.7): demo + batch for metrics, --sync for the NFR-02 timing run. */
  enum Transport {
    BATCH,
    SYNC
  }

  private static final Duration POLL = Duration.ofSeconds(1);
  private static final Duration STOP_GRACE = Duration.ofSeconds(40); // 30 s web phase + job grace (DEC-OPS-15)
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final Process process;
  private final URI baseUri;

  private BackendLauncher(Process process, URI baseUri) {
    this.process = process;
    this.baseUri = baseUri;
  }

  /** The launch arguments of {@code metrics} (18.10.7): profile demo, batch transport unless {@code --sync}. */
  static List<String> metricsArguments(Transport transport, boolean noCache) {
    List<String> args = new ArrayList<>(List.of("--spring.profiles.active=demo"));
    args.add(
        "--ecsp.llm.anthropic.transport=" + (transport == Transport.BATCH ? "batch" : "sync"));
    if (noCache) {
      args.add("--ecsp.llm.cache.enabled=false");
    }
    return args;
  }

  static BackendLauncher start(
      EvalContext context, Path jar, int port, String token, List<String> arguments, Duration startTimeout)
      throws IOException, InterruptedException {
    return start(context, jar, port, token, arguments, startTimeout, null);
  }

  /**
   * As above, with the child's console output (the JSON log events) appended to {@code logFile} instead of discarded;
   * {@code leaks} scans that file as the log channel of 18.11.2 and deletes it afterwards.
   */
  static BackendLauncher start(
      EvalContext context,
      Path jar,
      int port,
      String token,
      List<String> arguments,
      Duration startTimeout,
      Path logFile)
      throws IOException, InterruptedException {
    Objects.requireNonNull(token);
    if (!Files.isRegularFile(jar)) {
      throw new IllegalArgumentException(
          "Backend jar not found: "
              + context.repoRoot().relativize(jar)
              + " (run ./mvnw -B -q install -DskipTests from backend/ first)");
    }
    List<String> command = new ArrayList<>(List.of(javaExecutable(), "-jar", jar.toString()));
    command.add("--server.port=" + port);
    command.addAll(arguments);
    ProcessBuilder builder =
        new ProcessBuilder(command)
            .directory(context.repoRoot().toFile())
            .redirectErrorStream(true)
            .redirectOutput(
                logFile == null
                    ? ProcessBuilder.Redirect.DISCARD
                    : ProcessBuilder.Redirect.appendTo(logFile.toFile()));
    builder.environment().put("ECSP_ACCESS_TOKEN", token);
    BackendLauncher launcher =
        new BackendLauncher(builder.start(), URI.create("http://localhost:" + port));
    try {
      launcher.awaitHealthy(startTimeout);
      return launcher;
    } catch (IOException | InterruptedException | RuntimeException e) {
      launcher.close();
      throw e;
    }
  }

  URI baseUri() {
    return baseUri;
  }

  private void awaitHealthy(Duration timeout) throws IOException, InterruptedException {
    HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    HttpRequest request =
        HttpRequest.newBuilder(baseUri.resolve("/actuator/health")).timeout(Duration.ofSeconds(5)).GET().build();
    Instant deadline = Instant.now().plus(timeout);
    while (Instant.now().isBefore(deadline)) {
      if (!process.isAlive()) {
        throw new IllegalStateException("Backend exited with code " + process.exitValue() + " during startup");
      }
      try {
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 200) {
          JsonNode health = JSON.readTree(response.body());
          if ("UP".equals(health.path("status").asString())) {
            return;
          }
        }
      } catch (IOException e) {
        // not listening yet
      }
      Thread.sleep(POLL.toMillis());
    }
    throw new IllegalStateException("Backend not healthy after " + timeout.toSeconds() + " s");
  }

  @Override
  public void close() {
    if (!process.isAlive()) {
      return;
    }
    process.destroy(); // SIGTERM: graceful shutdown (DEC-OPS-15)
    try {
      if (!process.waitFor(STOP_GRACE.toSeconds(), TimeUnit.SECONDS)) {
        process.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
      }
    } catch (InterruptedException e) {
      process.destroyForcibly();
      Thread.currentThread().interrupt();
    }
  }

  private static String javaExecutable() {
    return Path.of(System.getProperty("java.home"), "bin", "java").toString();
  }
}
