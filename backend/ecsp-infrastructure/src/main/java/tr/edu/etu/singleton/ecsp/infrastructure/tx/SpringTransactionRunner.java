package tr.edu.etu.singleton.ecsp.infrastructure.tx;

import java.util.Objects;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tr.edu.etu.singleton.ecsp.port.ConcurrentUpdateException;
import tr.edu.etu.singleton.ecsp.port.TransactionRunner;

/** Pattern: Adapter (Adapter) - PAT-07. Target: port.TransactionRunner (DEC-TX); Adaptee: Spring TransactionTemplate. */
@Component
public final class SpringTransactionRunner implements TransactionRunner {
  private final TransactionTemplate write;
  private final TransactionTemplate read;

  public SpringTransactionRunner(PlatformTransactionManager transactionManager) {
    this.write =
        new TransactionTemplate(transactionManager); // PROPAGATION_REQUIRED, DB default isolation
    this.read = new TransactionTemplate(transactionManager);
    this.read.setReadOnly(true);
  }

  @Override
  public <T> T inTransaction(Supplier<T> work) {
    if (TransactionSynchronizationManager.isActualTransactionActive()
        && TransactionSynchronizationManager.isCurrentTransactionReadOnly())
      throw new IllegalStateException(
          "ERR-INVARIANT TransactionRunner: write unit inside a read-only unit"); // TX-3
    return execute(write, work);
  }

  @Override
  public <T> T readOnly(Supplier<T> work) {
    return execute(read, work);
  }

  private static <T> T execute(TransactionTemplate template, Supplier<T> work) {
    Objects.requireNonNull(work);
    try {
      return template.execute(
          status -> work.get()); // any RuntimeException rolls back and propagates
    } catch (RuntimeException e) {
      if (isOptimisticLockFailure(e))
        throw new ConcurrentUpdateException(); // DEC-DB-10; cause not chained (J-9)
      throw e;
    }
  }

  /** Commit-time failures arrive translated (JpaTransactionManager); flush-time ones as raw JPA exceptions: translate those too. */
  private static boolean isOptimisticLockFailure(RuntimeException e) {
    if (e instanceof OptimisticLockingFailureException) return true;
    DataAccessException translated =
        EntityManagerFactoryUtils.convertJpaAccessExceptionIfPossible(
            e); // spring-orm, no jakarta import
    return translated instanceof OptimisticLockingFailureException;
  }
}
