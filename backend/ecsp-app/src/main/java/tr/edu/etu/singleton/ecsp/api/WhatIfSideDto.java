package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;

@Schema(name = "WhatIfSide")
public record WhatIfSideDto(ScoreDto score, JustificationDto justification) {
  static WhatIfSideDto from(CandidateProfile p, StrategyLabels labels) {
    return new WhatIfSideDto(
        ScoreDto.from(p.score(), labels), JustificationDto.from(p.justification()));
  }
}
