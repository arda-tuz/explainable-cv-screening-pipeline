package tr.edu.etu.singleton.ecsp.application;

import java.util.List;
import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;

/** Answer of POST /api/postings/{postingId}/applications: HTTP 200 even when some parts failed (FR-01.6). */
public record ImportResult(PostingId postingId, List<ImportItem> items) {
  public ImportResult {
    Objects.requireNonNull(postingId);
    items = List.copyOf(items);
  }

  public int createdCount() {
    return (int) items.stream().filter(ImportItem::created).count();
  }

  public int rejectedCount() {
    return items.size() - createdCount();
  }
}
