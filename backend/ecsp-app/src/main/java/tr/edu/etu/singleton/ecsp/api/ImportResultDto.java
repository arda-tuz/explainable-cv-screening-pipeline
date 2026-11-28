package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.ImportResult;

@Schema(name = "ImportResult")
public record ImportResultDto(
    long postingId, List<ImportItemDto> items, int createdCount, int rejectedCount) {
  static ImportResultDto from(ImportResult r, ErrorTexts texts) {
    return new ImportResultDto(
        r.postingId().value(),
        r.items().stream().map(i -> ImportItemDto.from(i, texts)).toList(),
        r.createdCount(),
        r.rejectedCount());
  }
}
