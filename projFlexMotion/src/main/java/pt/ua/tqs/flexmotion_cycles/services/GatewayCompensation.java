package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;

/**
 * Undoes a gateway operation when the surrounding transaction rolls back, so no money stays
 * reserved or charged for a change that was never saved. Outside a transaction it does nothing.
 */
@Component
public class GatewayCompensation {

    private final PaymentPort paymentPort;

    public GatewayCompensation(PaymentPort paymentPort) {
        this.paymentPort = paymentPort;
    }

    /** Frees an authorization (e.g. the deposit, BR16) if the transaction rolls back. */
    public void releaseIfRolledBack(String gatewayRef) {
        onRollback(() -> paymentPort.release(gatewayRef));
    }

    /** Gives back a charge if the transaction rolls back, so it is never taken twice. */
    public void refundIfRolledBack(String gatewayRef, BigDecimal amount) {
        onRollback(() -> paymentPort.refund(gatewayRef, amount));
    }

    /**
     * Runs a gateway operation only once the surrounding transaction has committed, so money is
     * never given back for a change that was rolled back (the refund of BR23).
     */
    public void afterCommit(Runnable operation) {
        onCompletion(TransactionSynchronization.STATUS_COMMITTED, operation);
    }

    private static void onRollback(Runnable compensation) {
        onCompletion(TransactionSynchronization.STATUS_ROLLED_BACK, compensation);
    }

    private static void onCompletion(int expectedStatus, Runnable operation) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == expectedStatus) {
                    operation.run();
                }
            }
        });
    }
}
