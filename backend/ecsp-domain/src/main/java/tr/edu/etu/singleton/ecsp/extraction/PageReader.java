package tr.edu.etu.singleton.ecsp.extraction;

import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/**
 * Pattern: Chain of Responsibility (Handler) - PAT-16. read() is final so no handler can forget to forward.
 *
 * <p>Each page goes to the first reader that can give usable text: text layer, then OCR, then the terminal "unreadable"
 * reader, and the extractor does not know which one acted. A handler may stop the request; in a Decorator (PAT-08) every
 * link forwards, and if every element had to run it would be a Composite, not a chain. The final read() is the usual GoF
 * forwarding made unbreakable, not an extra Template Method. Pitfalls we avoid: a chain without a terminal (every
 * non-terminal handler passes its successor to the protected constructor, which rejects null), OCR of a page with a good text layer (the text layer reader is always first),
 * eager rendering (the image is a lazy supplier) and treating an OCR failure as "pass on".
 */
public abstract class PageReader {

  private final PageReader next; // null only for the terminal handler

  protected PageReader(PageReader next) {
    this.next = Objects.requireNonNull(next, "end the chain with UnreadablePageReader");
  }

  // package-private: only the terminal has no successor
  PageReader() {
    this.next = null;
  }

  public final PageText read(PageInput page) {
    Optional<PageText> handled = tryRead(page);
    if (handled.isPresent()) return handled.get();
    if (next == null) throw new IllegalStateException("terminal reader must always handle");
    return next.read(page);
  }

  /** Return a result to handle the request, or empty to pass it on. */
  protected abstract Optional<PageText> tryRead(PageInput page);
}
