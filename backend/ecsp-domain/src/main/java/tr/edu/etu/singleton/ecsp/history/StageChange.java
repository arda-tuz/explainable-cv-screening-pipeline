package tr.edu.etu.singleton.ecsp.history;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** What one stage changed: difference between the snapshot before it and the snapshot before the next stage (UC-04 step 3). */
public sealed interface StageChange {
  Stage stage();

  record Parsing(
      ExtractionMethod method,
      Double ocrConfidence /* nullable */,
      List<SectionType> presentSections)
      implements StageChange {
    public Parsing {
      notNull(method, "StageChange.Parsing.method");
      inRangeOrNull(ocrConfidence, 0.0, 100.0, "StageChange.Parsing.ocrConfidence");
      presentSections =
          listCopy(
              presentSections, SectionType.values().length, "StageChange.Parsing.presentSections");
    }

    @Override
    public Stage stage() {
      return Stage.PARSING;
    }
  }

  record Anonymization(int replacements, int imagesRemoved) implements StageChange {
    public Anonymization {
      atLeast(replacements, 0, "StageChange.Anonymization.replacements");
      atLeast(imagesRemoved, 0, "StageChange.Anonymization.imagesRemoved");
    }

    @Override
    public Stage stage() {
      return Stage.ANONYMIZATION;
    }
  }

  record SkillExtraction(List<String> skillNames, int dropped) implements StageChange {
    public SkillExtraction {
      skillNames = listCopy(skillNames, 40, "StageChange.SkillExtraction.skillNames");
      atLeast(dropped, 0, "StageChange.SkillExtraction.dropped");
    }

    @Override
    public Stage stage() {
      return Stage.SKILL_EXTRACTION;
    }

    @Override
    public String toString() {
      return "StageChange.SkillExtraction[skills="
          + skillNames.size()
          + ", dropped="
          + dropped
          + "]";
    }
  }

  record Matching(List<String> metIds, List<String> notMetIds) implements StageChange {
    public Matching {
      metIds = listCopy(metIds, 30, "StageChange.Matching.metIds");
      notMetIds = listCopy(notMetIds, 30, "StageChange.Matching.notMetIds");
    }

    @Override
    public Stage stage() {
      return Stage.MATCHING;
    }
  }

  record Scoring(double value, String strategyName) implements StageChange {
    public Scoring {
      inRange(value, 0.0, 100.0, "StageChange.Scoring.value");
      notNull(strategyName, "StageChange.Scoring.strategyName");
    }

    @Override
    public Stage stage() {
      return Stage.SCORING;
    }
  }

  record Justification(String summary) implements StageChange {
    public Justification {
      notNull(summary, "StageChange.Justification.summary");
    }

    @Override
    public Stage stage() {
      return Stage.JUSTIFICATION;
    }

    @Override
    public String toString() {
      return "StageChange.Justification[" + summary.length() + " chars]";
    }
  }
}
