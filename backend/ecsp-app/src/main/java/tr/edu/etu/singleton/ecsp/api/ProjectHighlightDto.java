package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ProjectHighlight")
public record ProjectHighlightDto(String summary, String evidence) {}
