package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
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
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@ExtendWith(MockitoExtension.class)
class OperatorDashboardServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T08:30:00Z");
    /** Saturday 16:25, so the 48 h deadline is Monday 16:25 (scenario C6). */
    private static final Instant OPENED_AT = Instant.parse("2026-12-05T16:25:00Z");
    private static final Duration SLA = Duration.ofHours(48);
    private static final MaintenanceProperties MAINTENANCE =
            new MaintenanceProperties(SLA, Duration.ofMinutes(5), Duration.ofHours(8));
    private static final GeoPoint POSITION = new GeoPoint(40.6410, -8.6540);

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private StationRepository stationRepository;

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private BatterySwapTaskRepository batterySwapTaskRepository;


    private Station townHall;
    private Station central;

    @BeforeEach
    void setUp() {
        townHall = station(1L, "Town Hall Square", 3);
        central = station(2L, "Central Station", 10);
    }

    @Test
    @Requirement("FM-23")
    void snapshotIsTakenAtTheClockTime() {
        assertThat(serviceAt(NOW).dashboard().generatedAt()).isEqualTo(NOW);
    }

    @Test
    @Requirement("FM-23")
    void countsTheFleetByStateIncludingStatesWithoutVehicles() {
        fleet(vehicle("EB-01", townHall, VehicleState.AVAILABLE),
                vehicle("EB-02", central, VehicleState.AVAILABLE),
                vehicle("EB-03", townHall, VehicleState.MAINTENANCE),
                inUse("EB-04", central));

        assertThat(serviceAt(NOW).dashboard().vehiclesByState()).containsExactly(
                entry(VehicleStatus.AVAILABLE, 2L),
                entry(VehicleStatus.RESERVED, 0L),
                entry(VehicleStatus.IN_USE, 1L),
                entry(VehicleStatus.MAINTENANCE, 1L),
                entry(VehicleStatus.REMOVED, 0L));
    }

    @Test
    @Requirement("FM-23")
    void stationOccupancyCountsOnlyTheVehiclesThatTakeADock() {
        when(stationRepository.findAllByOrderByNameAsc()).thenReturn(List.of(central, townHall));
        fleet(vehicle("EB-01", townHall, VehicleState.AVAILABLE),
                vehicle("EB-02", townHall, VehicleState.RESERVED),
                vehicle("EB-03", townHall, VehicleState.MAINTENANCE),
                vehicle("EB-04", townHall, VehicleState.REMOVED),
                inUse("EB-05", townHall),
                vehicle("EB-06", central, VehicleState.AVAILABLE));

        List<StationOccupancy> stations = serviceAt(NOW).dashboard().stations();

        assertThat(stations).extracting(StationOccupancy::station)
                .containsExactly(central, townHall);
        assertThat(stations.get(0).docked()).isEqualTo(1);
        assertThat(stations.get(1).docked()).isEqualTo(3);
        assertThat(stations.get(1).dockedByState()).containsExactly(
                entry(VehicleStatus.AVAILABLE, 1L),
                entry(VehicleStatus.RESERVED, 1L),
                entry(VehicleStatus.MAINTENANCE, 1L));
    }

    @Test
    @Requirement("FM-23")
    void stationWithoutVehiclesHasNoDockTaken() {
        when(stationRepository.findAllByOrderByNameAsc()).thenReturn(List.of(central));

        assertThat(serviceAt(NOW).dashboard().stations()).singleElement()
                .satisfies(occupancy -> {
                    assertThat(occupancy.docked()).isZero();
                    assertThat(occupancy.dockedByState()).containsOnlyKeys(
                            VehicleStatus.AVAILABLE, VehicleStatus.RESERVED,
                            VehicleStatus.MAINTENANCE);
                });
    }

    @ParameterizedTest(name = "battery {0}% reported: low battery = {1}")
    @CsvSource({"19, true", "20, false"})
    @Requirement("FM-23")
    void flagsABatteryBelowTheCriticalLevelOfTheLatestReading(int battery, boolean lowBattery) {
        Vehicle ebike = vehicle("EB-01", central, VehicleState.AVAILABLE);
        ebike.applyTelemetry(new TelemetryReading("EB-01", NOW.minusSeconds(60), battery,
                POSITION, true, null));
        fleet(ebike);

        FleetVehicle shown = serviceAt(NOW).dashboard().vehicles().get(0);

        assertThat(shown.vehicle()).isSameAs(ebike);
        assertThat(shown.batteryLevel()).isEqualTo(battery);
        assertThat(shown.lowBattery()).isEqualTo(lowBattery);
    }

    @Test
    @Requirement("FM-23")
    void vehicleWithoutTelemetryShowsNoBatteryAndIsNotFlagged() {
        fleet(vehicle("EB-01", central, VehicleState.AVAILABLE));

        FleetVehicle shown = serviceAt(NOW).dashboard().vehicles().get(0);

        assertThat(shown.batteryLevel()).isNull();
        assertThat(shown.lowBattery()).isFalse();
    }

    @Test
    @Requirement("FM-23")
    void listsTheOpenTicketsInDeadlineOrder() {
        MaintenanceTicket dueFirst = ticketOpenedAt(OPENED_AT);
        MaintenanceTicket dueLater = ticketOpenedAt(OPENED_AT.plus(Duration.ofHours(20)));
        openTickets(dueFirst, dueLater);

        assertThat(serviceAt(NOW).dashboard().openTickets())
                .extracting(OpenTicketSummary::ticket)
                .containsExactly(dueFirst, dueLater);
    }

    @ParameterizedTest(name = "{0}, no technician: alert = {2}")
    @CsvSource({
        "8 h 01 min before the deadline, PT8H1M, false",
        "8 h 00 min before the deadline, PT8H,   true",
        "at the deadline,                PT0S,   true",
        "1 h after the deadline,         -PT1H,  true"
    })
    @Requirement("FM-23")
    void ticketWithoutATechnicianRaisesAnAlertEightHoursBeforeItsDeadline(String moment,
            Duration beforeDeadline, boolean alert) {
        MaintenanceTicket ticket = ticketOpenedAt(OPENED_AT);
        openTickets(ticket);

        Instant now = ticket.getDeadline().minus(beforeDeadline);

        assertThat(serviceAt(now).dashboard().openTickets()).singleElement()
                .extracting(OpenTicketSummary::slaAlert).isEqualTo(alert);
    }

    @Test
    @Requirement("FM-23")
    void ticketWithATechnicianRaisesNoAlertEvenWhenOverdue() {
        MaintenanceTicket ticket = ticketOpenedAt(OPENED_AT);
        ticket.assignTo(new User("Carlos", "carlos@valeclaro.test", "hash",
                LocalDate.of(1990, 1, 1)));
        openTickets(ticket);

        Instant now = ticket.getDeadline().plusSeconds(1);

        assertThat(serviceAt(now).dashboard().openTickets()).singleElement()
                .extracting(OpenTicketSummary::slaAlert).isEqualTo(false);
    }

    @Test
    @Requirement("FM-23")
    void listsTheOpenBatterySwapTasksTheOldestFirst() {
        BatterySwapTask oldest = new BatterySwapTask(
                vehicle("EB-02", central, VehicleState.MAINTENANCE), OPENED_AT);
        BatterySwapTask newest = new BatterySwapTask(inUse("EB-01", townHall), NOW);
        when(batterySwapTaskRepository.findByStatusOrderByCreatedAtAscIdAsc(TaskStatus.OPEN))
                .thenReturn(List.of(oldest, newest));

        assertThat(serviceAt(NOW).dashboard().openSwapTasks()).containsExactly(oldest, newest);
    }

    private OperatorDashboardService serviceAt(Instant now) {
        return new OperatorDashboardService(vehicleRepository, stationRepository,
                maintenanceTicketRepository, batterySwapTaskRepository, MAINTENANCE,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private void fleet(Vehicle... vehicles) {
        when(vehicleRepository.findAllByOrderByCodeAsc()).thenReturn(List.of(vehicles));
    }

    private void openTickets(MaintenanceTicket... tickets) {
        when(maintenanceTicketRepository.findByStatusOrderByDeadlineAscIdAsc(TicketStatus.OPEN))
                .thenReturn(List.of(tickets));
    }

    private MaintenanceTicket ticketOpenedAt(Instant openedAt) {
        return new MaintenanceTicket(vehicle("WB-03", central, VehicleState.MAINTENANCE),
                TicketOrigin.STAFF, openedAt, SLA);
    }

    private static Station station(long id, String name, int capacity) {
        Station station = new Station(name, 40.6405, -8.6538, capacity, StationType.CONVENTIONAL);
        ReflectionTestUtils.setField(station, "id", id);
        return station;
    }

    private static Vehicle vehicle(String code, Station station, VehicleState state) {
        Vehicle vehicle = new Vehicle(code, VehicleType.E_BIKE, station);
        vehicle.setState(state);
        return vehicle;
    }

    /** IN_USE leaves the dock, so the vehicle has no station any more. */
    private static Vehicle inUse(String code, Station from) {
        Vehicle vehicle = new Vehicle(code, VehicleType.E_BIKE, from);
        vehicle.startUse();
        return vehicle;
    }
}