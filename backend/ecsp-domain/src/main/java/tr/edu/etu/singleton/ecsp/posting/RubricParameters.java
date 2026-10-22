package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;
import java.util.Optional;

/** Used by LLM_RUBRIC. Criteria order is the order sent to the judge (fixed order, 11.10). */
public record RubricParameters(List<RubricCriterion> criteria) implements StrategyParameters {
  public static final String TYPE = "RUBRIC";
  public static final int MAX_CRITERIA = 10;
  public static final RubricParameters DEFAULT =
      new RubricParameters(
          List.of(
              new RubricCriterion(
                  "required_skills",
                  "Required skills",
                  "How completely the REQUIRED requirements are satisfied, based on the match"
                      + " results.",
                  40),
              new RubricCriterion(
                  "experience_depth",
                  "Depth of relevant experience",
                  "Amount and level of responsibility of relevant work, compared with the posting's"
                      + " minimum years.",
                  25),
              new RubricCriterion(
                  "relevant_projects",
                  "Relevant projects",
                  "Projects or described work outcomes related to the posting's core needs.",
                  20),
              new RubricCriterion(
                  "preferred_skills",
                  "Preferred skills",
                  "How many PREFERRED requirements are satisfied, based on the match results.",
                  15)));

  public RubricParameters {
    criteria =
        listCopy(
            criteria,
            MAX_CRITERIA,
            "RubricParameters.criteria"); // empty is legal: ERR-RUBRIC-EMPTY explains it
  }

  @Override
  public String type() {
    return TYPE;
  }

  public int sum() {
    return criteria.stream().mapToInt(RubricCriterion::weightPct).sum();
  }

  public List<String> keys() {
    return criteria.stream().map(RubricCriterion::key).toList();
  }

  public Optional<RubricCriterion> criterion(String key) {
    return criteria.stream().filter(c -> c.key().equals(key)).findFirst();
  }
}
