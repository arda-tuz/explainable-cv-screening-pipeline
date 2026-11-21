package tr.edu.etu.singleton.ecsp.api;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationGap;
import tr.edu.etu.singleton.ecsp.explanation.GapSubject;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Error code -> user-facing "cause and next step" sentence (DEC-PAT-36, NFR-01). Texts = 15.3.3 tables A-G. Not pattern code. */
@Component
public final class ErrorTexts {

  private static final System.Logger LOG = System.getLogger(ErrorTexts.class.getName());
  private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-zA-Z]+)\\}");
  private static final String DEFAULT_VALID_NAMES = "the strategies listed in the posting settings";
  // = ImportItemDto.UNKNOWN_EXISTING (15.4.2); AR3-UC01 brings that DTO and uses its constant.
  private static final String UNKNOWN_EXISTING = "another application";

  static final Map<Stage, String> STAGE_LABELS =
      Collections.unmodifiableMap(
          new EnumMap<>(
              Map.of(
                  Stage.PARSING,
                  "Parsing",
                  Stage.ANONYMIZATION,
                  "Anonymization",
                  Stage.SKILL_EXTRACTION,
                  "Skill extraction",
                  Stage.MATCHING,
                  "Matching",
                  Stage.SCORING,
                  "Scoring",
                  Stage.JUSTIFICATION,
                  "Justification",
                  Stage.COMPLETED,
                  "Final snapshot")));

  /** Entries: exactly the rows of 15.3.3 tables A-F, in table order; strings copied verbatim (without the parenthesized notes). */
  private static final Map<String, String> TEMPLATES =
      Map.ofEntries(
          // A. Request and transport
          Map.entry(
              "ERR-AUTH-REQUIRED",
              "A valid access token is required. Open /login and enter the ECSP access token."),
          Map.entry(
              "ERR-MALFORMED-REQUEST",
              "The request body could not be read: it is not valid JSON for this operation "
                  + "(unknown field, wrong type or unknown value). Reload the page and try again."),
          Map.entry(
              "ERR-INVALID-PARAMETER",
              "A value in the address is not valid ({field}). Check the link or reload the page."),
          Map.entry(
              "ERR-VALIDATION",
              "Some fields are not valid. Correct the marked fields and try again."),
          Map.entry("ERR-FIELD-REQUIRED", "This field is required."),
          Map.entry("ERR-FIELD-TOO-LONG", "The text is too long."),
          Map.entry("ERR-FIELD-TOO-MANY", "There are too many entries."),
          Map.entry("ERR-FIELD-OUT-OF-RANGE", "The value is out of range."),
          Map.entry("ERR-FIELD-FORMAT", "The value has the wrong format."),
          Map.entry(
              "ERR-NOT-FOUND",
              "This API address does not exist. Reload the page; if the problem persists, "
                  + "the browser runs an outdated version of ECSP."),
          Map.entry(
              "ERR-METHOD-NOT-ALLOWED",
              "This operation is not supported on this address. Reload the page and try again."),
          Map.entry(
              "ERR-UNSUPPORTED-MEDIA-TYPE",
              "The request body has an unsupported format. "
                  + "Send JSON, or multipart/form-data for uploads."),
          Map.entry(
              "ERR-NOT-ACCEPTABLE",
              "The requested response format is not available. "
                  + "Accept application/json, application/problem+json or text/markdown."),
          Map.entry(
              "ERR-SERVER-STOPPING",
              "The server is shutting down and accepts no new jobs. "
                  + "Try again after it has restarted."),
          Map.entry(
              "ERR-INTERNAL",
              "Something went wrong on the server. Try again; if it repeats, contact the"
                  + " administrator and quote the request id."),
          // B. Upload request
          Map.entry(
              "ERR-UPLOAD-REQUEST-TOO-LARGE",
              "A file is larger than 25 MB or the batch is larger than 200 MB. "
                  + "Files over 10 MB are never accepted; remove the file or split the batch."),
          Map.entry(
              "ERR-UPLOAD-MALFORMED",
              "The upload could not be read. Send the files as multipart/form-data parts "
                  + "named \"files\" and try again."),
          Map.entry(
              "ERR-UPLOAD-NO-FILES",
              "No file was received. Choose at least one CV file and upload again."),
          Map.entry(
              "ERR-UPLOAD-TOO-MANY-FILES",
              "Too many files in one upload (at most {maxFiles}). "
                  + "Split the batch and upload the rest separately."),
          // C. Per-file import results and stage 1-2 failures
          Map.entry(
              "ERR-UPLOAD-EMPTY",
              "The file is empty. Choose the correct file and upload it again."),
          Map.entry(
              "ERR-UPLOAD-TOO-LARGE",
              "The file is larger than {maxFileMb} MB. Compress or shorten it and upload it"
                  + " again."),
          Map.entry(
              "ERR-UPLOAD-UNSUPPORTED-TYPE",
              "This file type is not supported. Upload a PDF, DOCX or ODT file."),
          Map.entry(
              "ERR-UPLOAD-DUPLICATE",
              "This file was already uploaded for this posting as {existing}, so it was not "
                  + "imported or screened again. Open the existing application instead."),
          Map.entry(
              "ERR-UPLOAD-ENCRYPTED",
              "The document is password-protected. Remove the password (for example save or "
                  + "print it to a new file) and upload it again."),
          Map.entry(
              "ERR-UPLOAD-CORRUPT",
              "The file is damaged and cannot be opened. Export it again from the original "
                  + "program and upload it."),
          Map.entry(
              "ERR-UPLOAD-TOO-MANY-PAGES",
              "The document has more than {maxPages} pages. "
                  + "Upload at most {maxPages} pages per CV."),
          Map.entry(
              "ERR-UPLOAD-TEXT-TOO-LONG",
              "The document contains more than 400,000 characters of text. "
                  + "Upload only the CV."),
          Map.entry(
              "ERR-IMPORT-FAILED",
              "The application could not be created because of a server error. "
                  + "Upload the file again."),
          Map.entry(
              "ERR-IMPORT-INTERRUPTED",
              "The import was interrupted before it finished. Upload the file again."),
          Map.entry(
              "ERR-DOCUMENT-UNREADABLE",
              "The file was accepted but its content could not be read. Export it again "
                  + "from the original program (PDF, DOCX or ODT) and upload it."),
          Map.entry(
              "ERR-NO-TEXT",
              "The document contains no extractable text. If it is a DOCX or ODT made of pictures,"
                  + " export it as PDF and upload it again; if it is a PDF, upload a version with"
                  + " sharper pages."),
          Map.entry(
              "ERR-OCR-UNAVAILABLE",
              "This PDF has pages without a text layer and needs text recognition (OCR), which is"
                  + " switched off on this server. Upload a PDF with a text layer, a DOCX or an ODT"
                  + " file."),
          Map.entry(
              "ERR-OCR-TIMEOUT",
              "Text recognition took too long for a page. Upload a smaller PDF or one with a "
                  + "text layer."),
          Map.entry(
              "ERR-OCR-FAILED",
              "Text recognition failed for this file. Upload it again; if it fails again, "
                  + "upload a PDF with a text layer."),
          Map.entry(
              "ERR-OCR-INTERRUPTED",
              "Text recognition was interrupted because the server is stopping. "
                  + "Upload the file again later."),
          Map.entry(
              "ERR-STAGE-PRECONDITION",
              "The stage could not start because a result of an earlier stage is missing. "
                  + "Use Retry; if it fails again, upload the CV again."),
          Map.entry(
              "ERR-STAGE-FAILED",
              "The stage failed because of an internal error. Use Retry, or upload the CV again if"
                  + " parsing or anonymization failed; if it repeats, report the application id."),
          // D. Screening failures of stages 3-6 and of a what-if replay
          Map.entry(
              "ERR-LLM-UNAVAILABLE",
              "The AI service is unavailable right now. Try again later; a failed application "
                  + "can be screened again with Retry."),
          Map.entry(
              "ERR-LLM-CIRCUIT-OPEN",
              "The AI service is paused for about a minute after repeated failures. "
                  + "Try again later with Retry."),
          Map.entry(
              "ERR-LLM-KEY-MISSING",
              "The AI service cannot be called because the API key file .apikey is missing or"
                  + " empty. Ask the administrator to create it with the key on its first line,"
                  + " then use Retry."),
          Map.entry(
              "ERR-LLM-BUDGET-EXHAUSTED",
              "The LLM budget of this installation is used up. Ask the administrator to "
                  + "raise the budget, then use Retry; results already in the cache still work."),
          Map.entry(
              "ERR-LLM-INVALID-OUTPUT",
              "The AI service returned an answer that failed validation, also after one "
                  + "correction. Use Retry; if it repeats, report the application id."),
          Map.entry(
              "ERR-LLM-REFUSED",
              "The AI service declined to process this CV. Check the anonymized text for unusual "
                  + "content, then use Retry."),
          Map.entry(
              "ERR-LLM-TRUNCATED",
              "The AI answer was cut off even with a doubled length limit. Use Retry; if it "
                  + "repeats, report the application id."),
          Map.entry(
              "ERR-PII-BLOCKED",
              "A request to the AI service was blocked because it still contained personal data."
                  + " Open the review, redact the remaining data and confirm; then screen the"
                  + " application again."),
          Map.entry(
              "ERR-PII-PROVENANCE",
              "A request to the AI service was blocked because it contained data of another "
                  + "application. Use Retry; if it repeats, report the application id."),
          Map.entry(
              "ERR-UNKNOWN-STRATEGY",
              "This scoring strategy is not offered by the server. Choose one of: {validNames}."),
          Map.entry(
              "ERR-REQUIREMENTS-CHANGED",
              "The posting's requirements changed after this application was matched; "
                  + "upload the CV again to re-match it."),
          // E. State, jobs and not-found
          Map.entry(
              "ERR-POSTING-NOT-FOUND",
              "This job posting does not exist. Open the list of postings and choose another one."),
          Map.entry(
              "ERR-APPLICATION-NOT-FOUND",
              "This application does not exist or does not belong to this posting. "
                  + "Open the posting's ranking and choose an application from it."),
          Map.entry(
              "ERR-JOB-NOT-FOUND",
              "This screening job is not known to the server. The ranking shows the latest "
                  + "saved results."),
          Map.entry(
              "ERR-INVALID-STATE",
              "This action is not possible in the application's current state. Reload the page "
                  + "to see the actions that are available now."),
          Map.entry(
              "ERR-NOT-SCREENABLE",
              "This application cannot be screened in its current state (it waits for review, is"
                  + " being screened or is already scored). Reload the page to see the available"
                  + " actions."),
          Map.entry(
              "ERR-REUPLOAD-REQUIRED",
              "This application failed before its CV was anonymized, so it cannot be screened. "
                  + "Upload the CV again to create a new application."),
          Map.entry(
              "ERR-NOTHING-TO-QUEUE",
              "Nothing to do: no application of this posting is waiting for this action."),
          Map.entry(
              "ERR-CONCURRENT-UPDATE",
              "The data was changed by another action at the same time. Reload the page and "
                  + "try again."),
          Map.entry(
              "ERR-SNAPSHOT-MISSING",
              "The stored snapshot that the what-if starts from is missing, so the what-if cannot"
                  + " run. The application is flagged for re-screening; upload the CV again to"
                  + " screen it anew."),
          Map.entry(
              "ERR-MEMENTO-CORRUPT",
              "The stored snapshot that the what-if starts from could not be read, so the what-if"
                  + " cannot run. The application is flagged for re-screening; upload the CV again"
                  + " to screen it anew."),
          // F. Business rules (Specification, PAT-18)
          Map.entry(
              "ERR-POSTING-NO-REQUIRED",
              "A posting needs at least one REQUIRED requirement. Mark at least one "
                  + "requirement as required."),
          Map.entry(
              "ERR-POSTING-DUPLICATE-REQUIREMENT-ID",
              "Two requirements carry the same id. Reload the posting and " + "edit it again."),
          Map.entry(
              "ERR-POSTING-MIN-YEARS",
              "The minimum years of experience must not be negative. Enter 0 or more."),
          Map.entry(
              "ERR-WEIGHT-NEGATIVE", "Weights must not be negative. Enter values from 0 to 100."),
          Map.entry(
              "ERR-WEIGHT-SUM",
              "The weights must add up to exactly 100 %. Adjust them so that their sum is 100 and"
                  + " save again."),
          Map.entry(
              "ERR-WEIGHT-REDISTRIBUTION",
              "This posting has no preferred requirements, so the preferred weight is "
                  + "shared out; the required and experience weights must not both be 0."),
          Map.entry(
              "ERR-RUBRIC-EMPTY", "The rubric needs at least one criterion. Add a criterion."),
          Map.entry(
              "ERR-RUBRIC-DUPLICATE-KEY",
              "Two rubric criteria have the same key. Give every criterion a unique key."),
          Map.entry(
              "ERR-RUBRIC-WEIGHT-SUM",
              "Rubric weights must be 0 or more and add up to exactly 100 %. Adjust them "
                  + "and save again."),
          Map.entry(
              "ERR-STRATEGY-PARAMS",
              "The parameters do not fit the chosen strategy. Use the parameter form of that "
                  + "strategy."),
          Map.entry(
              "ERR-REVIEW-TERM-INVALID",
              "This term to redact is not valid: use at most 20 terms, each one line of 2 to 100"
                  + " characters with at least one letter or digit, without square brackets and"
                  + " without repeating an earlier term. A REJECT carries no terms."),
          Map.entry(
              "ERR-REVIEW-FINDING-UNKNOWN",
              "This finding is not open on the application any more. Reload the review "
                  + "and acknowledge only the findings it shows; a REJECT acknowledges nothing."));

  private final Map<String, String> defaults;

  public ErrorTexts(
      @Value("${ecsp.upload.max-file-bytes}") long maxFileBytes,
      @Value("${ecsp.upload.max-pages}") int maxPages) {
    this.defaults =
        Map.of(
            "maxFileMb",
            Long.toString(maxFileBytes / 1_048_576L),
            "maxPages",
            Integer.toString(maxPages),
            "maxFiles",
            Integer.toString(ApplicationController.MAX_FILES_PER_REQUEST),
            "validNames",
            DEFAULT_VALID_NAMES,
            "field",
            "parameter",
            "existing",
            UNKNOWN_EXISTING); // ERR-UPLOAD-DUPLICATE without a known id
  }

  public String message(String code) {
    return message(code, Map.of());
  }

  public String message(String code, Map<String, String> args) {
    String template = TEMPLATES.get(code);
    if (template == null) {
      boolean known =
          GAP_CODES.contains(code)
              || INTERNAL_CODES.contains(code)
              || INTERNAL_PREFIXES.stream().anyMatch(code::startsWith);
      if (!known) LOG.log(System.Logger.Level.WARNING, "event=api.error_text_missing code=" + code);
      template = TEMPLATES.get("ERR-INTERNAL");
    }
    return fill(template, args);
  }

  /** UC-04 3a gap sentence (table G). */
  public String gap(ExplanationGap gap) {
    boolean finalSnapshot = gap.subject() == GapSubject.FINAL_SNAPSHOT;
    String template =
        switch (gap.errorCode()) {
          case "ERR-SNAPSHOT-MISSING" ->
              finalSnapshot
                  ? "The final snapshot is missing."
                  : "The snapshot before {stage} is missing.";
          case "ERR-MEMENTO-CORRUPT" ->
              finalSnapshot
                  ? "The final snapshot could not be read."
                  : "The snapshot before {stage} could not be read.";
          case "ERR-RECORD-MISSING" -> "The record of {stage} is missing.";
          case "ERR-RECORD-CORRUPT" -> "The record of {stage} could not be read.";
          case "ERR-MEMENTO-FOREIGN" ->
              "A stored snapshot does not belong to this stage or application.";
          case "ERR-PROFILE-MISSING" ->
              "The final profile is missing. Score and justification cannot be shown;";
          case "ERR-PROFILE-CORRUPT" ->
              "The final profile could not be read. Score and justification cannot be shown;";
          default -> "A stored entry of {stage} is unusable.";
        };
    String tail =
        template.endsWith(";")
            ? " the application is flagged for re-screening."
            : " The application is flagged for re-screening.";
    return fill(template + tail, Map.of("stage", STAGE_LABELS.get(gap.stage())));
  }

  private String fill(String template, Map<String, String> args) {
    Matcher m = PLACEHOLDER.matcher(template);
    StringBuilder out = new StringBuilder();
    while (m.find()) {
      String v = args.getOrDefault(m.group(1), defaults.getOrDefault(m.group(1), m.group()));
      m.appendReplacement(out, Matcher.quoteReplacement(v));
    }
    return m.appendTail(out).toString();
  }

  /** Codes rendered by gap(..) (table G). */
  static final Set<String> GAP_CODES =
      Set.of(
          "ERR-SNAPSHOT-MISSING",
          "ERR-MEMENTO-CORRUPT",
          "ERR-RECORD-MISSING",
          "ERR-RECORD-CORRUPT",
          "ERR-MEMENTO-FOREIGN",
          "ERR-PROFILE-MISSING",
          "ERR-PROFILE-CORRUPT");

  /** Table H: codes that only ever reach a client as a 500 (AC-15-09 only; message() renders ERR-INTERNAL for them). */
  static final Set<String> INTERNAL_CODES =
      Set.of(
          "ERR-INVARIANT",
          "ERR-LIFECYCLE-CORRUPT",
          "ERR-PIPELINE-RANGE",
          "ERR-CONTEXT-STATE",
          "ERR-PIPELINE-ORDER",
          "ERR-HISTORY-APPEND-ONLY",
          "ERR-TRAIL-NOT-CONTINUABLE",
          "ERR-REPLAY-REDACTED",
          "ERR-STORE-CORRUPT",
          "ERR-PROMPT-INVALID",
          "ERR-PROMPT-LOCK",
          "ERR-PROMPT-NOT-FOUND",
          "ERR-PROMPT-RENDER",
          "ERR-LLM-TIMEOUT",
          "ERR-LLM-IO",
          "ERR-UNKNOWN-MODEL");

  static final List<String> INTERNAL_PREFIXES = List.of("ERR-ANON-", "ERR-LLM-HTTP-");

  /** All codes with a text: tables A-F (message) and table G (gap). Used by AC-15-09. */
  public static Set<String> codes() {
    Set<String> all = new TreeSet<>(TEMPLATES.keySet());
    all.addAll(GAP_CODES);
    return Collections.unmodifiableSet(all);
  }
}
