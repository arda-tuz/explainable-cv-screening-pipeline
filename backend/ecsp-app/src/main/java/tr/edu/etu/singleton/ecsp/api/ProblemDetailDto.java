package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "ProblemDetail")
public record ProblemDetailDto(
    @Schema(example = "about:blank") String type,
    String title,
    int status,
    String detail,
    String instance,
    String errorCode,
    List<FieldErrorDto> fieldErrors,
    String requestId) {
  public ProblemDetailDto {
    fieldErrors = List.copyOf(fieldErrors);
  }
}
