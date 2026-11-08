package tr.edu.etu.singleton.ecsp.tools.eval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** The repository root every input and output path is resolved against (spec 2.11). */
record EvalContext(Path repoRoot) {

  EvalContext {
    Objects.requireNonNull(repoRoot);
  }

  Path resolve(String relative) {
    Path path = repoRoot.resolve(relative).normalize();
    if (!path.startsWith(repoRoot)) {
      throw new IllegalArgumentException("Path leaves the repository: " + relative);
    }
    return path;
  }

  /** Writes a UTF-8 text file below the repository, creating its folder. */
  Path write(String relative, String text) throws IOException {
    Path path = resolve(relative);
    Files.createDirectories(path.getParent());
    return Files.writeString(path, text);
  }
}
