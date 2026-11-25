package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.explanation.ExplanationGap;
import tr.edu.etu.singleton.ecsp.explanation.GapSubject;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

@Schema(name = "ExplanationGap")
public record ExplanationGapDto(Stage stage, GapSubject subject, String errorCode, String message) {
  static ExplanationGapDto from(ExplanationGap g, ErrorTexts texts) {
    return new ExplanationGapDto(g.stage(), g.subject(), g.errorCode(), texts.gap(g));
  }
}
