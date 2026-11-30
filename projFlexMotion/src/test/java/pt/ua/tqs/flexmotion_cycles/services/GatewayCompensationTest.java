package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;

@ExtendWith(MockitoExtension.class)
class GatewayCompensationTest {

    private static final BigDecimal AMOUNT = new BigDecimal("4.00");

    @Mock
    private PaymentPort paymentPort;

    private GatewayCompensation compensation;

    @BeforeEach
    void setUp() {
        compensation = new GatewayCompensation(paymentPort);
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @Requirement("FM-33")
    void aRollbackReleasesTheAuthorization() {
        TransactionSynchronizationManager.initSynchronization();
        compensation.releaseIfRolledBack("pi_1");

        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(paymentPort).release("pi_1");
    }

    @Test
    @Requirement("FM-33")
    void aRollbackRefundsTheCharge() {
        TransactionSynchronizationManager.initSynchronization();
        compensation.refundIfRolledBack("ch_1", AMOUNT);

        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(paymentPort).refund("ch_1", AMOUNT);
    }

    @Test
    @Requirement("FM-33")
    void aCommitKeepsTheGatewayOperations() {
        TransactionSynchronizationManager.initSynchronization();
        compensation.releaseIfRolledBack("pi_1");
        compensation.refundIfRolledBack("ch_1", AMOUNT);

        completeTransaction(TransactionSynchronization.STATUS_COMMITTED);

        verifyNoInteractions(paymentPort);
    }

    @Test
    @Requirement("FM-33")
    void outsideATransactionNothingIsRegistered() {
        compensation.releaseIfRolledBack("pi_1");
        compensation.refundIfRolledBack("ch_1", AMOUNT);

        assertThat(TransactionSynchronizationManager.isSynchronizationActive()).isFalse();
        verifyNoInteractions(paymentPort);
    }

    /** Simulates the end of the surrounding transaction, as Spring does after commit/rollback. */
    private static void completeTransaction(int status) {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.afterCompletion(status));
    }
}
