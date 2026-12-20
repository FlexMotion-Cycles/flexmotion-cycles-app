package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.InOrder;
import org.mockito.Mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.ReturnCondition;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.HubAgendaEntry.Kind;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationForbiddenException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationRefusedException;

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
    private static final Long BOOKING_ID = 7L;
    /** BR22: the passenger can be marked as no-show 30 minutes after the booked start. */
    private static final Duration NO_SHOW_WAIT = Duration.ofMinutes(30);

    @Mock
    private AccessibleBookingRepository bookingRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private MaintenanceTicketService maintenanceTickets;

    @Mock
    private BookingReallocationService reallocation;

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private BatterySwapTaskRepository batterySwapTaskRepository;

    @Mock
    private VehicleUnavailability unavailability;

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
        return serviceAt(now, zone, NO_SHOW_WAIT);
    }

    private HubOperationsService serviceAt(Instant now, ZoneId zone, Duration noShowWait) {
        return new HubOperationsService(bookingRepository, vehicleRepository, maintenanceTickets,
                reallocation, maintenanceTicketRepository, batterySwapTaskRepository,
                unavailability, new AccessibleBookingProperties(PRICE, zone, noShowWait),
                Clock.fixed(now, ZoneOffset.UTC));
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

    private static User technician(String email) {
        User technician = new User("Technician", email, "hash", LocalDate.of(1990, 5, 4));
        technician.changeRole(Role.OPERATOR);
        return technician;
    }

    private AccessibleBooking bookingFound(Station pickUp, Station returnHub, Instant start,
            Instant end) {
        AccessibleBooking booking = new AccessibleBooking("helena", handbike, pickUp, returnHub,
                start, end, PRICE, CREATED_AT, TestPassengers.passengerFor(VehicleType.HANDBIKE));
        when(bookingRepository.findWithPassengerById(BOOKING_ID)).thenReturn(Optional.of(booking));
        return booking;
    }

    private AccessibleBooking todaysBookingAtRiverside() {
        riverside.addTechnician(technician(BRUNO));
        return bookingFound(riverside, riverside, today("10:00"), today("11:00"));
    }

    private void lockReturnsTheVehicle() {
        when(vehicleRepository.lockForChange(handbike)).then(returnsFirstArg());
    }

    @Test
    @Requirement("FM-36")
    void startsTodaysBookingAndTheVehicleLeavesItsDock() {
        AccessibleBooking booking = todaysBookingAtRiverside();
        lockReturnsTheVehicle();

        AccessibleBooking started = serviceAt(NINE, VALE_CLARO).start(BRUNO, BOOKING_ID);

        assertThat(started.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
        assertThat(started.getStartedAt()).isEqualTo(NINE);
        assertThat(handbike.getState()).isEqualTo(VehicleState.IN_USE);
        assertThat(handbike.getStation()).isNull();
        assertThat(started).isSameAs(booking);
        verify(vehicleRepository).lockForChange(handbike);
    }

    /** Any time of the booking's day in Vale Claro is fine; the no-show rule is US-19. */
    @ParameterizedTest(name = "booking starting at {0}, now 2026-12-14 09:00")
    @CsvSource({"2026-12-14T00:00:00Z", "2026-12-14T08:00:00Z", "2026-12-14T23:00:00Z"})
    @Requirement("FM-36")
    void startsAtAnyTimeOfTheBookingsDay(Instant start) {
        riverside.addTechnician(technician(BRUNO));
        AccessibleBooking booking =
                bookingFound(riverside, riverside, start, start.plusSeconds(1800));
        lockReturnsTheVehicle();

        serviceAt(NINE, VALE_CLARO).start(BRUNO, BOOKING_ID);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
    }

    @ParameterizedTest(name = "booking starting at {0}, now 2026-12-14 09:00")
    @CsvSource({"2026-12-13T23:00:00Z", "2026-12-15T00:00:00Z"})
    @Requirement("FM-36")
    void aBookingOfAnotherDayCannotStart(Instant start) {
        riverside.addTechnician(technician(BRUNO));
        AccessibleBooking booking =
                bookingFound(riverside, riverside, start, start.plusSeconds(1800));

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO).start(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationRefusedException.class)
                .hasMessageContaining("not today");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(handbike.getState()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    @Requirement("FM-36")
    void onlyATechnicianOfThePickUpHubCanStartIt() {
        Station harbour = Station.accessible("Harbour Hub", new GeoPoint(40.65, -8.66), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        harbour.addTechnician(technician("marta@valeclaro.test"));
        riverside.addTechnician(technician(BRUNO));
        AccessibleBooking booking =
                bookingFound(harbour, riverside, today("10:00"), today("11:00"));

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO).start(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationForbiddenException.class)
                .hasMessageContaining("Harbour Hub");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(vehicleRepository, never()).lockForChange(any());
    }

    @Test
    @Requirement("FM-36")
    void anUnknownBookingIsNotFound() {
        when(bookingRepository.findWithPassengerById(BOOKING_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO).start(BRUNO, BOOKING_ID))
                .isInstanceOf(AccessibleBookingNotFoundException.class);
    }

    @Test
    @Requirement("FM-36")
    void onlyAConfirmedBookingCanBeStarted() {
        AccessibleBooking booking = todaysBookingAtRiverside();
        booking.cancel(CREATED_AT);

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO).start(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationRefusedException.class)
                .hasMessageContaining("CANCELLED");
        assertThat(handbike.getState()).isEqualTo(VehicleState.AVAILABLE);
    }

    /** A vehicle still out on a late booking, or in maintenance, cannot be handed over. */
    @ParameterizedTest
    @CsvSource({"IN_USE", "MAINTENANCE"})
    @Requirement("FM-36")
    void aVehicleThatIsNotAvailableCannotBeHandedOver(VehicleState state) {
        AccessibleBooking booking = todaysBookingAtRiverside();
        handbike.setState(state);

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO).start(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationRefusedException.class)
                .hasMessageContaining("HB-01");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(vehicleRepository, never()).lockForChange(any());
    }

    /** Picked up at Riverside at 08:00, due back at Harbour at 09:00, where Bruno works. */
    private AccessibleBooking bookingOutToHarbour() {
        Station harbour = Station.accessible("Harbour Hub", new GeoPoint(40.65, -8.66), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        harbour.addTechnician(technician(BRUNO));
        AccessibleBooking booking =
                bookingFound(riverside, harbour, today("08:00"), today("09:00"));
        handbike.startUse();
        booking.start(today("08:00"));
        return booking;
    }

    @Test
    @Requirement("FM-36")
    void recordsAReturnOnTimeAndDocksTheVehicleAtTheReturnHub() {
        AccessibleBooking booking = bookingOutToHarbour();
        lockReturnsTheVehicle();

        serviceAt(NINE, VALE_CLARO).recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
        assertThat(booking.getReturnedAt()).isEqualTo(NINE);
        assertThat(booking.getReturnCondition()).isEqualTo(ReturnCondition.OK);
        assertThat(booking.isLate()).isFalse();
        assertThat(handbike.getState()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(handbike.getStation()).isSameAs(booking.getReturnStation());
        verify(vehicleRepository).lockForChange(handbike);
        verify(maintenanceTickets, never()).openByStaff(anyString(), anyString());
    }

    /** Due at 09:00: a return at 09:20 is recorded with its actual time and marked late. */
    @Test
    @Requirement("FM-36")
    void aLateReturnIsRecordedWithItsActualTime() {
        AccessibleBooking booking = bookingOutToHarbour();
        lockReturnsTheVehicle();
        Instant twentyPastNine = today("09:20");

        serviceAt(twentyPastNine, VALE_CLARO)
                .recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
        assertThat(booking.getReturnedAt()).isEqualTo(twentyPastNine);
        assertThat(booking.isLate()).isTrue();
    }

    @Test
    @Requirement("FM-36")
    void aFaultyVehicleGetsAStaffTicketWithWhatTheTechnicianFound() {
        AccessibleBooking booking = bookingOutToHarbour();
        lockReturnsTheVehicle();

        serviceAt(NINE, VALE_CLARO).recordReturn(BRUNO, BOOKING_ID, ReturnCondition.FAULTY,
                "  Brake cable loose ");

        assertThat(booking.getReturnCondition()).isEqualTo(ReturnCondition.FAULTY);
        verify(maintenanceTickets).openByStaff("HB-01",
                "Faulty at the return of booking 7: Brake cable loose");
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "'   '"}, nullValues = "NULL")
    @Requirement("FM-36")
    void aFaultyVehicleWithoutANoteStillGetsATicket(String note) {
        bookingOutToHarbour();
        lockReturnsTheVehicle();

        serviceAt(NINE, VALE_CLARO).recordReturn(BRUNO, BOOKING_ID, ReturnCondition.FAULTY,
                note);

        verify(maintenanceTickets).openByStaff("HB-01", "Faulty at the return of booking 7");
    }

    /** The late-return rule comes first, as for a faulty vehicle. */
    @Test
    @Requirement("FM-36")
    void aVehicleWithATicketOpenedDuringTheUseGoesToMaintenanceAtItsReturn() {
        AccessibleBooking booking = bookingOutToHarbour();
        lockReturnsTheVehicle();
        when(maintenanceTicketRepository.existsByVehicleAndStatus(handbike, TicketStatus.OPEN))
                .thenReturn(true);

        serviceAt(NINE, VALE_CLARO).recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
        InOrder order = inOrder(reallocation, unavailability);
        order.verify(reallocation).reallocateAfterLateReturn(booking);
        order.verify(unavailability).moveToMaintenance(handbike);
        verify(maintenanceTickets, never()).openByStaff(anyString(), anyString());
    }

    @Test
    @Requirement("FM-36")
    void aVehicleWithABatterySwapTaskOpenedDuringTheUseGoesToMaintenanceAtItsReturn() {
        bookingOutToHarbour();
        lockReturnsTheVehicle();
        when(batterySwapTaskRepository.existsByVehicleAndStatus(handbike, TaskStatus.OPEN))
                .thenReturn(true);

        serviceAt(NINE, VALE_CLARO).recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null);

        verify(unavailability).moveToMaintenance(handbike);
    }

    @Test
    @Requirement("FM-36")
    void aVehicleWithNothingOpenStaysInServiceAtItsReturn() {
        bookingOutToHarbour();
        lockReturnsTheVehicle();

        serviceAt(NINE, VALE_CLARO).recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null);

        assertThat(handbike.getState()).isEqualTo(VehicleState.AVAILABLE);
        verify(unavailability, never()).moveToMaintenance(any());
    }

    @Test
    @Requirement("FM-36")
    void onlyATechnicianOfTheReturnHubCanRecordTheReturn() {
        riverside.addTechnician(technician("marta@valeclaro.test"));
        AccessibleBooking booking = bookingOutToHarbour();

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO).recordReturn(
                "marta@valeclaro.test", BOOKING_ID, ReturnCondition.OK, null))
                .isInstanceOf(HubOperationForbiddenException.class)
                .hasMessageContaining("Harbour Hub");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
        assertThat(handbike.getState()).isEqualTo(VehicleState.IN_USE);
        verify(vehicleRepository, never()).lockForChange(any());
    }

    @Test
    @Requirement("FM-36")
    void onlyABookingInProgressCanBeReturned() {
        AccessibleBooking booking = todaysBookingAtRiverside();

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO)
                .recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null))
                .isInstanceOf(HubOperationRefusedException.class)
                .hasMessageContaining("CONFIRMED");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(vehicleRepository, never()).lockForChange(any());
        verify(maintenanceTickets, never()).openByStaff(anyString(), anyString());
    }

    @Test
    @Requirement("FM-36")
    void anUnknownBookingCannotBeReturned() {
        when(bookingRepository.findWithPassengerById(BOOKING_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO)
                .recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null))
                .isInstanceOf(AccessibleBookingNotFoundException.class);
    }

    /** BR23 sees the completed booking with its actual return time, before any fault ticket. */
    @Test
    @Requirement("FM-36")
    void aReturnAppliesTheLateReturnRuleBeforeTheFaultTicket() {
        AccessibleBooking booking = bookingOutToHarbour();
        lockReturnsTheVehicle();

        serviceAt(today("09:20"), VALE_CLARO)
                .recordReturn(BRUNO, BOOKING_ID, ReturnCondition.FAULTY, null);

        InOrder order = inOrder(reallocation, maintenanceTickets);
        order.verify(reallocation).reallocateAfterLateReturn(booking);
        order.verify(maintenanceTickets).openByStaff(eq("HB-01"), anyString());
        assertThat(booking.getReturnedAt()).isEqualTo(today("09:20"));
    }

    @Test
    @Requirement("FM-36")
    void aRefusedReturnReallocatesNothing() {
        todaysBookingAtRiverside();

        assertThatThrownBy(() -> serviceAt(NINE, VALE_CLARO)
                .recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null))
                .isInstanceOf(HubOperationRefusedException.class);
        verify(reallocation, never()).reallocateAfterLateReturn(any());
    }
    
    /** A pick-up is flagged once its passenger can be marked as no-show: 29:59 no, 30:00 yes. */
    @ParameterizedTest(name = "booked for 10:00, now {0}: overdue {1}")
    @CsvSource({"2026-12-14T10:29:59Z, false", "2026-12-14T10:30:00Z, true"})
    @Requirement("FM-37")
    void aPickUpIsOverdueOnceThePassengerCanBeMarkedAsNoShow(Instant now, boolean overdue) {
        agendaHas(List.of(booking(handbike, today("10:00"), today("11:00"))), List.of());

        HubAgendaEntry line = serviceAt(now, VALE_CLARO).agendaFor(BRUNO).get(0);

        assertThat(line.kind()).isEqualTo(Kind.PICK_UP);
        assertThat(line.overdue()).isEqualTo(overdue);
    }

    @ParameterizedTest(name = "booked for 10:00, marked at {0}")
    @CsvSource({"2026-12-14T10:30:00Z", "2026-12-14T15:00:00Z"})
    @Requirement("FM-37")
    void marksANoShowOnceThirtyMinutesHavePassedAndReleasesTheVehicle(Instant now) {
        AccessibleBooking booking = todaysBookingAtRiverside();

        AccessibleBooking noShow = serviceAt(now, VALE_CLARO).markNoShow(BRUNO, BOOKING_ID);

        assertThat(noShow).isSameAs(booking);
        assertThat(noShow.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
        assertThat(handbike.getState()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(handbike.getStation()).isSameAs(riverside);
        verify(vehicleRepository, never()).lockForChange(any());
    }

    @ParameterizedTest(name = "booked for 10:00, refused at {0}")
    @CsvSource({"2026-12-14T10:29:59Z", "2026-12-14T10:00:00Z", "2026-12-14T09:00:00Z"})
    @Requirement("FM-37")
    void refusesANoShowBeforeThirtyMinutesHavePassed(Instant now) {
        AccessibleBooking booking = todaysBookingAtRiverside();

        assertThatThrownBy(() -> serviceAt(now, VALE_CLARO).markNoShow(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationRefusedException.class)
                .hasMessage("Booking 7 can be marked as no-show from 10:30");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    /** The wait is configuration: with 15 minutes, 10:14:59 is refused and 10:15 accepted. */
    @Test
    @Requirement("FM-37")
    void usesTheConfiguredNoShowWait() {
        Duration quarterOfAnHour = Duration.ofMinutes(15);
        AccessibleBooking booking = todaysBookingAtRiverside();

        assertThatThrownBy(() -> serviceAt(Instant.parse("2026-12-14T10:14:59Z"), VALE_CLARO,
                quarterOfAnHour).markNoShow(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationRefusedException.class);
        serviceAt(today("10:15"), VALE_CLARO, quarterOfAnHour).markNoShow(BRUNO, BOOKING_ID);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
    }

    /** The time in the message is local to the bookings' zone: 10:30 UTC is 09:30 in the Azores. */
    @Test
    @Requirement("FM-37")
    void theRefusalGivesTheTimeInTheBookingsTimeZone() {
        todaysBookingAtRiverside();

        assertThatThrownBy(() -> serviceAt(today("10:00"), AZORES).markNoShow(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationRefusedException.class)
                .hasMessage("Booking 7 can be marked as no-show from 09:30");
    }

    @Test
    @Requirement("FM-37")
    void onlyATechnicianOfThePickUpHubCanMarkANoShow() {
        Station harbour = Station.accessible("Harbour Hub", new GeoPoint(40.65, -8.66), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        harbour.addTechnician(technician(BRUNO));
        AccessibleBooking booking =
                bookingFound(riverside, harbour, today("10:00"), today("11:00"));

        assertThatThrownBy(() -> serviceAt(today("10:30"), VALE_CLARO)
                .markNoShow(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationForbiddenException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    @Requirement("FM-37")
    void onlyAConfirmedBookingCanBeMarkedAsNoShow() {
        AccessibleBooking booking = todaysBookingAtRiverside();
        booking.start(today("10:05"));

        assertThatThrownBy(() -> serviceAt(today("10:40"), VALE_CLARO)
                .markNoShow(BRUNO, BOOKING_ID))
                .isInstanceOf(HubOperationRefusedException.class)
                .hasMessage("Booking 7 is IN_PROGRESS, not CONFIRMED");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
    }

    @Test
    @Requirement("FM-37")
    void anUnknownBookingCannotBeMarkedAsNoShow() {
        when(bookingRepository.findWithPassengerById(BOOKING_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceAt(today("10:30"), VALE_CLARO)
                .markNoShow(BRUNO, BOOKING_ID))
                .isInstanceOf(AccessibleBookingNotFoundException.class);
    }
}