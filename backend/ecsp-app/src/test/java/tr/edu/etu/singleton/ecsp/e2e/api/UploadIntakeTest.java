package tr.edu.etu.singleton.ecsp.e2e.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.stream.Stream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * UC-01 alternative flow 2a at API level (18.5.6 E2E-57, AC-8-13): one case per intake code of 8.2.3 / 8.2.5. Each
 * request carries the rejected file and a valid CV; the rejected part is answered {@code created = false} with its
 * code and message, the valid part is imported, and no application row is written for the rejected part. The
 * format-specific cases are E2E-105 ({@code InputFormatMatrixTest}).
 */
@Disabled("#55: pending S4 integration")
class UploadIntakeTest extends E2ETestBase {

  @TempDir Path tmp;

  /** One intake case: the fixture recipe, the expected code and the 8.2.5 message (limits of 17.1: 10 MB, 10 pages). */
  record Case(String name, Function<Path, Path> fixture, String errorCode, String message) {
    @Override
    public String toString() {
      return name;
    }
  }

  static Stream<Arguments> intakeCases() {
    return Stream.of(
            new Case(
                "unsupported type by content (negative/cv.png)",
                dir -> Samples.negative("cv.png"),
                "ERR-UPLOAD-UNSUPPORTED-TYPE",
                "This file type is not supported. Upload a PDF, DOCX or ODT file."),
            new Case(
                "empty file",
                UploadIntakeTest::emptyFile,
                "ERR-UPLOAD-EMPTY",
                "The file is empty. Choose the correct file and upload it again."),
            new Case(
                "too large (Samples.oversized)",
                Samples::oversized,
                "ERR-UPLOAD-TOO-LARGE",
                "The file is larger than 10 MB. Compress or shorten it and upload it again."),
            new Case(
                "too many pages (Samples.elevenPages)",
                Samples::elevenPages,
                "ERR-UPLOAD-TOO-MANY-PAGES",
                "The document has more than 10 pages. Upload at most 10 pages per CV."),
            new Case(
                "encrypted PDF (StandardProtectionPolicy)",
                UploadIntakeTest::encryptedPdf,
                "ERR-UPLOAD-ENCRYPTED",
                "The document is password-protected. Remove the password (for example save or print"
                    + " it to a new file) and upload it again."),
            new Case(
                "corrupt (Samples.truncated)",
                dir -> Samples.truncated(Samples.cv("CV01"), 256, dir),
                "ERR-UPLOAD-CORRUPT",
                "The file is damaged and cannot be opened. Export it again from the original"
                    + " program and upload it."))
        .map(Arguments::of);
  }

  // ---- E2E-57 -------------------------------------------------------------------------------

  @ParameterizedTest(name = "{0}")
  @MethodSource("intakeCases")
  void rejectionCodes(Case c) {
    long postingId = newPosting("P01");
    Path rejected = c.fixture().apply(tmp);
    long applicationsBefore = db.count("application");

    ImportResponse response = api.upload(postingId, rejected, Samples.cv("CV01"));

    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    JsonNode items = response.body().path("items");
    assertThat(items).hasSize(2);
    JsonNode bad = items.get(0);
    assertThat(bad.path("created").asBoolean()).as(bad.toString()).isFalse();
    assertThat(bad.path("errorCode").asString()).isEqualTo(c.errorCode());
    assertThat(bad.path("message").asString()).isEqualTo(c.message());
    assertThat(bad.path("applicationId").isNull())
        .as("no application for a rejected part")
        .isTrue();
    JsonNode good = items.get(1);
    assertThat(good.path("created").asBoolean()).as(good.toString()).isTrue();
    assertThat(good.path("errorCode").isNull()).isTrue();
    assertThat(response.body().path("createdCount").asInt()).isEqualTo(1);
    assertThat(response.body().path("rejectedCount").asInt()).isEqualTo(1);
    assertThat(db.count("application"))
        .as("only the valid part has an application row")
        .isEqualTo(applicationsBefore + 1);
  }

  // ---- fixtures ------------------------------------------------------------------------------

  private static Path emptyFile(Path dir) {
    try {
      return Files.write(dir.resolve("empty.pdf"), new byte[0]);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** 18.10.6: CV01 protected with a user password, 128-bit AES. */
  private static Path encryptedPdf(Path dir) {
    Path out = dir.resolve("encrypted.pdf");
    try (PDDocument doc = Loader.loadPDF(Samples.cv("CV01").toFile())) {
      StandardProtectionPolicy policy =
          new StandardProtectionPolicy("owner", "user", new AccessPermission());
      policy.setEncryptionKeyLength(128);
      policy.setPreferAES(true);
      doc.protect(policy);
      doc.save(out.toFile());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }
}
