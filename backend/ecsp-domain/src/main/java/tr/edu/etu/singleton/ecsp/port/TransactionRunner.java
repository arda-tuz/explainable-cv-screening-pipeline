package tr.edu.etu.singleton.ecsp.port;

import java.util.function.Supplier;

/** Pattern: Adapter (Target) - PAT-07. Transaction boundary as a port; Adapter: infrastructure.tx.SpringTransactionRunner. */
public interface TransactionRunner {
  <T> T inTransaction(
      Supplier<T>
          work); // read-write; rollback on any RuntimeException, which is rethrown unchanged

  <T> T readOnly(Supplier<T> work); // read-only transaction
}
