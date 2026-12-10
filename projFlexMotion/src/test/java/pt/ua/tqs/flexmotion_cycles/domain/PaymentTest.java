package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;

class PaymentTest {

    private static final BigDecimal DEPOSIT = new BigDecimal("10.00");
    private static final Instant CREATED_AT = Instant.parse("2026-11-22T10:00:00Z");

    private PaymentMethod card;
    private Trip trip;

    @BeforeEach
    void setUp() {
        card = new PaymentMethod("ines", "pm_token_123", "4242");
        Station central = Station.conventional("Central", new GeoPoint(40.6405, -8.6538), 10, 10.0);
        trip = new Trip("ines", new Vehicle("EB-01", VehicleType.E_BIKE, central), CREATED_AT);
    }

    private Payment deposit() {
        return new Payment(PaymentType.DEPOSIT, DEPOSIT, card, trip, CREATED_AT);
    }

    @Test
    @Requirement("FM-32")
    void aNewPaymentIsPendingOnTheCardAndTrip() {
        Payment payment = deposit();

        assertThat(payment.getType()).isEqualTo(PaymentType.DEPOSIT);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getAmount()).isEqualByComparingTo("10.00");
        assertThat(payment.getPaymentMethod()).isSameAs(card);
        assertThat(payment.getTrip()).isSameAs(trip);
        assertThat(payment.getGatewayRef()).isNull();
        assertThat(payment.getCreatedAt()).isEqualTo(CREATED_AT);
    }

    @Test
    @Requirement("FM-32")
    void anApprovedDepositAuthorizationKeepsTheGatewayReference() {
        Payment payment = deposit();

        payment.markAuthorized("pi_123");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
        assertThat(payment.getGatewayRef()).isEqualTo("pi_123");
    }

    @Test
    @Requirement("FM-32")
    void aDeclinedDepositAuthorizationIsDeclined() {
        Payment payment = deposit();

        payment.markDeclined();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DECLINED);
    }

    @Test
    @Requirement("FM-32")
    void anAuthorizedPaymentCanBeReleasedOrCaptured() {
        Payment released = deposit();
        released.markAuthorized("pi_1");
        released.markReleased();

        Payment captured = deposit();
        captured.markAuthorized("pi_2");
        captured.markCaptured("pi_2");

        assertThat(released.getStatus()).isEqualTo(PaymentStatus.RELEASED);
        assertThat(captured.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
    }

    @Test
    @Requirement("FM-32")
    void aCapturedPaymentCanBeRefunded() {
        Payment payment = deposit();
        payment.markCaptured("pi_123");

        payment.markRefunded();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @ParameterizedTest(name = "{0} cannot be {1}")
    @Requirement("FM-32")
    @CsvSource({
        "PENDING, RELEASED",
        "PENDING, REFUNDED",
        "AUTHORIZED, DECLINED",
        "AUTHORIZED, REFUNDED",
        "DECLINED, AUTHORIZED",
        "RELEASED, CAPTURED",
        "REFUNDED, CAPTURED"
    })
    void rejectsInvalidTransitions(PaymentStatus from, PaymentStatus to) {
        Payment payment = paymentIn(from);

        assertThatThrownBy(() -> moveTo(payment, to)).isInstanceOf(IllegalStateException.class);
        assertThat(payment.getStatus()).isEqualTo(from);
    }

    @ParameterizedTest
    @Requirement("FM-32")
    @ValueSource(strings = {"0.00", "-0.01"})
    void refusesAnAmountThatIsNotPositive(String amount) {
        BigDecimal value = new BigDecimal(amount);

        assertThatThrownBy(() -> new Payment(PaymentType.DEPOSIT, value, card, trip, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("FM-32")
    void refusesAPaymentWithoutACard() {
        assertThatThrownBy(() -> new Payment(PaymentType.DEPOSIT, DEPOSIT, null, trip, CREATED_AT))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @Requirement("FM-32")
    void refusesAnAuthorizationWithoutAGatewayReference() {
        Payment payment = deposit();

        assertThatThrownBy(() -> payment.markAuthorized(" "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    @Requirement("FM-33")
    void aDeclinedPaymentIsSettledByANewChargeOnTheGivenCard() {
        Payment payment = deposit();
        payment.markDeclined();
        PaymentMethod defaultCard = new PaymentMethod("ines", "pm_token_456", "4444");

        payment.markSettled("pi_settle", defaultCard);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(payment.getGatewayRef()).isEqualTo("pi_settle");
        assertThat(payment.getPaymentMethod()).isSameAs(defaultCard);
    }

    @ParameterizedTest
    @Requirement("FM-33")
    @EnumSource(value = PaymentStatus.class, names = "DECLINED", mode = EnumSource.Mode.EXCLUDE)
    void onlyADeclinedPaymentCanBeSettled(PaymentStatus status) {
        Payment payment = paymentIn(status);

        assertThatThrownBy(() -> payment.markSettled("pi_settle", card))
                .isInstanceOf(IllegalStateException.class);
        assertThat(payment.getStatus()).isEqualTo(status);
    }

    @Test
    @Requirement("FM-33")
    void refusesASettlementWithoutAGatewayReferenceOrACard() {
        Payment payment = deposit();
        payment.markDeclined();

        assertThatThrownBy(() -> payment.markSettled(" ", card))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> payment.markSettled("pi_settle", null))
                .isInstanceOf(NullPointerException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DECLINED);
    }

    @ParameterizedTest
    @Requirement("FM-33")
    @ValueSource(strings = {"0.01", "9.99", "10.00"})
    void anAuthorizedDepositIsCapturedUpToItsAmount(String captured) {
        Payment payment = deposit();
        payment.markAuthorized("pi_1");

        payment.markCaptured("pi_1", new BigDecimal(captured));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(payment.getAmount()).isEqualByComparingTo(captured);
    }

    @ParameterizedTest
    @Requirement("FM-33")
    @ValueSource(strings = {"10.01", "0.00", "-0.01"})
    void refusesACaptureAboveTheAuthorizedAmountOrNotPositive(String captured) {
        Payment payment = deposit();
        payment.markAuthorized("pi_1");
        BigDecimal amount = new BigDecimal(captured);

        assertThatThrownBy(() -> payment.markCaptured("pi_1", amount))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
        assertThat(payment.getAmount()).isEqualByComparingTo(DEPOSIT);
    }

    @Test
    @Requirement("FM-33")
    void onlyAnAuthorizedPaymentCanBeCapturedForAnAmount() {
        Payment payment = deposit();

        assertThatThrownBy(() -> payment.markCaptured("pi_1", DEPOSIT))
                .isInstanceOf(IllegalStateException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    private Payment paymentIn(PaymentStatus status) {
        Payment payment = deposit();
        switch (status) {
            case PENDING -> { }
            case AUTHORIZED -> payment.markAuthorized("pi_1");
            case DECLINED -> payment.markDeclined();
            case CAPTURED -> payment.markCaptured("pi_1");
            case RELEASED -> {
                payment.markAuthorized("pi_1");
                payment.markReleased();
            }
            case REFUNDED -> {
                payment.markCaptured("pi_1");
                payment.markRefunded();
            }
        }
        return payment;
    }

    @Test
    @Requirement("FM-34")
    void anAccessibleBookingPaymentIsPendingOnTheCardAndBooking() {
        Station marginal = Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        AccessibleBooking booking = new AccessibleBooking("ines",
                new Vehicle("HB-01", VehicleType.HANDBIKE, marginal), marginal, marginal,
                Instant.parse("2026-12-12T10:00:00Z"), Instant.parse("2026-12-12T11:30:00Z"),
                new BigDecimal("5.00"), CREATED_AT,
                TestPassengers.passengerFor(VehicleType.HANDBIKE));

        Payment payment = new Payment(PaymentType.ACCESSIBLE_BOOKING, booking.getPrice(), card,
                booking, CREATED_AT);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getAccessibleBooking()).isSameAs(booking);
        assertThat(payment.getTrip()).isNull();
        assertThat(payment.getReservation()).isNull();
    }

    private static void moveTo(Payment payment, PaymentStatus status) {
        switch (status) {
            case AUTHORIZED -> payment.markAuthorized("pi_2");
            case CAPTURED -> payment.markCaptured("pi_2");
            case DECLINED -> payment.markDeclined();
            case RELEASED -> payment.markReleased();
            case REFUNDED -> payment.markRefunded();
            case PENDING -> throw new IllegalArgumentException("No transition back to PENDING");
        }
    }
}
