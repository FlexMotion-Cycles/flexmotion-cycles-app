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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.ReservationStatus;
import pt.ua.tqs.flexmotion_cycles.domain.ReturnCondition;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@ExtendWith(MockitoExtension.class)
class BookingReallocationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T08:30:00Z");
    private static final Instant STARTS_AT = Instant.parse("2026-12-16T15:00:00Z");
    private static final Instant ENDS_AT = Instant.parse("2026-12-16T16:30:00Z");
    private static final Duration HOLD = Duration.ofMinutes(15);
    private static final BigDecimal FEE = new BigDecimal("0.50");
    private static final long RESERVATION_ID = 3L;

    @Mock
    private AccessibleBookingRepository bookingRepository;
    @Mock
    private ReservationRepository reservationRepository;
    @Mock
    private VehicleRepository vehicleRepository;
    @Mock
    private AccessibleBookingPaymentService bookingPayments;
    @Mock
    private ReservationService reservationService;
    @Mock
    private ConventionalVehicleEligibility eligibility;

    private BookingReallocationService service;
    private Station marginal;
    private Vehicle removed;
    private AccessibleBooking booking;

    @BeforeEach
    void setUp() {
        service = new BookingReallocationService(bookingRepository, reservationRepository,
                vehicleRepository, bookingPayments, reservationService, eligibility,
                Clock.fixed(NOW, ZoneOffset.UTC));
        marginal = hub("Marginal");
        Station cityPark = hub("City Park");
        removed = handbikeAt("HB-04", marginal);
        // Picked up at Marginal and returned at City Park: BR23 looks at the pick-up hub only.
        booking = new AccessibleBooking("helena", removed, marginal, cityPark, STARTS_AT, ENDS_AT,
                new BigDecimal("5.00"), NOW, TestPassengers.passengerFor(VehicleType.HANDBIKE));
    }

    @Test
    @Requirement("FM-24")
    void movesTheBookingToAReplacementAtItsPickUpHubReadWithALock() {
        helenaBookedTheRemovedHandbike();
        Vehicle candidate = handbikeAt("HB-02", marginal);
        replacementsAre(candidate);
        overlaps(candidate, false);
        when(vehicleRepository.lockForChange(candidate)).thenReturn(candidate);

        service.onVehicleUnavailable(new VehicleUnavailableEvent(removed));

        verify(vehicleRepository).lockForChange(candidate);
        assertThat(booking.getVehicle()).isSameAs(candidate);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verifyNoInteractions(bookingPayments);
    }

    /** BR21: 11:59-13:00 after 10:00-12:00 is refused, so a busy replacement is skipped. */
    @Test
    @Requirement("FM-24")
    void skipsAReplacementWithAnOverlappingBooking() {
        helenaBookedTheRemovedHandbike();
        Vehicle busy = handbikeAt("HB-02", marginal);
        Vehicle free = handbikeAt("HB-03", marginal);
        replacementsAre(busy, free);
        overlaps(busy, true);
        overlaps(free, false);
        when(vehicleRepository.lockForChange(free)).thenReturn(free);

        service.onVehicleUnavailable(new VehicleUnavailableEvent(removed));

        assertThat(booking.getVehicle()).isSameAs(free);
    }

    @Test
    @Requirement("FM-24")
    void cancelsTheBookingWhenNoReplacementIsFree() {
        helenaBookedTheRemovedHandbike();
        Vehicle busy = handbikeAt("HB-02", marginal);
        replacementsAre(busy);
        overlaps(busy, true);

        service.onVehicleUnavailable(new VehicleUnavailableEvent(removed));

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getVehicle()).isSameAs(removed);
        assertThat(booking.getReallocatedAt()).isEqualTo(NOW);
        verify(bookingPayments).refundAfterCommit(booking);
    }

    @Test
    @Requirement("FM-24")
    void movesTheReservationToAnEligibleEBikeAndReleasesTheUnavailableOne() {
        Station central = conventionalStation();
        Vehicle reserved = reservedEBikeAt("EB-01", central);
        Reservation reservation = inesReserved(reserved, NOW.minus(Duration.ofMinutes(5)));
        Vehicle candidate = eBikeAt("EB-02", central);
        eBikeReplacementsAre(reserved, candidate);
        when(eligibility.isEligible(candidate)).thenReturn(true);
        when(vehicleRepository.lockForChange(candidate)).thenReturn(candidate);

        service.onVehicleUnavailable(new VehicleUnavailableEvent(reserved));

        verify(vehicleRepository).lockForChange(candidate);
        assertThat(reservation.getVehicle()).isSameAs(candidate);
        assertThat(candidate.getState()).isEqualTo(VehicleState.RESERVED);
        assertThat(reserved.getState()).isEqualTo(VehicleState.AVAILABLE);
    }

    /** An e-bike that cannot be reserved (e.g. another user's unlock in progress) is not chosen. */
    @Test
    @Requirement("FM-24")
    void cancelsTheReservationWhenNoEBikeIsEligible() {
        Station central = conventionalStation();
        Vehicle reserved = reservedEBikeAt("EB-01", central);
        Reservation reservation = inesReserved(reserved, NOW.minus(Duration.ofMinutes(5)));
        Vehicle notEligible = eBikeAt("EB-02", central);
        eBikeReplacementsAre(reserved, notEligible);
        when(eligibility.isEligible(notEligible)).thenReturn(false);

        service.onVehicleUnavailable(new VehicleUnavailableEvent(reserved));

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(reserved.getState()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(notEligible.getState()).isEqualTo(VehicleState.AVAILABLE);
        verifyNoInteractions(reservationService);
    }

    /** BR5/BR6: at 15:00 the reservation has expired, so it is expired and its fee charged. */
    @Test
    @Requirement("FM-24")
    void aReservationPastItsTimeLimitExpiresInsteadOfMoving() {
        Vehicle reserved = reservedEBikeAt("EB-01", conventionalStation());
        Reservation reservation = inesReserved(reserved, NOW.minus(HOLD));

        service.onVehicleUnavailable(new VehicleUnavailableEvent(reserved));

        verify(reservationService).expireIfDue(RESERVATION_ID);
        verify(vehicleRepository, never()).findReplacements(any(), any(), anyInt(), any());
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.ACTIVE);
    }

    /**
     * HB-04 was out on a booking due back at 15:00, when Helena's booking starts. It is
     * returned at the given time.
     */
    private AccessibleBooking lateBookingReturnedAt(Instant returnedAt) {
        AccessibleBooking late = new AccessibleBooking("rui", removed, marginal, marginal,
                STARTS_AT.minus(Duration.ofHours(2)), STARTS_AT, new BigDecimal("5.00"), NOW,
                TestPassengers.passengerFor(VehicleType.HANDBIKE));
        late.start(late.getStartsAt());
        late.complete(returnedAt, ReturnCondition.OK);
        return late;
    }

    @Test
    @Requirement("FM-36")
    void aLateReturnMovesTheNextBookingToAReplacementAtItsPickUpHub() {
        Instant oneMinuteLate = STARTS_AT.plus(Duration.ofMinutes(1));
        AccessibleBooking late = lateBookingReturnedAt(oneMinuteLate);
        when(bookingRepository.findStartingBetween(removed, BookingStatus.CONFIRMED, STARTS_AT,
                oneMinuteLate)).thenReturn(List.of(booking));
        Vehicle candidate = handbikeAt("HB-02", marginal);
        replacementsAre(candidate);
        overlaps(candidate, false);
        when(vehicleRepository.lockForChange(candidate)).thenReturn(candidate);

        service.reallocateAfterLateReturn(late);

        assertThat(booking.getVehicle()).isSameAs(candidate);
        assertThat(booking.getReallocatedFrom()).isEqualTo("HB-04");
        assertThat(booking.getReallocatedAt()).isEqualTo(oneMinuteLate);
        verifyNoInteractions(bookingPayments);
    }

    @Test
    @Requirement("FM-36")
    void aLateReturnCancelsAndRefundsTheNextBookingWhenNoReplacementIsFree() {
        Instant oneMinuteLate = STARTS_AT.plus(Duration.ofMinutes(1));
        AccessibleBooking late = lateBookingReturnedAt(oneMinuteLate);
        when(bookingRepository.findStartingBetween(removed, BookingStatus.CONFIRMED, STARTS_AT,
                oneMinuteLate)).thenReturn(List.of(booking));
        replacementsAre();

        service.reallocateAfterLateReturn(late);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getVehicle()).isSameAs(removed);
        verify(bookingPayments).refundAfterCommit(booking);
    }

    /** Due back at 15:00 and returned at 15:00: on time, so the next booking keeps HB-04. */
    @Test
    @Requirement("FM-36")
    void aReturnOnTimeLeavesTheNextBookingsAlone() {
        service.reallocateAfterLateReturn(lateBookingReturnedAt(STARTS_AT));

        verifyNoInteractions(bookingRepository, vehicleRepository, bookingPayments);
    }

    private void helenaBookedTheRemovedHandbike() {
        when(bookingRepository.findByVehicleAndStatusAndEndsAtAfterOrderByStartsAtAsc(removed,
                BookingStatus.CONFIRMED, NOW)).thenReturn(List.of(booking));
    }

    private void replacementsAre(Vehicle... candidates) {
        when(vehicleRepository.findReplacements(marginal, VehicleType.HANDBIKE,
                BatteryRules.MIN_BATTERY_LEVEL, removed)).thenReturn(List.of(candidates));
    }

    private void overlaps(Vehicle candidate, boolean overlaps) {
        when(bookingRepository.existsOverlapping(eq(candidate), any(), eq(STARTS_AT),
                eq(ENDS_AT))).thenReturn(overlaps);
    }

    private Reservation inesReserved(Vehicle vehicle, Instant at) {
        Reservation reservation = new Reservation("ines", vehicle, at, HOLD, FEE);
        ReflectionTestUtils.setField(reservation, "id", RESERVATION_ID);
        when(reservationRepository.findByVehicleAndStatus(vehicle, ReservationStatus.ACTIVE))
                .thenReturn(Optional.of(reservation));
        return reservation;
    }

    private void eBikeReplacementsAre(Vehicle reserved, Vehicle... candidates) {
        when(vehicleRepository.findReplacements(reserved.getStation(), VehicleType.E_BIKE,
                BatteryRules.MIN_BATTERY_LEVEL, reserved)).thenReturn(List.of(candidates));
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }

    private static Station conventionalStation() {
        return new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
    }

    private static Vehicle handbikeAt(String code, Station station) {
        return new Vehicle(code, VehicleType.HANDBIKE, 90, station);
    }

    private static Vehicle eBikeAt(String code, Station station) {
        return new Vehicle(code, VehicleType.E_BIKE, 80, station);
    }

    private static Vehicle reservedEBikeAt(String code, Station station) {
        Vehicle vehicle = eBikeAt(code, station);
        vehicle.setState(VehicleState.RESERVED);
        return vehicle;
    }
}
