package tr.edu.etu.singleton.ecsp.port;

/**
 * pageCount: PDF pages (0 if unknown), 1 for DOCX/ODT. encrypted: a password is needed (PDF user password, encrypted
 * ODT). readable: the file opened, its structure resolved and (DOCX/ODT) the package passed the zip pre-guard (8.4.1).
 */
public record DocumentFacts(int pageCount, boolean encrypted, boolean readable) {

  public DocumentFacts {
    if (pageCount < 0) throw new IllegalArgumentException("DocumentFacts.pageCount must be >= 0");
    if (encrypted && readable)
      throw new IllegalArgumentException(
          "an encrypted document is not readable without its password");
  }

  public static DocumentFacts unreadable() {
    return new DocumentFacts(0, false, false);
  }

  public static DocumentFacts passwordProtected() {
    return new DocumentFacts(0, true, false);
  }

  public static DocumentFacts pdf(int pages) {
    return new DocumentFacts(pages, false, true);
  }

  public static DocumentFacts officePackage() {
    return new DocumentFacts(1, false, true);
  }
}
