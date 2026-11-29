package tr.edu.etu.singleton.ecsp.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.e2e.E2ETestBase;
import tr.edu.etu.singleton.ecsp.e2e.support.Canary;
import tr.edu.etu.singleton.ecsp.e2e.support.DbPiiScanner;
import tr.edu.etu.singleton.ecsp.e2e.support.ImportResponse;
import tr.edu.etu.singleton.ecsp.e2e.support.LogCapture;
import tr.edu.etu.singleton.ecsp.e2e.support.PiiAssertions;
import tr.edu.etu.singleton.ecsp.e2e.support.Samples;

/**
 * Section 15 wire contract of the upload endpoint {@code POST /api/postings/{id}/applications} (15.12, 18.5.7 E2E-78;
 * AC-15-06, SEC-AC-05): one {@code ImportItem} per part in part order with {@code documentKind}, the per-file codes and
 * messages of 8.2.5 / 15.3.3, the duplicate guard, the request-level 400 codes and that a part's file name is never
 * kept or echoed.
 */
class UploadApiE2ETest extends E2ETestBase {

  /** 8.2.5 / 15.3.3 table C, verbatim (limits of 17.1: 10 MB). */
  private static final String CORRUPT_MESSAGE =
      "The file is damaged and cannot be opened. Export it again from the original program and"
          + " upload it.";

  private static final String TOO_LARGE_MESSAGE =
      "The file is larger than 10 MB. Compress or shorten it and upload it again.";
  private static final String UNSUPPORTED_MESSAGE =
      "This file type is not supported. Upload a PDF, DOCX or ODT file.";

  /** 15.3.3 table B (at most 60 files per request, {@code ApplicationController.MAX_FILES_PER_REQUEST}). */
  private static final String TOO_MANY_FILES_MESSAGE =
      "Too many files in one upload (at most 60). Split the batch and upload the rest"
          + " separately.";

  private static final String NO_FILES_MESSAGE =
      "No file was received. Choose at least one CV file and upload again.";

  private static final int TOO_MANY_PARTS = 61;

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Autowired JdbcClient jdbc;
  @Autowired LogCapture logs;

  @TempDir Path tmp;

  // ---- E2E-78 -------------------------------------------------------------------------------

  @Test
  void uploadContract() {
    long postingId = newPosting("P01");
    long applicationsBefore = db.count("application");

    // one request, eight parts: four documents, then four intake rejections
    ImportResponse response =
        api.upload(
            postingId,
            Samples.cv("CV01"),
            Samples.cv("CV07"),
            Samples.cv("CV12"),
            Samples.cv("CV17"),
            Samples.truncated(Samples.cv("CV01"), 256, tmp),
            Samples.oversized(tmp),
            Samples.negative("cv.png"),
            Samples.negative("legacy.doc"));
    assertThat(response.status()).as(response.body().toString()).isEqualTo(200);
    List<JsonNode> items = items(response);
    assertThat(items).hasSize(8);
    assertThat(response.body().path("createdCount").asInt()).isEqualTo(4);
    assertThat(response.body().path("rejectedCount").asInt()).isEqualTo(4);

    List<String> kinds = List.of("PDF", "PDF", "DOCX", "ODT");
    for (int i = 0; i < 4; i++) {
      JsonNode item = items.get(i);
      assertThat(item.path("created").asBoolean()).as(item.toString()).isTrue();
      assertThat(item.path("applicationId").isIntegralNumber()).as(item.toString()).isTrue();
      assertThat(item.path("displayId").asString()).as(item.toString()).startsWith("APP-");
      assertThat(item.path("documentKind").asString()).as("part %d", i).isEqualTo(kinds.get(i));
      assertThat(item.path("duplicateOfId").isNull()).as(item.toString()).isTrue();
      assertThat(item.path("duplicateOfDisplayId").isNull()).as(item.toString()).isTrue();
    }
    JsonNode cv07 = items.get(1);
    assertThat(cv07.path("status").asString()).isEqualTo("NEEDS_REVIEW");
    assertThat(cv07.path("extractionMethod").asString()).isEqualTo("OCR");
    for (int i : new int[] {2, 3})
      assertThat(items.get(i).path("extractionMethod").asString())
          .as("part %d", i)
          .isEqualTo("OFFICE_TEXT");

    rejected(items.get(4), "ERR-UPLOAD-CORRUPT", CORRUPT_MESSAGE);
    rejected(items.get(5), "ERR-UPLOAD-TOO-LARGE", TOO_LARGE_MESSAGE);
    rejected(items.get(6), "ERR-UPLOAD-UNSUPPORTED-TYPE", UNSUPPORTED_MESSAGE);
    rejected(items.get(7), "ERR-UPLOAD-UNSUPPORTED-TYPE", UNSUPPORTED_MESSAGE);
    for (int i : new int[] {6, 7})
      assertThat(items.get(i).path("message").asString()).contains("PDF", "DOCX", "ODT");
    assertThat(db.count("application") - applicationsBefore)
        .as("one row per created item")
        .isEqualTo(4);

    // the CV01 part again: a duplicate of the first import, no new row
    long firstId = items.get(0).path("applicationId").asLong();
    String firstDisplayId = items.get(0).path("displayId").asString();
    long rowsBeforeDuplicate = db.count("application");
    ImportResponse again = api.upload(postingId, Samples.cv("CV01"));
    assertThat(again.status()).as(again.body().toString()).isEqualTo(200);
    JsonNode duplicate = items(again).get(0);
    assertThat(duplicate.path("created").asBoolean()).as(duplicate.toString()).isFalse();
    assertThat(duplicate.path("errorCode").asString()).isEqualTo("ERR-UPLOAD-DUPLICATE");
    assertThat(duplicate.path("applicationId").isNull()).as(duplicate.toString()).isTrue();
    assertThat(duplicate.path("documentKind").asString()).isEqualTo("PDF");
    assertThat(duplicate.path("duplicateOfId").asLong()).isEqualTo(firstId);
    assertThat(duplicate.path("duplicateOfDisplayId").asString()).isEqualTo(firstDisplayId);
    assertThat(duplicate.path("message").asString())
        .isEqualTo(
            "This file was already uploaded for this posting as "
                + firstDisplayId
                + ", so it was not imported or screened again. Open the existing application"
                + " instead.");
    assertThat(db.count("application"))
        .as("no row for the duplicate")
        .isEqualTo(rowsBeforeDuplicate);

    // 61 parts: 400 ERR-UPLOAD-TOO-MANY-FILES (SEC-AC-05), nothing imported
    Path[] many = Collections.nCopies(TOO_MANY_PARTS, Samples.cv("CV05")).toArray(Path[]::new);
    ImportResponse tooMany = api.upload(postingId, many);
    problem(tooMany.status(), tooMany.body(), 400, "ERR-UPLOAD-TOO-MANY-FILES");
    assertThat(tooMany.body().path("detail").asString()).isEqualTo(TOO_MANY_FILES_MESSAGE);
    assertThat(db.count("application")).isEqualTo(rowsBeforeDuplicate);

    // no "files" part: 400 ERR-UPLOAD-NO-FILES (SEC-AC-05)
    APIResponse noFiles =
        page.request()
            .post(
                "/api/postings/" + postingId + "/applications",
                RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + TOKEN)
                    .setMultipart(FormData.create().append("note", "x")));
    JsonNode noFilesBody = JSON.readTree(noFiles.text());
    problem(noFiles.status(), noFilesBody, 400, "ERR-UPLOAD-NO-FILES");
    assertThat(noFilesBody.path("detail").asString()).isEqualTo(NO_FILES_MESSAGE);
    assertThat(db.count("application")).isEqualTo(rowsBeforeDuplicate);

