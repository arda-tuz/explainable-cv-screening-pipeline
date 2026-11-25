package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.annotations.media.Schema;
import tr.edu.etu.singleton.ecsp.profile.CriterionContribution;

@Schema(name = "CriterionContribution")
public record CriterionContributionDto(
    String key, String label, double rawValue, double weight, double points) {
  static CriterionContributionDto from(CriterionContribution c) {
    return new CriterionContributionDto(c.key(), c.label(), c.rawValue(), c.weight(), c.points());
  }
}
