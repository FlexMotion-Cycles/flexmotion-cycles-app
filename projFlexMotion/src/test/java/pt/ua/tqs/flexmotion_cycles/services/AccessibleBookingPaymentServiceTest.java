package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentGatewayException;

@ExtendWith(MockitoExtension.class)
class AccessibleBookingPaymentServiceTest {

    private static final Instant BOOKED_AT = Instant.parse("2026-12-09T20:00:00Z");
    private static final String USERNAME = "rui";
    private static final String CARD_TOKEN = "pm_card_visa";
    private static final BigDecimal PRICE = new BigDecimal("5.00");
    private static final long PAYMENT_ID = 7L;

    @Mock
    private PaymentPort paymentPort;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private DepositService depositService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private AccessibleBookingPaymentService service;
    private AccessibleBooking booking;
    private PaymentMethod card;

    @BeforeEach
    void setUp() {
        service = new AccessibleBookingPaymentService(paymentPort,
                new GatewayCompensation(paymentPort), paymentRepository, depositService,
                transactionManager);
        Station marginal = Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        Vehicle handbike = new Vehicle("HB-01", VehicleType.HANDBIKE, 95, marginal);
        booking = new AccessibleBooking(USERNAME, handbike, marginal, marginal,
                Instant.parse("2026-12-12T10:00:00Z"), Instant.parse("2026-12-12T11:30:00Z"),
                PRICE, BOOKED_AT, TestPassengers.passengerFor(VehicleType.HANDBIKE));
        card = new PaymentMethod(USERNAME, CARD_TOKEN, "4242");
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void chargeIsApproved() {
        when(paymentPort.charge(CARD_TOKEN, PRICE)).thenReturn(PaymentResult.approved("pi_1"));
        when(paymentRepository.save(any(Payment.class))).then(returnsFirstArg());
    }

    @Test
    @Requirement("FM-34")
    void theLinkedCardPaysTheBooking() {
        when(depositService.requireDefaultCard(USERNAME)).thenReturn(card);

        assertThat(service.requireCard(USERNAME)).isSameAs(card);
    }

    /** BR20: the fixed price is charged in full when the booking is made. */
    @Test
    @Requirement("FM-34")
    void anApprovedChargeIsCapturedForTheBooking() {
        chargeIsApproved();

        Payment payment = service.chargePrice(booking, card);

        assertThat(payment.getType()).isEqualTo(PaymentType.ACCESSIBLE_BOOKING);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(payment.getAmount()).isEqualByComparingTo(PRICE);
        assertThat(payment.getGatewayRef()).isEqualTo("pi_1");
        assertThat(payment.getPaymentMethod()).isSameAs(card);
        assertThat(payment.getAccessibleBooking()).isSameAs(booking);
        assertThat(payment.getCreatedAt()).isEqualTo(BOOKED_AT);
        verify(paymentRepository).save(payment);
    }

    /** A declined charge is not kept as owed: the booking is refused instead. */
    @Test
    @Requirement("FM-34")
    void aDeclinedChargeRefusesTheBookingAndSavesNoPayment() {
        when(paymentPort.charge(CARD_TOKEN, PRICE)).thenReturn(PaymentResult.declined());

        assertThatThrownBy(() -> service.chargePrice(booking, card))
                .isInstanceOf(PaymentDeclinedException.class);
        verify(paymentRepository, never()).save(any());
        verify(paymentPort, never()).refund(anyString(), any());
    }

    @Test
    @Requirement("FM-34")
    void aRolledBackBookingRefundsTheCharge() {
        TransactionSynchronizationManager.initSynchronization();
        chargeIsApproved();
        service.chargePrice(booking, card);

        TransactionSynchronizationManager.getSynchronizations().forEach(synchronization ->
                synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(paymentPort).refund("pi_1", PRICE);
    }

    /** BR23: the 5.00 € go back only once the cancellation is committed. */
    @Test
    @Requirement("FM-24")
    void aCancelledBookingIsRefundedOnlyAfterTheCancellationCommits() {
        Payment payment = bookingWasPaid();
        when(paymentPort.refund("pi_1", PRICE)).thenReturn(PaymentResult.approved("re_1"));
        TransactionSynchronizationManager.initSynchronization();

        service.refundAfterCommit(booking);
        verify(paymentPort, never()).refund(anyString(), any());
        completeTransaction(TransactionSynchronization.STATUS_COMMITTED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(paymentRepository).save(payment);
    }

    /** A declined refund leaves the payment CAPTURED: the dashboard shows it as pending. */
    @Test
    @Requirement("FM-24")
    void aDeclinedRefundLeavesThePaymentCaptured() {
        Payment payment = bookingWasPaid();
        when(paymentPort.refund("pi_1", PRICE)).thenReturn(PaymentResult.declined());

        refundAfterACommit();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        verify(paymentRepository, never()).save(any());
    }

    /** The cancellation is already committed, so a gateway error must not reach the caller. */
    @Test
    @Requirement("FM-24")
    void aGatewayErrorDuringTheRefundDoesNotReachTheCaller() {
        Payment payment = bookingWasPaid();
        when(paymentPort.refund("pi_1", PRICE))
                .thenThrow(new PaymentGatewayException("Gateway unreachable"));

        assertThatCode(this::refundAfterACommit).doesNotThrowAnyException();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
    }

    private Payment bookingWasPaid() {
        Payment payment = new Payment(PaymentType.ACCESSIBLE_BOOKING, PRICE, card, booking,
                BOOKED_AT);
        payment.markCaptured("pi_1");
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
        when(paymentRepository.findByAccessibleBookingAndType(booking,
                PaymentType.ACCESSIBLE_BOOKING)).thenReturn(Optional.of(payment));
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment));
        return payment;
    }

    private void refundAfterACommit() {
        TransactionSynchronizationManager.initSynchronization();
        service.refundAfterCommit(booking);
        completeTransaction(TransactionSynchronization.STATUS_COMMITTED);
    }

    private static void completeTransaction(int status) {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.afterCompletion(status));
    }
}
