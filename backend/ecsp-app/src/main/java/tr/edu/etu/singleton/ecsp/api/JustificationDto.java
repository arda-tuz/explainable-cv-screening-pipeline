package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import tr.edu.etu.singleton.ecsp.profile.Justification;

@Schema(name = "Justification")
public record JustificationDto(
    String summary, String text, List<String> strengths, List<String> gaps) {
  static JustificationDto from(Justification j) {
    return new JustificationDto(j.summary(), j.text(), j.strengths(), j.gaps());
  }

  @Override
  public String toString() {
    return "JustificationDto[" + text.length() + " chars]";
  } // J-12
}
