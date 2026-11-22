package tr.edu.etu.singleton.ecsp.infrastructure.llm;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import tr.edu.etu.singleton.ecsp.port.LlmUnavailableException;

/**
 * Reads the key from the git-ignored file named by ecsp.llm.api-key-file (default ".apikey", resolved against the working
 * directory = the repository root in the dev container). Contract: the FIRST line is the key; a leading UTF-8 byte order mark
 * and surrounding whitespace (including a trailing carriage return of a CRLF file) are removed; everything after the first
 * line is ignored. Lazy and thread-safe: nothing is read at construction; a successful read is kept for the process lifetime,
 * a failed read is retried on the next call (a developer may create the file without restarting).
 */
public final class ApiKeyFile {
  static final String MISSING = "ERR-LLM-KEY-MISSING";
  private final Path path;
  private volatile ApiKey cached;

  public ApiKeyFile(Path path) {
    this.path = path.toAbsolutePath().normalize();
  }

  /** The key, or LlmUnavailableException(ERR-LLM-KEY-MISSING) when the file is missing, unreadable, not UTF-8 or its first line is blank. */
  public ApiKey key() {
    ApiKey k = cached;
    if (k != null) return k;
    String first;
    try (BufferedReader in =
        Files.newBufferedReader(path, StandardCharsets.UTF_8)) { // readLine ends at \n, \r or \r\n
      first = in.readLine();
    } catch (IOException e) { // NoSuchFile, AccessDenied, MalformedInput
      throw new LlmUnavailableException(MISSING); // code only: never the path content
    }
    if (first == null) throw new LlmUnavailableException(MISSING);
    if (!first.isEmpty() && first.charAt(0) == '﻿') first = first.substring(1);
    String value = first.strip();
    if (value.isEmpty()) throw new LlmUnavailableException(MISSING);
    k = new ApiKey(value.toCharArray());
    cached = k;
    return k;
  }

  @Override
  public String toString() {
    return "ApiKeyFile[" + path.getFileName() + "]";
  } // file name only
}
