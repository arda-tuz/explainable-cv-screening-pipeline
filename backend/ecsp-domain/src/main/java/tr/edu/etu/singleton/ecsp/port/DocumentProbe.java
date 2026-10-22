package tr.edu.etu.singleton.ecsp.port;

/**
 * Pattern: Adapter (Target) - PAT-07. Cheap structural facts of a PDF for the intake checks (UC-01 step 2); DOCX and
 * ODT are checked by the JDK-only OfficeZipGuard instead. Contract: never throws for bad content (a broken file is
 * reported as readable = false); never reads text content; never logs file content.
 */
public interface DocumentProbe {
  DocumentFacts probe(SourceDocument document);
}
