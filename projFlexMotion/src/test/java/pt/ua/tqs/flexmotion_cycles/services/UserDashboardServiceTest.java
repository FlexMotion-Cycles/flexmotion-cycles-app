package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.config.PricingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@ExtendWith(MockitoExtension.class)
class UserDashboardServiceTest {

    private static final String USERNAME = "ines";
    private static final Instant OPENED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final Duration TRIP_DURATION = Duration.ofMinutes(20);
    private static final Duration HOLD = Duration.ofMinutes(15);
    private static final BigDecimal RESERVATION_FEE = new BigDecimal("0.50");
    private static final BigDecimal DEPOSIT = new BigDecimal("10.00");
    private static final int MAX_TRIP_MINUTES = 90;
    private static final PricingProperties PRICING = new PricingProperties(
            new BigDecimal("1.00"), new BigDecimal("0.15"), new BigDecimal("0.30"), 90);

    @Mock
    private TripRepository tripRepository;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private AccessibleBookingRepository accessibleBookingRepository;

    private Station central;
    private PaymentMethod card;

    @BeforeEach
    void setUp() {
        central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
        card = new PaymentMethod(USERNAME, "pm_card_visa", "4242");
    }

    @Test
    @Requirement("FM-31")
    void userWithoutATripInProgressHasNoActiveTrip() {
        when(tripRepository.findFirstByUsernameAndStatusInOrderByRequestedAtDesc(USERNAME,
                ConventionalUseRules.TRIP_IN_PROGRESS)).thenReturn(Optional.empty());

        assertThat(serviceAt(OPENED_AT).activeTrip(USERNAME)).isEmpty();
    }

    @Test
    @Requirement("FM-31")
    void tripWhoseLockHasNotOpenedHasNoRunningCostYet() {
        Trip requested = new Trip(USERNAME, ebike("EB-01"), OPENED_AT);
        stubActiveTrip(requested);

        assertThat(serviceAt(OPENED_AT.plusSeconds(30)).activeTrip(USERNAME))
                .hasValueSatisfying(summary -> {
                    assertThat(summary.trip()).isSameAs(requested);
                    assertThat(summary.runningCost()).isNull();
                });
    }

    @ParameterizedTest(name = "{0} s after the lock opened: {1} min, {2} overtime, {3} €")
    @CsvSource({
        "600,  10, 0, 2.50",
        "601,  11, 0, 2.65",
        "5400, 90, 0, 14.50",
        "5401, 91, 1, 14.80"
    })
    @Requirement("FM-31")
    void runningCostBillsEveryStartedMinuteAndOvertimeAfterTheMaximum(long seconds,
            long minutes, long overtimeMinutes, String total) {
        stubActiveTrip(startedTrip(ebike("EB-01"), null));

        TripCost cost = serviceAt(OPENED_AT.plusSeconds(seconds)).activeTrip(USERNAME)
                .orElseThrow().runningCost();

        assertThat(cost.billedMinutes()).isEqualTo(minutes);
        assertThat(cost.overtimeMinutes()).isEqualTo(overtimeMinutes);
        assertThat(cost.total()).isEqualByComparingTo(total);
    }

    @Test
    @Requirement("FM-41")
    void runningCostUsesTheMaximumDurationTheTripStartedWith() {
        Trip trip = new Trip(USERNAME, ebike("EB-01"), OPENED_AT);
        trip.start(OPENED_AT, 120);
        stubActiveTrip(trip);

        TripCost cost = serviceAt(OPENED_AT.plus(Duration.ofMinutes(100))).activeTrip(USERNAME)
                .orElseThrow().runningCost();

        assertThat(cost.overtimeMinutes()).isZero();
        assertThat(cost.total()).isEqualByComparingTo("16.00");
    }

    @Test
    @Requirement("FM-31")
    void runningCostIncludesTheFeeOfTheFulfilledReservation() {
        Vehicle ebike = ebike("EB-01");
        Reservation reservation = new Reservation(USERNAME, ebike, OPENED_AT.minusSeconds(300),
                HOLD, RESERVATION_FEE);
        stubActiveTrip(startedTrip(ebike, reservation));

        TripCost cost = serviceAt(OPENED_AT.plus(TRIP_DURATION)).activeTrip(USERNAME)
                .orElseThrow().runningCost();

        assertThat(cost.reservationFee()).isEqualByComparingTo("0.50");
        assertThat(cost.total()).isEqualByComparingTo("4.50");
    }

