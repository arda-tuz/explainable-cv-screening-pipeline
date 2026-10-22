package tr.edu.etu.singleton.ecsp.posting;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.util.List;

public record AssignedRequirements(List<Requirement> requirements, int lastRequirementNumber) {
  public AssignedRequirements {
    requirements =
        listCopy(requirements, JobPosting.MAX_REQUIREMENTS, "AssignedRequirements.requirements");
    atLeast(lastRequirementNumber, 0, "AssignedRequirements.lastRequirementNumber");
  }
}
