package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@ExtendWith(MockitoExtension.class)
class BookingReallocationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T08:30:00Z");
    private static final Instant STARTS_AT = Instant.parse("2026-12-16T15:00:00Z");
    private static final Instant ENDS_AT = Instant.parse("2026-12-16T16:30:00Z");

    @Mock
    private AccessibleBookingRepository bookingRepository;
    @Mock
    private VehicleRepository vehicleRepository;
    @Mock
    private AccessibleBookingPaymentService bookingPayments;

    private BookingReallocationService service;
    private Station marginal;
    private Vehicle removed;
    private AccessibleBooking booking;

    @BeforeEach
    void setUp() {
        service = new BookingReallocationService(bookingRepository, vehicleRepository,
                bookingPayments, Clock.fixed(NOW, ZoneOffset.UTC));
        marginal = hub("Marginal");
        Station cityPark = hub("City Park");
        removed = handbikeAt("HB-04", marginal);
        // Picked up at Marginal and returned at City Park: BR23 looks at the pick-up hub only.
        booking = new AccessibleBooking("helena", removed, marginal, cityPark, STARTS_AT, ENDS_AT,
                new BigDecimal("5.00"), NOW, TestPassengers.passengerFor(VehicleType.HANDBIKE));
        when(bookingRepository.findByVehicleAndStatusAndEndsAtAfterOrderByStartsAtAsc(removed,
                BookingStatus.CONFIRMED, NOW)).thenReturn(List.of(booking));
    }

    @Test
    @Requirement("FM-24")
    void movesTheBookingToAReplacementAtItsPickUpHubReadWithALock() {
        Vehicle candidate = handbikeAt("HB-02", marginal);
        Vehicle locked = handbikeAt("HB-02", marginal);
        replacementsAre(candidate);
        overlaps(candidate, false);
        when(vehicleRepository.findLockedByCode("HB-02")).thenReturn(Optional.of(locked));

        service.onVehicleUnavailable(new VehicleUnavailableEvent(removed));

        assertThat(booking.getVehicle()).isSameAs(locked);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verifyNoInteractions(bookingPayments);
    }

    /** BR21: 11:59-13:00 after 10:00-12:00 is refused, so a busy replacement is skipped. */
    @Test
    @Requirement("FM-24")
    void skipsAReplacementWithAnOverlappingBooking() {
        Vehicle busy = handbikeAt("HB-02", marginal);
        Vehicle free = handbikeAt("HB-03", marginal);
        replacementsAre(busy, free);
        overlaps(busy, true);
        overlaps(free, false);
        when(vehicleRepository.findLockedByCode("HB-03")).thenReturn(Optional.of(free));

        service.onVehicleUnavailable(new VehicleUnavailableEvent(removed));

        assertThat(booking.getVehicle()).isSameAs(free);
    }

    @Test
    @Requirement("FM-24")
    void cancelsTheBookingWhenNoReplacementIsFree() {
        Vehicle busy = handbikeAt("HB-02", marginal);
        replacementsAre(busy);
        overlaps(busy, true);

        service.onVehicleUnavailable(new VehicleUnavailableEvent(removed));

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getVehicle()).isSameAs(removed);
        assertThat(booking.getReallocatedAt()).isEqualTo(NOW);
        verify(bookingPayments).refundAfterCommit(booking);
    }

    private void replacementsAre(Vehicle... candidates) {
        when(vehicleRepository.findReplacements(marginal, VehicleType.HANDBIKE,
                BatteryRules.MIN_BATTERY_LEVEL, removed)).thenReturn(List.of(candidates));
    }

    private void overlaps(Vehicle candidate, boolean overlaps) {
        when(bookingRepository.existsOverlapping(eq(candidate), any(), eq(STARTS_AT),
                eq(ENDS_AT))).thenReturn(overlaps);
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }

    private static Vehicle handbikeAt(String code, Station station) {
        return new Vehicle(code, VehicleType.HANDBIKE, 90, station);
    }
}