    // the FILENAME canary (18.11.2): no response, no log line and no column holds the part's file
    // name
    String fileName = fileNameCanary();
    List<Canary> canary =
        List.of(new Canary("CV03", Canary.Kind.FILENAME, fileName, Canary.Match.FOLD, true));
    logs.clear();
    ImportResponse named =
        api.uploadWithFileName(postingId, Samples.byteVariant(Samples.cv("CV03"), tmp), fileName);
    assertThat(named.status()).as(named.body().toString()).isEqualTo(200);
    JsonNode namedItem = items(named).get(0);
    assertThat(namedItem.path("created").asBoolean()).as(namedItem.toString()).isTrue();
    PiiAssertions.assertNoLeak("upload response", named.body().toString(), canary);
    JsonNode view = api.application(namedItem.path("applicationId").asLong());
    PiiAssertions.assertNoLeak("application view", view.toString(), canary);
    PiiAssertions.assertNoLeak("log", String.join("\n", logs.rawLines().toList()), canary);
    PiiAssertions.assertNoLeak("H2 SCRIPT dump", String.join("\n", scriptDump()), canary);
    assertThat(new DbPiiScanner().scan(db, canary)).as("text columns").isEmpty();
  }

  // ---- helpers ------------------------------------------------------------------------------

  /** Every item, each with {@code index} = its part position. */
  private static List<JsonNode> items(ImportResponse response) {
    List<JsonNode> items = new ArrayList<>();
    response.body().path("items").forEach(items::add);
    for (int i = 0; i < items.size(); i++)
      assertThat(items.get(i).path("index").asInt()).as("index of item %d", i).isEqualTo(i);
    return items;
  }

  /** An intake rejection: no application, no display id and no detected kind. */
  private static void rejected(JsonNode item, String errorCode, String message) {
    assertThat(item.path("created").asBoolean()).as(item.toString()).isFalse();
    assertThat(item.path("errorCode").asString()).as(item.toString()).isEqualTo(errorCode);
    assertThat(item.path("message").asString()).as(item.toString()).isEqualTo(message);
    assertThat(item.path("applicationId").isNull()).as(item.toString()).isTrue();
    assertThat(item.path("displayId").isNull()).as(item.toString()).isTrue();
    assertThat(item.path("documentKind").isNull()).as(item.toString()).isTrue();
    assertThat(item.path("duplicateOfId").isNull()).as(item.toString()).isTrue();
  }

  private static void problem(int status, JsonNode body, int expectedStatus, String errorCode) {
    assertThat(status).as(body.toString()).isEqualTo(expectedStatus);
    assertThat(body.path("status").asInt()).isEqualTo(expectedStatus);
    assertThat(body.path("errorCode").asString()).as(body.toString()).isEqualTo(errorCode);
    assertThat(body.has("items")).as("no import result on a request-level error").isFalse();
  }

  /** {@code <first>_<last>_CV.pdf} from CV03's manifest name parts (the E2E-03 FILENAME canary). */
  private static String fileNameCanary() {
    List<String> parts = new ArrayList<>();
    Samples.manifestEntry("CV03")
        .path("pii")
        .path("nameParts")
        .forEach(p -> parts.add(p.asString()));
    assertThat(parts).as("CV03 name parts").hasSizeGreaterThanOrEqualTo(2);
    return parts.get(0) + "_" + parts.get(parts.size() - 1) + "_CV.pdf";
  }

  /** H2 {@code SCRIPT}: the whole database as SQL statements, one per row. */
  private List<String> scriptDump() {
    return jdbc.sql("SCRIPT").query(String.class).list();
  }
}