    @Test
    @Requirement("FM-31")
    void clockBehindTheLockOpeningCountsAsZeroMinutes() {
        stubActiveTrip(startedTrip(ebike("EB-01"), null));

        TripCost cost = serviceAt(OPENED_AT.minusSeconds(5)).activeTrip(USERNAME)
                .orElseThrow().runningCost();

        assertThat(cost.billedMinutes()).isZero();
        assertThat(cost.total()).isEqualByComparingTo("1.00");
    }

    @Test
    @Requirement("FM-31")
    void paidTripShowsItsReleasedDepositNoFinesAndNothingPending() {
        Trip trip = endedTrip(1L, "EB-01");
        Payment deposit = payment(PaymentType.DEPOSIT, DEPOSIT, trip);
        deposit.markAuthorized("pi_deposit");
        deposit.markReleased();
        Payment charge = payment(PaymentType.TRIP, new BigDecimal("4.00"), trip);
        charge.markCaptured("ch_trip");
        stubPastTrips(List.of(trip), List.of(deposit, charge));

        PastTripSummary summary = serviceAt(OPENED_AT).pastTrips(USERNAME).getFirst();

        assertThat(summary.trip()).isSameAs(trip);
        assertThat(summary.trip().getCost().total()).isEqualByComparingTo("4.00");
        assertThat(summary.deposit()).isSameAs(deposit);
        assertThat(summary.deposit().getStatus()).isEqualTo(PaymentStatus.RELEASED);
        assertThat(summary.fines()).isEqualByComparingTo("0.00");
        assertThat(summary.pendingAmount()).isEqualByComparingTo("0.00");
        assertThat(summary.pending()).isFalse();
    }

