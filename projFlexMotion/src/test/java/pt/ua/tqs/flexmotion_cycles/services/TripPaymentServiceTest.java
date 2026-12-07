package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;

@ExtendWith(MockitoExtension.class)
class TripPaymentServiceTest {

    private static final String USERNAME = "ines";
    private static final String CARD_TOKEN = "pm_card_visa";
    private static final String DEPOSIT_REF = "pi_deposit";
    private static final Instant STARTED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final Instant ENDED_AT = Instant.parse("2026-11-22T10:20:00Z");
    private static final BigDecimal DEPOSIT = new BigDecimal("10.00");
    private static final BigDecimal UNLOCK_FEE = new BigDecimal("1.00");
    private static final BigDecimal TOTAL = new BigDecimal("4.00");
    private static final int MAX_TRIP_MINUTES = 90;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private DepositService depositService;

    @Mock
    private PaymentPort paymentPort;

    private TripPaymentService service;
    private PaymentMethod card;
    private Station central;

    @BeforeEach
    void setUp() {
        service = new TripPaymentService(paymentRepository, depositService, paymentPort,
                new GatewayCompensation(paymentPort));
        card = new PaymentMethod(USERNAME, CARD_TOKEN, "4242");
        central = Station.conventional("Central", new GeoPoint(40.6405, -8.6538), 10, 10.0);
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @Requirement("FM-33")
    void anAcceptedChargePaysTheTripAndReleasesTheDeposit() {
        Trip trip = endedTripCosting(TOTAL);
        Payment deposit = heldDepositOf(trip);
        when(paymentPort.charge(CARD_TOKEN, TOTAL)).thenReturn(PaymentResult.approved("ch_1"));
        when(paymentPort.release(DEPOSIT_REF)).thenReturn(PaymentResult.approved(DEPOSIT_REF));

        service.chargeTrip(trip);

        Payment payment = savedPayment();
        assertThat(payment.getType()).isEqualTo(PaymentType.TRIP);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(payment.getAmount()).isEqualByComparingTo(TOTAL);
        assertThat(payment.getGatewayRef()).isEqualTo("ch_1");
        assertThat(payment.getPaymentMethod()).isSameAs(card);
        assertThat(payment.getTrip()).isSameAs(trip);
        assertThat(payment.getCreatedAt()).isEqualTo(ENDED_AT);
        assertThat(deposit.getStatus()).isEqualTo(PaymentStatus.RELEASED);
        verify(paymentPort, never()).capture(any(), any());
    }

    @ParameterizedTest(name = "total {0} is fully covered by the deposit")
    @Requirement("FM-33")
    @ValueSource(strings = {"4.00", "9.99", "10.00"})
    void aDeclinedChargeUpToTheDepositIsFullyCoveredByIt(BigDecimal total) {
        Trip trip = endedTripCosting(total);
        Payment deposit = heldDepositOf(trip);
        when(paymentPort.charge(CARD_TOKEN, total)).thenReturn(PaymentResult.declined());
        when(paymentPort.capture(DEPOSIT_REF, total)).thenReturn(PaymentResult.approved(DEPOSIT_REF));

        service.chargeTrip(trip);

        assertThat(deposit.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(deposit.getAmount()).isEqualByComparingTo(total);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-33")
    void aDeclinedChargeAboveTheDepositLeavesOnlyTheRemainderPending() {
        BigDecimal total = new BigDecimal("10.01");
        Trip trip = endedTripCosting(total);
        Payment deposit = heldDepositOf(trip);
        when(paymentPort.charge(CARD_TOKEN, total)).thenReturn(PaymentResult.declined());
        when(paymentPort.capture(DEPOSIT_REF, DEPOSIT))
                .thenReturn(PaymentResult.approved(DEPOSIT_REF));

        service.chargeTrip(trip);

        assertThat(deposit.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(deposit.getAmount()).isEqualByComparingTo(DEPOSIT);
        Payment pending = savedPayment();
        assertThat(pending.getType()).isEqualTo(PaymentType.TRIP);
        assertThat(pending.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(pending.getAmount()).isEqualByComparingTo("0.01");
        assertThat(pending.getPaymentMethod()).isSameAs(card);
        assertThat(pending.getTrip()).isSameAs(trip);
    }

    @Test
    @Requirement("FM-33")
    void aDeclinedDepositCaptureLeavesTheWholeTotalPending() {
        Trip trip = endedTripCosting(TOTAL);
        Payment deposit = heldDepositOf(trip);
        when(paymentPort.charge(CARD_TOKEN, TOTAL)).thenReturn(PaymentResult.declined());
        when(paymentPort.capture(DEPOSIT_REF, TOTAL)).thenReturn(PaymentResult.declined());

        service.chargeTrip(trip);

        assertThat(deposit.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
        Payment pending = savedPayment();
        assertThat(pending.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(pending.getAmount()).isEqualByComparingTo(TOTAL);
    }

    @Test
    @Requirement("FM-33")
    void withoutAHeldDepositTheDefaultCardIsChargedAndADeclineLeavesTheTotalPending() {
        Trip trip = endedTripCosting(TOTAL);
        when(paymentRepository.findByTripAndType(trip, PaymentType.DEPOSIT))
                .thenReturn(Optional.empty());
        when(depositService.requireDefaultCard(USERNAME)).thenReturn(card);
        when(paymentPort.charge(CARD_TOKEN, TOTAL)).thenReturn(PaymentResult.declined());

        service.chargeTrip(trip);

        Payment pending = savedPayment();
        assertThat(pending.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(pending.getAmount()).isEqualByComparingTo(TOTAL);
        verify(paymentPort, never()).capture(any(), any());
    }

    @Test
    @Requirement("FM-33")
    void aRolledBackTripEndRefundsTheCharge() {
        TransactionSynchronizationManager.initSynchronization();
        Trip trip = endedTripCosting(TOTAL);
        heldDepositOf(trip);
        when(paymentPort.charge(CARD_TOKEN, TOTAL)).thenReturn(PaymentResult.approved("ch_1"));
        when(paymentPort.release(DEPOSIT_REF)).thenReturn(PaymentResult.approved(DEPOSIT_REF));
        service.chargeTrip(trip);

        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(paymentPort).refund("ch_1", TOTAL);
    }

    @Test
    @Requirement("FM-33")
    void aRolledBackTripEndRefundsTheCapturedDeposit() {
        TransactionSynchronizationManager.initSynchronization();
        Trip trip = endedTripCosting(TOTAL);
        heldDepositOf(trip);
        when(paymentPort.charge(CARD_TOKEN, TOTAL)).thenReturn(PaymentResult.declined());
        when(paymentPort.capture(DEPOSIT_REF, TOTAL)).thenReturn(PaymentResult.approved(DEPOSIT_REF));
        service.chargeTrip(trip);

        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(paymentPort).refund(DEPOSIT_REF, TOTAL);
    }

    /** A trip that ran from STARTED_AT to ENDED_AT at Central and cost the given total. */
    private Trip endedTripCosting(BigDecimal total) {
        Trip trip = new Trip(USERNAME, new Vehicle("EB-01", VehicleType.E_BIKE, central),
                STARTED_AT);
        trip.start(STARTED_AT, MAX_TRIP_MINUTES);
        trip.end(ENDED_AT, central, new TripCost(UNLOCK_FEE, 0, 0, total.subtract(UNLOCK_FEE),
                BigDecimal.ZERO, BigDecimal.ZERO, total));
        return trip;
    }

    /** The 10.00 € deposit authorized on the card for the trip (BR16). */
    private Payment heldDepositOf(Trip trip) {
        Payment deposit = new Payment(PaymentType.DEPOSIT, DEPOSIT, card, trip, STARTED_AT);
        deposit.markAuthorized(DEPOSIT_REF);
        when(paymentRepository.findByTripAndType(trip, PaymentType.DEPOSIT))
                .thenReturn(Optional.of(deposit));
        return deposit;
    }

    private Payment savedPayment() {
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(saved.capture());
        return saved.getValue();
    }

    /** Simulates the end of the surrounding transaction, as Spring does after commit/rollback. */
    private static void completeTransaction(int status) {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.afterCompletion(status));
    }
}
