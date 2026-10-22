package tr.edu.etu.singleton.ecsp.port;

import tr.edu.etu.singleton.ecsp.profile.ExtractedText;

/**
 * Pattern: Adapter (Target) - PAT-07. Document-level text extraction used by ParsingFilter (stage 1).
 * Contract (6.9.1, normative):
 *  - returns a non-null ExtractedText built with ExtractedText.of(..) (5.5.1); pages numbered 1..n in order;
 *  - a document that cannot be read although intake accepted it -> java.io.UncheckedIOException with message
 *    "ERR-DOCUMENT-UNREADABLE" (no file content in any message);
 *  - a document whose extracted text exceeds 400,000 characters (MAX_EXTRACT_CHARS, any type) -> java.io.UncheckedIOException
 *    with message "ERR-UPLOAD-TEXT-TOO-LONG"; ParsingFilter.onError keeps that code (6.9.1);
 *  - an OCR failure -> port.OcrFailedException (ERR-OCR-TIMEOUT | ERR-OCR-FAILED | ERR-OCR-INTERRUPTED), propagated unchanged;
 *  - a page that no reader could read is present with EMPTY text (never skipped), method OCR (confidence 0.0)
 *    in chains with OCR and PDF_TEXT_LAYER (confidence null) in the PDF chain without OCR (8.6, rule C-5);
 *  - never writes CV content to disk or logs (FR-01.5, DEC-EXT-15).
 */
public interface TextExtractor {
  ExtractedText extract(SourceDocument document);
}
