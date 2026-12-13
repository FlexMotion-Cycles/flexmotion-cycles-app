package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.config.IndicatorsProperties;
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidIndicatorsPeriodException;

@ExtendWith(MockitoExtension.class)
class ContractIndicatorsServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final Duration SLA = Duration.ofHours(48);
    private static final IndicatorsProperties INDICATORS = new IndicatorsProperties(LISBON,
            LocalTime.of(7, 0), LocalTime.of(22, 0), new BigDecimal("0.90"));
    private static final MaintenanceProperties MAINTENANCE =
            new MaintenanceProperties(SLA, Duration.ofMinutes(5), Duration.ofHours(8));
    private static final long FLEET = 10;
    private static final int MAX_TRIP_MINUTES = 90;
    private static final TripCost NO_COST = new TripCost(BigDecimal.ZERO, 0, 0,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private AccessibleBookingRepository accessibleBookingRepository;

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private BatterySwapTaskRepository batterySwapTaskRepository;

    private ContractIndicatorsService service;
    private Station central;

    @BeforeEach
    void setUp() {
        service = new ContractIndicatorsService(vehicleRepository, tripRepository,
                accessibleBookingRepository, maintenanceTicketRepository,
                batterySwapTaskRepository, INDICATORS, MAINTENANCE,
                Clock.fixed(NOW, ZoneOffset.UTC));
        central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
    }

    @ParameterizedTest(name = "{0} h out of service: {1} %, target met: {2}")
    @CsvSource({"15, 90.00, true", "16, 89.33, false"})
    @Requirement("FM-42")
    void availabilityFollowsTheSlaTargetBoundary(int hours, String availability, boolean met) {
        fleetOf(FLEET);
        ticketsOpenDuringThePeriod(
                closedTicket(vehicle(1L), at(DAY, 7), at(DAY, 22)),
                closedTicket(vehicle(2L), at(DAY, 7),
                        at(DAY, 7).plus(Duration.ofHours(hours - 15L))));

        BusinessIndicators indicators = service.businessIndicators(DAY, DAY);

        assertThat(indicators.availability()).isEqualByComparingTo(availability);
        assertThat(indicators.availabilityTarget()).isEqualByComparingTo("90.00");
        assertThat(indicators.availabilityTargetMet()).isEqualTo(met);
    }

    @Test
    @Requirement("FM-42")
    void timeOutOfServiceOutsideServiceHoursDoesNotCount() {
        fleetOf(FLEET);
        ticketsOpenDuringThePeriod(
                closedTicket(vehicle(1L), at(DAY, 22), at(DAY.plusDays(1), 7)));

        assertThat(service.businessIndicators(DAY, DAY.plusDays(1)).availability())
                .isEqualByComparingTo("100.00");
    }

    @Test
    @Requirement("FM-42")
    void aTicketAndABatterySwapOfTheSameVehicleAtOnceCountOnce() {
        fleetOf(FLEET);
        Vehicle vehicle = vehicle(1L);
        ticketsOpenDuringThePeriod(closedTicket(vehicle, at(DAY, 7), at(DAY, 12)));
        BatterySwapTask swap = new BatterySwapTask(vehicle, at(DAY, 10));
        swap.complete(technician(), at(DAY, 14));
        when(batterySwapTaskRepository.findOverlapping(any(), any())).thenReturn(List.of(swap));

        assertThat(service.businessIndicators(DAY, DAY).availability())
                .isEqualByComparingTo("95.33");
    }

    @Test
    @Requirement("FM-42")
    void todayCountsOnlyUntilNowAndAnOpenTicketUntilNow() {
        LocalDate today = LocalDate.of(2026, 12, 10);
        fleetOf(FLEET);
        ticketsOpenDuringThePeriod(
                new MaintenanceTicket(vehicle(1L), TicketOrigin.STAFF, at(today, 7), SLA));

        assertThat(service.businessIndicators(today, today).availability())
                .isEqualByComparingTo("90.00");
    }

    @Test
    @Requirement("FM-42")
    void utilisationIsTheTimeInUseDuringServiceHoursOverTheFleetServiceTime() {
        fleetOf(FLEET);
        when(tripRepository.findStartedOverlapping(any(), any())).thenReturn(List.of(
                endedTrip(vehicle(1L), at(DAY, 8), at(DAY, 20)),
                endedTrip(vehicle(2L), at(DAY, 21), at(DAY, 23))));
        when(accessibleBookingRepository.findOverlapping(any(), any(), any())).thenReturn(
                List.of(booking(vehicle(3L), at(DAY, 5), at(DAY, 9))));

        assertThat(service.businessIndicators(DAY, DAY).utilisation())
                .isEqualByComparingTo("10.00");
    }

    @Test
    @Requirement("FM-42")
    void usesPerDayCountTheTripsAndTheBookingsThatAreUsesOverTheDaysOfThePeriod() {
        Instant start = at(DAY, 0);
        Instant end = at(DAY.plusDays(3), 0);
        when(tripRepository.countByStartedAtGreaterThanEqualAndStartedAtLessThan(start, end))
                .thenReturn(4L);
        when(accessibleBookingRepository
                .countByStartsAtGreaterThanEqualAndStartsAtLessThanAndStatusNotIn(start, end,
                        EnumSet.of(BookingStatus.CANCELLED, BookingStatus.NO_SHOW)))
                .thenReturn(2L);

        assertThat(service.businessIndicators(DAY, DAY.plusDays(2)).usesPerDay())
                .isEqualByComparingTo("2.00");
    }

    @ParameterizedTest(name = "repaired after {0} min: SLA met {1}")
    @CsvSource({"2880, true", "2881, false"})
    @Requirement("FM-42")
    void meanTimeToRepairFollowsTheSlaBoundary(long minutes, boolean met) {
        ticketsClosedDuringThePeriod(closedTicket(vehicle(1L), at(DAY, 8),
                at(DAY, 8).plus(Duration.ofMinutes(minutes))));

        BusinessIndicators indicators = service.businessIndicators(DAY, DAY.plusDays(2));

        assertThat(indicators.meanTimeToRepair()).isEqualTo(Duration.ofMinutes(minutes));
        assertThat(indicators.repairSla()).isEqualTo(SLA);
        assertThat(indicators.repairSlaMet()).isEqualTo(met);
    }

    @Test
    @Requirement("FM-42")
    void meanTimeToRepairIsTheAverageOfTheTicketsClosedInThePeriod() {
        ticketsClosedDuringThePeriod(
                closedTicket(vehicle(1L), at(DAY, 8), at(DAY, 8).plus(Duration.ofHours(24))),
                closedTicket(vehicle(2L), at(DAY, 9), at(DAY, 9).plus(Duration.ofHours(38))));

        assertThat(service.businessIndicators(DAY, DAY.plusDays(2)).meanTimeToRepair())
                .isEqualTo(Duration.ofHours(31));
    }

    @Test
    @Requirement("FM-42")
    void withoutFleetOrRepairsThereIsNothingToMeasure() {
        BusinessIndicators indicators = service.businessIndicators(DAY, DAY);

        assertThat(indicators.availability()).isNull();
        assertThat(indicators.availabilityTargetMet()).isNull();
        assertThat(indicators.utilisation()).isNull();
        assertThat(indicators.meanTimeToRepair()).isNull();
        assertThat(indicators.repairSlaMet()).isNull();
    }

    @ParameterizedTest(name = "{0} to {1} is refused")
    @CsvSource({"2026-12-02, 2026-12-01", "2026-12-01, 2026-12-11"})
    @Requirement("FM-42")
    void refusesAPeriodThatEndsBeforeItStartsOrAfterToday(LocalDate from, LocalDate to) {
        assertThatThrownBy(() -> service.businessIndicators(from, to))
                .isInstanceOf(InvalidIndicatorsPeriodException.class);
    }

    private void fleetOf(long vehicles) {
        when(vehicleRepository.countByStatusNot(VehicleStatus.REMOVED)).thenReturn(vehicles);
    }

    private void ticketsOpenDuringThePeriod(MaintenanceTicket... tickets) {
        when(maintenanceTicketRepository.findOverlapping(any(), any()))
                .thenReturn(List.of(tickets));
    }

    private void ticketsClosedDuringThePeriod(MaintenanceTicket... tickets) {
        when(maintenanceTicketRepository
                .findByClosedAtGreaterThanEqualAndClosedAtLessThan(any(), any()))
                .thenReturn(List.of(tickets));
    }

    private Vehicle vehicle(long id) {
        Vehicle vehicle = new Vehicle("EB-" + id, VehicleType.E_BIKE, central);
        ReflectionTestUtils.setField(vehicle, "id", id);
        return vehicle;
    }

    private Trip endedTrip(Vehicle vehicle, Instant startedAt, Instant endedAt) {
        Trip trip = new Trip("ines", vehicle, startedAt);
        trip.start(startedAt, MAX_TRIP_MINUTES);
        trip.end(endedAt, central, NO_COST);
        return trip;
    }

    private AccessibleBooking booking(Vehicle vehicle, Instant startsAt, Instant endsAt) {
        return new AccessibleBooking("rui", vehicle, central, central, startsAt, endsAt,
                new BigDecimal("5.00"), startsAt.minus(Duration.ofDays(1)),
                TestPassengers.passengerFor(VehicleType.HANDBIKE));
    }

    private static MaintenanceTicket closedTicket(Vehicle vehicle, Instant openedAt,
            Instant closedAt) {
        MaintenanceTicket ticket =
                new MaintenanceTicket(vehicle, TicketOrigin.STAFF, openedAt, SLA);
        ticket.close(closedAt);
        return ticket;
    }

    private static User technician() {
        return new User("Bruno", "bruno@valeclaro.test", "hash", LocalDate.of(1988, 6, 1));
    }

    private static Instant at(LocalDate day, int hour) {
        return day.atTime(hour, 0).atZone(LISBON).toInstant();
    }
}
