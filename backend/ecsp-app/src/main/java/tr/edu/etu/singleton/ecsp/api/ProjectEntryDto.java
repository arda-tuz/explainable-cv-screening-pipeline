package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "ProjectEntry")
public record ProjectEntryDto(
    String id, String title, String summary, List<String> keywords, String evidence) {}
