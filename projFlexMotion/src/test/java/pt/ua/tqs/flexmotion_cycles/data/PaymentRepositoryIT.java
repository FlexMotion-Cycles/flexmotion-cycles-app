package pt.ua.tqs.flexmotion_cycles.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class PaymentRepositoryIT {

    private static final Instant REQUESTED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final BigDecimal DEPOSIT = new BigDecimal("10.00");
    private static final BigDecimal PENDING_REMAINDER = new BigDecimal("0.15");
    private static final BigDecimal RESERVATION_FEE = new BigDecimal("0.50");
    private static final Duration HOLD = Duration.ofMinutes(15);

    private final PaymentRepository paymentRepository;
    private final TestEntityManager entityManager;

    private Station central;

    @Autowired
    PaymentRepositoryIT(PaymentRepository paymentRepository, TestEntityManager entityManager) {
        this.paymentRepository = paymentRepository;
        this.entityManager = entityManager;
    }

    @BeforeEach
    void setUp() {
        central = entityManager.persist(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
    }

    @Test
    @Requirement("FM-32")
    void findsTheDepositOfTheUsersTripOnTheVehicle() {
        Payment deposit = persistDeposit("ines", "EB-01", PaymentStatus.AUTHORIZED);
        persistDeposit("rui", "EB-02", PaymentStatus.AUTHORIZED);
        entityManager.clear();

        assertThat(paymentRepository.findByTypeAndTripUsernameAndTripVehicleCode(
                PaymentType.DEPOSIT, "ines", "EB-01"))
                .hasValueSatisfying(found -> {
                    assertThat(found.getId()).isEqualTo(deposit.getId());
                    assertThat(found.getAmount()).isEqualByComparingTo(DEPOSIT);
                    assertThat(found.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
                });
        assertThat(paymentRepository.findByTypeAndTripUsernameAndTripVehicleCode(
                PaymentType.DEPOSIT, "ines", "EB-02")).isEmpty();
    }

    @Test
    @Requirement("FM-32")
    void tellsWhetherTheUserHasADepositStillHeld() {
        persistDeposit("ines", "EB-01", PaymentStatus.DECLINED);
        persistDeposit("rui", "EB-02", PaymentStatus.AUTHORIZED);

        assertThat(paymentRepository.existsByTypeAndStatusAndTripUsername(
                PaymentType.DEPOSIT, PaymentStatus.AUTHORIZED, "ines")).isFalse();
        assertThat(paymentRepository.existsByTypeAndStatusAndTripUsername(
                PaymentType.DEPOSIT, PaymentStatus.AUTHORIZED, "rui")).isTrue();
    }

    @Test
    @Requirement("FM-33")
    void findsThePaymentOfATypeForAGivenTrip() {
        Payment deposit = persistDeposit("ines", "EB-01", PaymentStatus.AUTHORIZED);
        persistDeposit("ines", "EB-02", PaymentStatus.AUTHORIZED);
        entityManager.clear();
        Trip trip = entityManager.find(Trip.class, deposit.getTrip().getId());

        assertThat(paymentRepository.findByTripAndType(trip, PaymentType.DEPOSIT))
                .hasValueSatisfying(found -> assertThat(found.getId()).isEqualTo(deposit.getId()));
        assertThat(paymentRepository.findByTripAndType(trip, PaymentType.TRIP)).isEmpty();
    }

    @Test
    @Requirement("FM-33")
    void aDeclinedReservationFeeIsAPendingPaymentOfItsUser() {
        persistDeclinedReservationFee("ines", "EB-01", REQUESTED_AT);
        persistDeposit("rui", "EB-02", PaymentStatus.AUTHORIZED);

        assertThat(paymentRepository.existsByStatusAndPaymentMethodUsername(
                PaymentStatus.DECLINED, "ines")).isTrue();
        assertThat(paymentRepository.existsByStatusAndPaymentMethodUsername(
                PaymentStatus.DECLINED, "rui")).isFalse();
    }

    @Test
    @Requirement("FM-33")
    void listsOnlyTheUsersDeclinedPaymentsOldestFirst() {
        Payment tripPayment = persistDeclinedTripPayment("ines", "EB-01", REQUESTED_AT.plusSeconds(3600));
        Payment fee = persistDeclinedReservationFee("ines", "EB-02", REQUESTED_AT);
        persistDeposit("ines", "EB-03", PaymentStatus.AUTHORIZED);
        persistDeclinedTripPayment("rui", "EB-04", REQUESTED_AT);

        assertThat(paymentRepository.findByStatusAndPaymentMethodUsernameOrderByCreatedAtAsc(
                PaymentStatus.DECLINED, "ines"))
                .extracting(Payment::getId)
                .containsExactly(fee.getId(), tripPayment.getId());
    }

    @Test
    @Requirement("FM-33")
    void findsAPaymentOnlyForTheUserWhoOwesIt() {
        Payment payment = persistDeclinedTripPayment("ines", "EB-01", REQUESTED_AT);

        assertThat(paymentRepository.findByIdAndPaymentMethodUsername(payment.getId(), "ines"))
                .isPresent();
        assertThat(paymentRepository.findByIdAndPaymentMethodUsername(payment.getId(), "rui"))
                .isEmpty();
    }

    @Test
    @Requirement("FM-31")
    void listsThePaymentsOfTheUsersTripsOnly() {
        Payment deposit = persistDeposit("ines", "EB-01", PaymentStatus.AUTHORIZED);
        Payment tripPayment = persistDeclinedTripPayment("ines", "EB-02", REQUESTED_AT);
        persistDeclinedReservationFee("ines", "EB-03", REQUESTED_AT);
        persistDeposit("rui", "EB-04", PaymentStatus.AUTHORIZED);

        assertThat(paymentRepository.findByTripUsername("ines"))
                .extracting(Payment::getId)
                .containsExactlyInAnyOrder(deposit.getId(), tripPayment.getId());
    }

    @Test
    @Requirement("FM-31")
    void listsThePaymentsOfTheUsersReservationsOnly() {
        Payment fee = persistDeclinedReservationFee("ines", "EB-01", REQUESTED_AT);
        persistDeclinedReservationFee("rui", "EB-02", REQUESTED_AT);
        persistDeposit("ines", "EB-03", PaymentStatus.AUTHORIZED);

        assertThat(paymentRepository.findByReservationUsername("ines"))
                .extracting(Payment::getId)
                .containsExactly(fee.getId());
    }

    private Payment persistDeclinedTripPayment(String username, String vehicleCode,
            Instant createdAt) {
        Vehicle vehicle = entityManager.persist(
                new Vehicle(vehicleCode, VehicleType.E_BIKE, 80, central));
        Trip trip = entityManager.persist(new Trip(username, vehicle, REQUESTED_AT));
        PaymentMethod card = entityManager.persist(
                new PaymentMethod(username, "pm_gateway_" + vehicleCode, "4242"));
        Payment payment = new Payment(PaymentType.TRIP, PENDING_REMAINDER, card, trip, createdAt);
        payment.markDeclined();
        return entityManager.persistFlushFind(payment);
    }

    private Payment persistDeclinedReservationFee(String username, String vehicleCode,
            Instant createdAt) {
        Vehicle vehicle = entityManager.persist(
                new Vehicle(vehicleCode, VehicleType.E_BIKE, 80, central));
        Reservation reservation = entityManager.persist(
                new Reservation(username, vehicle, createdAt, HOLD, RESERVATION_FEE));
        PaymentMethod card = entityManager.persist(
                new PaymentMethod(username, "pm_gateway_" + vehicleCode, "4242"));
        Payment fee = new Payment(PaymentType.RESERVATION_FEE, RESERVATION_FEE, card,
                reservation, createdAt);
        fee.markDeclined();
        return entityManager.persistFlushFind(fee);
    }

    private Payment persistDeposit(String username, String vehicleCode, PaymentStatus status) {
        Vehicle vehicle = entityManager.persist(
                new Vehicle(vehicleCode, VehicleType.E_BIKE, 80, central));
        Trip trip = entityManager.persist(new Trip(username, vehicle, REQUESTED_AT));
        PaymentMethod card = entityManager.persist(
                new PaymentMethod(username, "pm_gateway_" + vehicleCode, "4242"));
        Payment deposit = new Payment(PaymentType.DEPOSIT, DEPOSIT, card, trip, REQUESTED_AT);
        if (status == PaymentStatus.AUTHORIZED) {
            deposit.markAuthorized("pi_" + vehicleCode);
        } else {
            deposit.markDeclined();
        }
        return entityManager.persistFlushFind(deposit);
    }
}
