package tr.edu.etu.singleton.ecsp.application.job;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.application.JobView;
import tr.edu.etu.singleton.ecsp.kernel.JobId;
import tr.edu.etu.singleton.ecsp.kernel.JobStatus;
import tr.edu.etu.singleton.ecsp.kernel.JobType;
import tr.edu.etu.singleton.ecsp.kernel.PostingId;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;

/**
 * Transaction boundary for job bookkeeping (DEC-APP-07): every write in tx.inTransaction, every read in tx.readOnly.
 * Not a pattern participant (Decorator form, deliberately not counted: it adds no ECSP force beyond the unit boundary).
 * Built once by EcspAssembly around JpaJobRepository; passed to ScreeningJobRunner and RestartRecovery.
 */
public final class TransactionalJobRepository implements JobRepository {
  private final JobRepository inner;
  private final TransactionRunner tx;

  public TransactionalJobRepository(JobRepository inner, TransactionRunner tx) {
    this.inner = Objects.requireNonNull(inner);
    this.tx = Objects.requireNonNull(tx);
  }

  @Override
  public JobId create(JobType type, PostingId posting, List<JobItemRow> items) {
    return tx.inTransaction(() -> inner.create(type, posting, items));
  }

  @Override
  public void markRunning(JobId id) {
    tx.inTransaction(
        () -> {
          inner.markRunning(id);
          return null;
        });
  }

  @Override
  public void recordItem(JobId id, ItemOutcome outcome) {
    tx.inTransaction(
        () -> {
          inner.recordItem(id, outcome);
          return null;
        });
  }

  @Override
  public void skipRemaining(JobId id, List<JobItemRow> rows, String errorCode) {
    tx.inTransaction(
        () -> {
          inner.skipRemaining(id, rows, errorCode);
          return null;
        });
  }

  @Override
  public void finish(JobId id, JobStatus status) {
    tx.inTransaction(
        () -> {
          inner.finish(id, status);
          return null;
        });
  }

  @Override
  public JobView view(JobId id) {
    return tx.readOnly(() -> inner.view(id));
  }

  @Override
  public List<JobId> unfinished() {
    return tx.readOnly(inner::unfinished);
  }

  @Override
  public List<JobItemRow> pendingItems(JobId id) {
    return tx.readOnly(() -> inner.pendingItems(id));
  }

  @Override
  public Optional<JobId> activeJobOf(PostingId posting) {
    return tx.readOnly(() -> inner.activeJobOf(posting));
  }
}
