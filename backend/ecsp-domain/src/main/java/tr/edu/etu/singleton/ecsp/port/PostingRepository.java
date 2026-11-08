package tr.edu.etu.singleton.ecsp.port;

import java.util.List;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;

/** Pattern: Adapter (Target) - PAT-07 */
public interface PostingRepository {
  /** NEXT VALUE FOR posting_seq (DEC-DB-04); never reused, also when the caller does not save. */
  PostingId nextId();

  /**
   * Insert when no row with posting.id() exists, else update title, description, minYearsExperience, strategy (name + JSON),
   * lastRequirementNumber, updatedAt and replace the requirement rows as a set (14.7.1). createdAt is never updated.
   * A concurrent update of the same posting surfaces at commit as ConcurrentUpdateException (DEC-DB-10).
   */
  void save(JobPosting posting);

  Optional<JobPosting> find(PostingId id);

  /** Every posting, ascending id. */
  List<JobPosting> findAll();
}