    @Test
    @Requirement("FM-31")
    void declinedTripPaymentKeepsTheRemainderPending() {
        Trip trip = endedTrip(1L, "EB-01");
        Payment deposit = payment(PaymentType.DEPOSIT, DEPOSIT, trip);
        deposit.markAuthorized("pi_deposit");
        deposit.markCaptured("pi_deposit", DEPOSIT);
        Payment remainder = payment(PaymentType.TRIP, new BigDecimal("0.15"), trip);
        remainder.markDeclined();
        stubPastTrips(List.of(trip), List.of(deposit, remainder));

        PastTripSummary summary = serviceAt(OPENED_AT).pastTrips(USERNAME).getFirst();

        assertThat(summary.deposit().getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(summary.pendingAmount()).isEqualByComparingTo("0.15");
        assertThat(summary.pending()).isTrue();
    }

    @Test
    @Requirement("FM-31")
    void settledPaymentIsNoLongerPending() {
        Trip trip = endedTrip(1L, "EB-01");
        Payment remainder = payment(PaymentType.TRIP, new BigDecimal("0.15"), trip);
        remainder.markDeclined();
        remainder.markSettled("ch_settle", card);
        stubPastTrips(List.of(trip), List.of(remainder));

        PastTripSummary summary = serviceAt(OPENED_AT).pastTrips(USERNAME).getFirst();

        assertThat(summary.pendingAmount()).isEqualByComparingTo("0.00");
        assertThat(summary.pending()).isFalse();
    }

    @Test
    @Requirement("FM-31")
    void finesAddUpTheTripsFinePayments() {
        Trip trip = endedTrip(1L, "EB-01");
        Payment paidFine = payment(PaymentType.FINE, new BigDecimal("5.00"), trip);
        paidFine.markCaptured("ch_fine");
        Payment unpaidFine = payment(PaymentType.FINE, new BigDecimal("2.50"), trip);
        unpaidFine.markDeclined();
        stubPastTrips(List.of(trip), List.of(paidFine, unpaidFine));

        PastTripSummary summary = serviceAt(OPENED_AT).pastTrips(USERNAME).getFirst();

        assertThat(summary.fines()).isEqualByComparingTo("7.50");
        assertThat(summary.pendingAmount()).isEqualByComparingTo("2.50");
    }

    @Test
    @Requirement("FM-31")
    void eachPastTripGetsOnlyItsOwnPayments() {
        Trip older = endedTrip(1L, "EB-01");
        Trip newer = endedTrip(2L, "EB-02");
        Payment olderRemainder = payment(PaymentType.TRIP, new BigDecimal("0.15"), older);
        olderRemainder.markDeclined();
        Payment newerDeposit = payment(PaymentType.DEPOSIT, DEPOSIT, newer);
        newerDeposit.markAuthorized("pi_deposit");
        newerDeposit.markReleased();
        stubPastTrips(List.of(newer, older), List.of(olderRemainder, newerDeposit));

        List<PastTripSummary> summaries = serviceAt(OPENED_AT).pastTrips(USERNAME);

        assertThat(summaries).extracting(PastTripSummary::trip).containsExactly(newer, older);
        assertThat(summaries.get(0).deposit()).isSameAs(newerDeposit);
        assertThat(summaries.get(0).pending()).isFalse();
        assertThat(summaries.get(1).deposit()).isNull();
        assertThat(summaries.get(1).pendingAmount()).isEqualByComparingTo("0.15");
    }

    @Test
    @Requirement("FM-31")
    void expiredReservationWithADeclinedFeeIsPending() {
        Reservation fulfilled = reservation(2L, "EB-02");
        fulfilled.fulfil(fulfilled.getCreatedAt());
        Reservation expired = reservation(1L, "EB-01");
        expired.expire(expired.getExpiresAt());
        Payment fee = new Payment(PaymentType.RESERVATION_FEE, RESERVATION_FEE, card, expired,
                expired.getExpiresAt());
        fee.markDeclined();
        when(reservationRepository.findByUsernameOrderByCreatedAtDesc(USERNAME))
                .thenReturn(List.of(fulfilled, expired));
        when(paymentRepository.findByReservationUsername(USERNAME)).thenReturn(List.of(fee));

        List<ReservationSummary> summaries = serviceAt(OPENED_AT).reservations(USERNAME);

        assertThat(summaries).extracting(ReservationSummary::reservation)
                .containsExactly(fulfilled, expired);
        assertThat(summaries.get(0).pending()).isFalse();
        assertThat(summaries.get(1).pendingAmount()).isEqualByComparingTo("0.50");
        assertThat(summaries.get(1).pending()).isTrue();
    }

    @Test
    @Requirement("FM-31")
    void userWithoutHistoryGetsEmptyLists() {
        stubPastTrips(List.of(), List.of());
        when(reservationRepository.findByUsernameOrderByCreatedAtDesc(USERNAME))
                .thenReturn(List.of());
        when(paymentRepository.findByReservationUsername(USERNAME)).thenReturn(List.of());

        UserDashboardService service = serviceAt(OPENED_AT);

        assertThat(service.pastTrips(USERNAME)).isEmpty();
        assertThat(service.reservations(USERNAME)).isEmpty();
    }

    @Test
    @Requirement("FM-30")
    void tripInProgressShowsItsImproperParkingFine() {
        Trip trip = startedTrip(ebike("EB-01"), null);
        stubActiveTrip(trip);
        Payment fine = payment(PaymentType.FINE, new BigDecimal("30.00"), trip);
        fine.markCaptured("ch_fine");
        when(paymentRepository.findByTripAndType(trip, PaymentType.FINE))
                .thenReturn(Optional.of(fine));

        assertThat(serviceAt(OPENED_AT.plusSeconds(300)).activeTrip(USERNAME).orElseThrow()
                .fines()).isEqualByComparingTo("30.00");
    }

    @Test
    @Requirement("FM-30")
    void tripInProgressWithoutAFineShowsNone() {
        stubActiveTrip(startedTrip(ebike("EB-01"), null));

        assertThat(serviceAt(OPENED_AT).activeTrip(USERNAME).orElseThrow().fines())
                .isEqualByComparingTo("0.00");
    }

    @Test
    @Requirement("FM-30")
    void pastTripWithADeclinedFineShowsItAsFinedAndPending() {
        Trip trip = endedTrip(1L, "EB-01");
        Payment fine = payment(PaymentType.FINE, new BigDecimal("30.00"), trip);
        fine.markDeclined();
        stubPastTrips(List.of(trip), List.of(fine));

        PastTripSummary summary = serviceAt(OPENED_AT).pastTrips(USERNAME).getFirst();

        assertThat(summary.fines()).isEqualByComparingTo("30.00");
        assertThat(summary.pendingAmount()).isEqualByComparingTo("30.00");
        assertThat(summary.pending()).isTrue();
    }

    /** BR23: a cancelled booking whose price has not been given back yet is highlighted. */
    @Test
    @Requirement("FM-24")
    void accessibleBookingsShowTheirPaymentAndWhetherARefundIsPending() {
        AccessibleBooking confirmed = handbikeBooking(1L);
        AccessibleBooking refunded = handbikeBooking(2L);
        refunded.cancel(OPENED_AT);
        AccessibleBooking pendingRefund = handbikeBooking(3L);
        pendingRefund.cancel(OPENED_AT);
        when(accessibleBookingRepository.findByUsernameOrderByStartsAtDesc(USERNAME))
                .thenReturn(List.of(confirmed, refunded, pendingRefund));
        when(paymentRepository.findByAccessibleBookingUsername(USERNAME)).thenReturn(List.of(
                bookingPayment(confirmed, false), bookingPayment(refunded, true),
                bookingPayment(pendingRefund, false)));

        assertThat(serviceAt(OPENED_AT).accessibleBookings(USERNAME))
                .extracting(AccessibleBookingSummary::paymentStatus,
                        AccessibleBookingSummary::refundPending)
                .containsExactly(tuple(PaymentStatus.CAPTURED, false),
                        tuple(PaymentStatus.REFUNDED, false),
                        tuple(PaymentStatus.CAPTURED, true));
    }

    private AccessibleBooking handbikeBooking(long id) {
        Station hub = Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        AccessibleBooking booking = new AccessibleBooking(USERNAME,
                new Vehicle("HB-04", VehicleType.HANDBIKE, 90, hub), hub, hub,
                OPENED_AT.plus(Duration.ofDays(2)),
                OPENED_AT.plus(Duration.ofDays(2)).plus(TRIP_DURATION), new BigDecimal("5.00"),
                OPENED_AT, TestPassengers.passengerFor(VehicleType.HANDBIKE));
        ReflectionTestUtils.setField(booking, "id", id);
        return booking;
    }

    private Payment bookingPayment(AccessibleBooking booking, boolean refunded) {
        Payment payment = new Payment(PaymentType.ACCESSIBLE_BOOKING, booking.getPrice(), card,
                booking, OPENED_AT);
        payment.markCaptured("pi_" + booking.getId());
        if (refunded) {
            payment.markRefunded();
        }
        return payment;
    }

    private UserDashboardService serviceAt(Instant now) {
        return new UserDashboardService(tripRepository, reservationRepository,
                accessibleBookingRepository, paymentRepository, new TripCostCalculator(PRICING),
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private void stubActiveTrip(Trip trip) {
        when(tripRepository.findFirstByUsernameAndStatusInOrderByRequestedAtDesc(USERNAME,
                ConventionalUseRules.TRIP_IN_PROGRESS)).thenReturn(Optional.of(trip));
    }

    private void stubPastTrips(List<Trip> trips, List<Payment> payments) {
        when(tripRepository.findByUsernameAndStatusOrderByEndedAtDesc(USERNAME, TripStatus.ENDED))
                .thenReturn(trips);
        when(paymentRepository.findByTripUsername(USERNAME)).thenReturn(payments);
    }

    private Vehicle ebike(String code) {
        return new Vehicle(code, VehicleType.E_BIKE, 80, central);
    }

    private Trip startedTrip(Vehicle vehicle, Reservation reservation) {
        Trip trip = new Trip(USERNAME, vehicle, OPENED_AT, reservation);
        trip.start(OPENED_AT, MAX_TRIP_MINUTES);
        return trip;
    }

    private Trip endedTrip(Long id, String vehicleCode) {
        Trip trip = startedTrip(ebike(vehicleCode), null);
        trip.end(OPENED_AT.plus(TRIP_DURATION), central,
                new TripCostCalculator(PRICING).calculate(TRIP_DURATION, BigDecimal.ZERO));
        ReflectionTestUtils.setField(trip, "id", id);
        return trip;
    }

    private Reservation reservation(Long id, String vehicleCode) {
        Reservation reservation = new Reservation(USERNAME, ebike(vehicleCode),
                OPENED_AT.minusSeconds(3600), HOLD, RESERVATION_FEE);
        ReflectionTestUtils.setField(reservation, "id", id);
        return reservation;
    }

    private Payment payment(PaymentType type, BigDecimal amount, Trip trip) {
        return new Payment(type, amount, card, trip, OPENED_AT);
    }
}
