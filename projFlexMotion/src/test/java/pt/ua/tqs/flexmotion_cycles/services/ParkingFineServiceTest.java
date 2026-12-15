package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.ParkingFineProperties;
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

@ExtendWith(MockitoExtension.class)
class ParkingFineServiceTest {

    private static final String USERNAME = "ines";
    private static final String CARD_TOKEN = "pm_card_visa";
    private static final String FINE_REF = "ch_fine";
    private static final Instant STARTED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final Instant LOCKED_AT = Instant.parse("2026-11-22T10:05:00Z");
    private static final BigDecimal FINE = new BigDecimal("20.00");
    private static final BigDecimal RECOVERY_FEE = new BigDecimal("10.00");
    private static final BigDecimal FINE_AND_RECOVERY = new BigDecimal("30.00");
    private static final BigDecimal DEPOSIT = new BigDecimal("10.00");
    private static final int MAX_TRIP_MINUTES = 90;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private DepositService depositService;

    @Mock
    private PaymentPort paymentPort;

    private ParkingFineService service;
    private PaymentMethod card;
    private Trip trip;

    @BeforeEach
    void setUp() {
        service = new ParkingFineService(paymentRepository, depositService, paymentPort,
                new GatewayCompensation(paymentPort),
                new ParkingFineProperties(FINE, RECOVERY_FEE));
        card = new PaymentMethod(USERNAME, CARD_TOKEN, "4242");
        Station central = Station.conventional("Central", new GeoPoint(40.6405, -8.6538), 20,
                10.0);
        trip = new Trip(USERNAME, new Vehicle("EB-01", VehicleType.E_BIKE, central), STARTED_AT);
        trip.start(STARTED_AT, MAX_TRIP_MINUTES);
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @Requirement("FM-30")
    void improperParkingChargesTheFineAndTheRecoveryCostToTheDepositCard() {
        depositOnCard();
        when(paymentPort.charge(CARD_TOKEN, FINE_AND_RECOVERY))
                .thenReturn(PaymentResult.approved(FINE_REF));

        service.fineImproperParking(trip, LOCKED_AT);

        Payment fine = savedPayment();
        assertThat(fine.getType()).isEqualTo(PaymentType.FINE);
        assertThat(fine.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(fine.getAmount()).isEqualByComparingTo(FINE_AND_RECOVERY);
        assertThat(fine.getGatewayRef()).isEqualTo(FINE_REF);
        assertThat(fine.getPaymentMethod()).isSameAs(card);
        assertThat(fine.getTrip()).isSameAs(trip);
        assertThat(fine.getCreatedAt()).isEqualTo(LOCKED_AT);
    }

    @Test
    @Requirement("FM-30")
    void aDeclinedFineStaysPendingUntilTheUserSettlesIt() {
        depositOnCard();
        when(paymentPort.charge(CARD_TOKEN, FINE_AND_RECOVERY))
                .thenReturn(PaymentResult.declined());

        service.fineImproperParking(trip, LOCKED_AT);

        Payment fine = savedPayment();
        assertThat(fine.getType()).isEqualTo(PaymentType.FINE);
        assertThat(fine.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(fine.getAmount()).isEqualByComparingTo(FINE_AND_RECOVERY);
    }

    @Test
    @Requirement("FM-30")
    void theFineIsChargedOnlyOncePerTrip() {
        Payment earlier = new Payment(PaymentType.FINE, FINE_AND_RECOVERY, card, trip, LOCKED_AT);
        when(paymentRepository.findByTripAndType(trip, PaymentType.FINE))
                .thenReturn(Optional.of(earlier));

        service.fineImproperParking(trip, LOCKED_AT.plusSeconds(60));

        verify(paymentPort, never()).charge(any(), any());
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-30")
    void withoutADepositTheFineGoesToTheDefaultCard() {
        when(depositService.requireDefaultCard(USERNAME)).thenReturn(card);
        when(paymentPort.charge(CARD_TOKEN, FINE_AND_RECOVERY))
                .thenReturn(PaymentResult.approved(FINE_REF));

        service.fineImproperParking(trip, LOCKED_AT);

        assertThat(savedPayment().getPaymentMethod()).isSameAs(card);
    }

    @Test
    @Requirement("FM-30")
    void aRolledBackFineIsRefunded() {
        TransactionSynchronizationManager.initSynchronization();
        depositOnCard();
        when(paymentPort.charge(CARD_TOKEN, FINE_AND_RECOVERY))
                .thenReturn(PaymentResult.approved(FINE_REF));
        service.fineImproperParking(trip, LOCKED_AT);

        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(paymentPort).refund(FINE_REF, FINE_AND_RECOVERY);
    }

    /** A trip not fined yet, with its 10.00 € deposit authorized on the card (BR16). */
    private void depositOnCard() {
        Payment deposit = new Payment(PaymentType.DEPOSIT, DEPOSIT, card, trip, STARTED_AT);
        deposit.markAuthorized("pi_deposit");
        when(paymentRepository.findByTripAndType(trip, PaymentType.FINE))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTripAndType(trip, PaymentType.DEPOSIT))
                .thenReturn(Optional.of(deposit));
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
