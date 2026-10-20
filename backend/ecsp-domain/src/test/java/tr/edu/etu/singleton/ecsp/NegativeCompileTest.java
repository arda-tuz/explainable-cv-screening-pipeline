package tr.edu.etu.singleton.ecsp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Demonstrates PAT-01; PAT-04; PAT-08; PAT-09; PAT-20; PAT-21 (compile-time guarantees, DEC-BUILD-10). */
class NegativeCompileTest {

  static final Path ROOT =
      Path.of("src", "test", "compile-fail"); // Surefire working directory = module dir
  static final Path CLASSES = Path.of("target", "classes");

  static Stream<Path> cases() throws IOException {
    try (Stream<Path> s = Files.list(ROOT)) {
      List<Path> dirs = s.filter(Files::isDirectory).sorted().toList(); // NC-00-control first
      assertThat(dirs).as("compile-fail cases").isNotEmpty();
      assertThat(dirs.get(0).getFileName().toString()).startsWith("NC-00");
      return dirs.stream();
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("cases")
  void caseBehavesAsDeclared(Path dir, @TempDir Path out) throws IOException {
    JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
    assertThat(javac).as("a JDK is required to run NegativeCompileTest (DEC-BUILD-10)").isNotNull();
    Properties expected = new Properties();
    try (Reader r =
        Files.newBufferedReader(dir.resolve("expected.properties"), StandardCharsets.UTF_8)) {
      expected.load(r);
    }
    List<File> sources;
    try (Stream<Path> s = Files.walk(dir)) {
      sources = s.filter(p -> p.toString().endsWith(".java")).map(Path::toFile).toList();
    }
    assertThat(sources).as("fixture sources of %s", dir).isNotEmpty();

    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    try (StandardJavaFileManager fm =
        javac.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
      List<String> options =
          List.of(
              "--release",
              "21",
              "-proc:none",
              "-Xlint:none",
              "-implicit:none",
              "-classpath",
              CLASSES.toAbsolutePath().toString(),
              "-d",
              out.toString());
      Boolean ok =
          javac
              .getTask(
                  null, fm, diagnostics, options, null, fm.getJavaFileObjectsFromFiles(sources))
              .call();
      List<Diagnostic<? extends JavaFileObject>> errors =
          diagnostics.getDiagnostics().stream()
              .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
              .toList();
      if ("compile".equals(expected.getProperty("outcome"))) {
        assertThat(ok).as("%s must compile: %s", dir.getFileName(), errors).isTrue();
        return;
      }
      assertThat(ok).as("%s must NOT compile", dir.getFileName()).isFalse();
      Set<String> allowed =
          Arrays.stream(expected.getProperty("codes").split(","))
              .map(String::strip)
              .collect(Collectors.toSet());
      assertThat(errors)
          .as("errors of %s", dir.getFileName())
          .allSatisfy(
              d ->
                  assertThat(d.getSource())
                      .as("error is inside the fixture, not in ecsp-domain")
                      .isNotNull())
          .anySatisfy(d -> assertThat(allowed).contains(d.getCode()));
    }
  }
}
