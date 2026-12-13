package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.Mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.HubAgendaEntry.Kind;

@ExtendWith(MockitoExtension.class)
class HubOperationsServiceTest {

    private static final String BRUNO = "bruno@valeclaro.test";
    /** Monday 14 December 2026, 09:00 in Vale Claro (UTC in winter). */
    private static final Instant NINE = Instant.parse("2026-12-14T09:00:00Z");
    private static final ZoneId VALE_CLARO = ZoneId.of("Europe/Lisbon");
    /** One hour behind UTC in winter, so its day starts at 01:00 UTC. */
    private static final ZoneId AZORES = ZoneId.of("Atlantic/Azores");
    private static final Instant CREATED_AT = Instant.parse("2026-12-10T18:00:00Z");
    private static final BigDecimal PRICE = new BigDecimal("5.00");

    @Mock
    private AccessibleBookingRepository bookingRepository;

    private Station riverside;
    private Vehicle handbike;
    private Vehicle wheelchairBike;

    @BeforeEach
    void setUp() {
        riverside = Station.accessible("Riverside Hub", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        handbike = new Vehicle("HB-01", VehicleType.HANDBIKE, 80, riverside);
        wheelchairBike = new Vehicle("WB-01", VehicleType.WHEELCHAIR_BIKE, 64, riverside);
    }

    private HubOperationsService serviceAt(Instant now, ZoneId zone) {
        return new HubOperationsService(bookingRepository,
                new AccessibleBookingProperties(PRICE, zone), Clock.fixed(now, ZoneOffset.UTC));
    }

    private static Instant today(String time) {
        return Instant.parse("2026-12-14T" + time + ":00Z");
    }

    private AccessibleBooking booking(Vehicle vehicle, Instant start, Instant end) {
        return new AccessibleBooking("helena", vehicle, riverside, riverside, start, end, PRICE,
                CREATED_AT, TestPassengers.passengerFor(vehicle.getType()));
    }

    private AccessibleBooking inProgress(Vehicle vehicle, Instant start, Instant end) {
        AccessibleBooking booking = booking(vehicle, start, end);
        booking.start(start);
        return booking;
    }

    private void agendaHas(List<AccessibleBooking> pickUps, List<AccessibleBooking> returns) {
        when(bookingRepository.findStartingAtHubsOf(eq(BRUNO), eq(BookingStatus.CONFIRMED),
                any(), any())).thenReturn(pickUps);
        when(bookingRepository.findDueBackAtHubsOf(eq(BRUNO), eq(BookingStatus.IN_PROGRESS),
                any())).thenReturn(returns);
    }

    @Test
    @Requirement("FM-36")
    void listsTodaysPickUpsAndExpectedReturnsSortedByTime() {
        AccessibleBooking tenOClock = booking(handbike, today("10:00"), today("11:00"));
        AccessibleBooking halfPastNine =
                booking(wheelchairBike, today("09:30"), today("10:30"));
        AccessibleBooking dueAtTen = inProgress(new Vehicle("HB-02", VehicleType.HANDBIKE, 55,
                riverside), today("08:00"), today("10:00"));
        agendaHas(List.of(tenOClock, halfPastNine), List.of(dueAtTen));

        List<HubAgendaEntry> agenda = serviceAt(NINE, VALE_CLARO).agendaFor(BRUNO);

        assertThat(agenda).extracting(HubAgendaEntry::kind, HubAgendaEntry::time,
                entry -> entry.booking().getVehicle().getCode())
                .containsExactly(
                        tuple(Kind.PICK_UP, today("09:30"), "WB-01"),
                        tuple(Kind.RETURN, today("10:00"), "HB-02"),
                        tuple(Kind.PICK_UP, today("10:00"), "HB-01"));
    }

    @Test
    @Requirement("FM-36")
    void eachLineKeepsTheBookingWithItsVehicleBatteryAndSupportNeeds() {
        agendaHas(List.of(booking(handbike, today("10:00"), today("11:00"))), List.of());

        HubAgendaEntry line = serviceAt(NINE, VALE_CLARO).agendaFor(BRUNO).get(0);

        assertThat(line.booking().getVehicle().getBatteryLevel()).isEqualTo(80);
        assertThat(line.booking().getSupportNeeds()).isNotEmpty();
        assertThat(line.overdue()).isFalse();
    }

    /** A return stays on the agenda until it is recorded; once its end has passed it is overdue. */
    @ParameterizedTest(name = "due at {0}, now 09:00: overdue {1}")
    @CsvSource({"08:59, true", "09:00, false", "09:01, false"})
    @Requirement("FM-36")
    void anExpectedReturnIsOverdueOnceItsEndHasPassed(String end, boolean overdue) {
        agendaHas(List.of(), List.of(inProgress(handbike, today("08:00"), today(end))));

        HubAgendaEntry line = serviceAt(NINE, VALE_CLARO).agendaFor(BRUNO).get(0);

        assertThat(line.kind()).isEqualTo(Kind.RETURN);
        assertThat(line.overdue()).isEqualTo(overdue);
    }

    /** "Today" is the day in the bookings' time zone, not in UTC. */
    @ParameterizedTest(name = "at {0} UTC the Azores day starts at {1}")
    @CsvSource({
            "2026-12-14T00:59:00Z, 2026-12-13T01:00:00Z, 2026-12-14T01:00:00Z",
            "2026-12-14T01:00:00Z, 2026-12-14T01:00:00Z, 2026-12-15T01:00:00Z"})
    @Requirement("FM-36")
    void asksForTheDayInTheBookingsTimeZone(Instant now, Instant dayStart, Instant dayEnd) {
        agendaHas(List.of(), List.of());

        serviceAt(now, AZORES).agendaFor(BRUNO);

        verify(bookingRepository).findStartingAtHubsOf(BRUNO, BookingStatus.CONFIRMED, dayStart,
                dayEnd);
        verify(bookingRepository).findDueBackAtHubsOf(BRUNO, BookingStatus.IN_PROGRESS, dayEnd);
    }

    @Test
    @Requirement("FM-36")
    void aTechnicianWithNothingToDoTodayGetsAnEmptyAgenda() {
        agendaHas(List.of(), List.of());

        assertThat(serviceAt(NINE, VALE_CLARO).agendaFor(BRUNO)).isEmpty();
    }
}