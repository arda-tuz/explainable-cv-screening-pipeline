package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import tr.edu.etu.singleton.ecsp.application.SystemInfoView;

@Schema(name = "SystemInfoView")
public record SystemInfoViewDto(
    String provider,
    String model,
    @Schema(allowableValues = {"sync", "batch", "offline"}) String llmTransport,
    List<StageModelDto> stages,
    boolean llmAvailable,
    boolean ocrAvailable,
    long ocrPagesTotal,
    long ocrTimeouts,
    boolean nerAvailable,
    List<String> unavailableDetectors,
    BigDecimal totalCostUsd,
    @Schema(nullable = true) BigDecimal budgetLimitUsd, // null: no budget guard configured
    long uploadMaxFileBytes,
    int uploadMaxPages,
    int maxFilesPerUpload,
    List<String> acceptedUploadTypes,
    String appVersion) {
  /** DEC-INPUT-FORMATS: the three accepted media types, in this order (the SPA's accept list mirrors them, 16). */
  static final List<String> ACCEPTED_UPLOAD_TYPES =
      List.of(
          "application/pdf",
          "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
          "application/vnd.oasis.opendocument.text");

  static SystemInfoViewDto from(SystemInfoView v) {
    return new SystemInfoViewDto(
        v.provider(),
        v.model(),
        v.llmTransport(),
        v.stages().stream().map(StageModelDto::from).toList(),
        v.llmAvailable(),
        v.ocrAvailable(),
        v.ocrPagesTotal(),
        v.ocrTimeouts(),
        v.nerAvailable(),
        v.unavailableDetectors(),
        v.totalCostUsd(),
        v.budgetLimitUsd(),
        v.uploadMaxFileBytes(),
        v.uploadMaxPages(),
        ApplicationController.MAX_FILES_PER_REQUEST,
        ACCEPTED_UPLOAD_TYPES,
        v.appVersion());
  }
}
