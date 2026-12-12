package sciens.cyrodracs.expression;

import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Simulates a read-only transaction on the test thread, for unit tests of the runner. */
final class ReadOnlyTx {
    private ReadOnlyTx() {}

    static void begin() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
    }

    static void end() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
    }
}
