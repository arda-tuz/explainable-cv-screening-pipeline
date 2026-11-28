package tr.edu.etu.singleton.ecsp.api;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import tr.edu.etu.singleton.ecsp.explanation.ChangeDetails;
import tr.edu.etu.singleton.ecsp.history.StageChange;

/** history.StageChange + explanation.ChangeDetails on the wire: discriminator "kind" = Stage name, first (J-API-8, 7.5.1). */
@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.EXISTING_PROPERTY,
    property = "kind",
    visible = true)
@JsonSubTypes({
  @JsonSubTypes.Type(value = ParsingChangeDto.class, name = "PARSING"),
  @JsonSubTypes.Type(value = AnonymizationChangeDto.class, name = "ANONYMIZATION"),
  @JsonSubTypes.Type(value = SkillExtractionChangeDto.class, name = "SKILL_EXTRACTION"),
  @JsonSubTypes.Type(value = MatchingChangeDto.class, name = "MATCHING"),
  @JsonSubTypes.Type(value = ScoringChangeDto.class, name = "SCORING"),
  @JsonSubTypes.Type(value = JustificationChangeDto.class, name = "JUSTIFICATION")
})
@Schema(
    name = "StageChange",
    discriminatorProperty = "kind",
    oneOf = {
      ParsingChangeDto.class,
      AnonymizationChangeDto.class,
      SkillExtractionChangeDto.class,
      MatchingChangeDto.class,
      ScoringChangeDto.class,
      JustificationChangeDto.class
    },
    discriminatorMapping = {
      @DiscriminatorMapping(value = "PARSING", schema = ParsingChangeDto.class),
      @DiscriminatorMapping(value = "ANONYMIZATION", schema = AnonymizationChangeDto.class),
      @DiscriminatorMapping(value = "SKILL_EXTRACTION", schema = SkillExtractionChangeDto.class),
      @DiscriminatorMapping(value = "MATCHING", schema = MatchingChangeDto.class),
      @DiscriminatorMapping(value = "SCORING", schema = ScoringChangeDto.class),
      @DiscriminatorMapping(value = "JUSTIFICATION", schema = JustificationChangeDto.class)
    })
public sealed interface StageChangeDto
    permits ParsingChangeDto,
        AnonymizationChangeDto,
        SkillExtractionChangeDto,
        MatchingChangeDto,
        ScoringChangeDto,
        JustificationChangeDto {
  String kind();

  static StageChangeDto from(StageChange change, ChangeDetails d, StrategyLabels labels) {
    return switch (change) { // exhaustive: a new StageChange breaks the build
      case StageChange.Parsing p ->
          new ParsingChangeDto(
              "PARSING", p.method(), p.ocrConfidence(), p.presentSections(), d.pageCount());
      case StageChange.Anonymization a ->
          new AnonymizationChangeDto(
              "ANONYMIZATION",
              a.replacements(),
              d.replacementCounts() == null ? Map.of() : d.replacementCounts(),
              a.imagesRemoved());
      case StageChange.SkillExtraction s ->
          new SkillExtractionChangeDto("SKILL_EXTRACTION", s.skillNames(), s.dropped());
      case StageChange.Matching m ->
          new MatchingChangeDto(
              "MATCHING",
              m.metIds(),
              m.notMetIds(),
              d.requiredMet(),
              d.requiredPartial(),
              d.requiredTotal(),
              d.missingIds() == null ? List.of() : d.missingIds());
      case StageChange.Scoring sc ->
          new ScoringChangeDto(
              "SCORING", sc.value(), sc.strategyName(), labels.of(sc.strategyName()));
      case StageChange.Justification j -> new JustificationChangeDto("JUSTIFICATION", j.summary());
    };
  }
}
