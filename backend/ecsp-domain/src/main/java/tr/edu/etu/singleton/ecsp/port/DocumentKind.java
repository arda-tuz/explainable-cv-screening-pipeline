package tr.edu.etu.singleton.ecsp.port;

/** The detected type of an accepted upload (DEC-INPUT-FORMATS). Never persisted; returned only as ImportItem.documentKind (null for an intake rejection, 15). */
public enum DocumentKind {
  PDF,
  DOCX,
  ODT;

  /** DOCX and ODT are ZIP packages read by the Tika adapter (8.4); PDF is read by PDFBox (8.5). */
  public boolean isOfficePackage() {
    return this == DOCX || this == ODT;
  }
}
