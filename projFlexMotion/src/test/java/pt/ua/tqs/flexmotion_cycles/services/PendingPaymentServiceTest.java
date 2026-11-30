package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PendingPaymentException;

@ExtendWith(MockitoExtension.class)
class PendingPaymentServiceTest {

    private static final String USERNAME = "ines";
    private static final String CARD_TOKEN = "pm_card_visa";
    private static final Long PAYMENT_ID = 7L;
    private static final BigDecimal PENDING_AMOUNT = new BigDecimal("0.15");
    private static final Instant ENDED_AT = Instant.parse("2026-11-22T11:00:01Z");

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private DepositService depositService;

    @Mock
    private PaymentPort paymentPort;

    private PendingPaymentService service;

    @BeforeEach
    void setUp() {
        service = new PendingPaymentService(paymentRepository, depositService, paymentPort,
                new GatewayCompensation(paymentPort));
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @Requirement("FM-33")
    void aUserWithAPendingPaymentIsRefused() {
        when(paymentRepository.existsByStatusAndPaymentMethodUsername(PaymentStatus.DECLINED,
                USERNAME)).thenReturn(true);

        assertThatThrownBy(() -> service.requireNoPendingPayment(USERNAME))
                .isInstanceOf(PendingPaymentException.class);
    }

    @Test
    @Requirement("FM-33")
    void aUserWithoutPendingPaymentsIsAllowed() {
        when(paymentRepository.existsByStatusAndPaymentMethodUsername(PaymentStatus.DECLINED,
                USERNAME)).thenReturn(false);

        assertThatCode(() -> service.requireNoPendingPayment(USERNAME)).doesNotThrowAnyException();
    }

    @Test
    @Requirement("FM-33")
    void listsTheUsersPendingPaymentsOldestFirst() {
        List<Payment> pending = List.of(pendingPayment());
        when(paymentRepository.findByStatusAndPaymentMethodUsernameOrderByCreatedAtAsc(
                PaymentStatus.DECLINED, USERNAME)).thenReturn(pending);

        assertThat(service.pendingOf(USERNAME)).isEqualTo(pending);
    }

    @Test
    @Requirement("FM-33")
    void anAcceptedSettlementPaysThePendingPaymentWithTheDefaultCard() {
        Payment payment = pendingPaymentFound();
        PaymentMethod defaultCard = defaultCardLinked();
        when(paymentPort.charge(CARD_TOKEN, PENDING_AMOUNT))
                .thenReturn(PaymentResult.approved("ch_settle"));
        when(paymentRepository.save(payment)).thenReturn(payment);

        Payment settled = service.settle(USERNAME, PAYMENT_ID);

        assertThat(settled.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(settled.getGatewayRef()).isEqualTo("ch_settle");
        assertThat(settled.getPaymentMethod()).isSameAs(defaultCard);
    }

    @Test
    @Requirement("FM-33")
    void aDeclinedSettlementKeepsThePaymentPending() {
        Payment payment = pendingPaymentFound();
        defaultCardLinked();
        when(paymentPort.charge(CARD_TOKEN, PENDING_AMOUNT)).thenReturn(PaymentResult.declined());

        assertThatThrownBy(() -> service.settle(USERNAME, PAYMENT_ID))
                .isInstanceOf(PaymentDeclinedException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-33")
    void anotherUsersOrUnknownPaymentIsNotFound() {
        when(paymentRepository.findByIdAndPaymentMethodUsername(PAYMENT_ID, USERNAME))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.settle(USERNAME, PAYMENT_ID))
                .isInstanceOf(PaymentNotFoundException.class);
        verifyNoInteractions(paymentPort);
    }

    @Test
    @Requirement("FM-33")
    void aPaymentThatIsNotPendingIsNotFound() {
        Payment paid = pendingPayment();
        paid.markSettled("ch_earlier", paid.getPaymentMethod());
        when(paymentRepository.findByIdAndPaymentMethodUsername(PAYMENT_ID, USERNAME))
                .thenReturn(Optional.of(paid));

        assertThatThrownBy(() -> service.settle(USERNAME, PAYMENT_ID))
                .isInstanceOf(PaymentNotFoundException.class);
        verifyNoInteractions(paymentPort);
    }

    @Test
    @Requirement("FM-33")
    void aRolledBackSettlementRefundsTheCharge() {
        TransactionSynchronizationManager.initSynchronization();
        Payment payment = pendingPaymentFound();
        defaultCardLinked();
        when(paymentPort.charge(CARD_TOKEN, PENDING_AMOUNT))
                .thenReturn(PaymentResult.approved("ch_settle"));
        when(paymentRepository.save(payment)).thenReturn(payment);
        service.settle(USERNAME, PAYMENT_ID);

        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(paymentPort).refund("ch_settle", PENDING_AMOUNT);
    }

    /** The 0.15 € left pending by a declined trip payment (BR8, BR16). */
    private Payment pendingPayment() {
        Station central = Station.conventional("Central", new GeoPoint(40.6405, -8.6538), 10, 10.0);
        Trip trip = new Trip(USERNAME, new Vehicle("EB-01", VehicleType.E_BIKE, central), ENDED_AT);
        PaymentMethod card = new PaymentMethod(USERNAME, CARD_TOKEN, "4242");
        Payment payment = new Payment(PaymentType.TRIP, PENDING_AMOUNT, card, trip, ENDED_AT);
        payment.markDeclined();
        return payment;
    }

    private Payment pendingPaymentFound() {
        Payment payment = pendingPayment();
        when(paymentRepository.findByIdAndPaymentMethodUsername(PAYMENT_ID, USERNAME))
                .thenReturn(Optional.of(payment));
        return payment;
    }

    private PaymentMethod defaultCardLinked() {
        PaymentMethod card = new PaymentMethod(USERNAME, CARD_TOKEN, "4242");
        when(depositService.requireDefaultCard(USERNAME)).thenReturn(card);
        return card;
    }

    /** Simulates the end of the surrounding transaction, as Spring does after commit/rollback. */
    private static void completeTransaction(int status) {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.afterCompletion(status));
    }
}
