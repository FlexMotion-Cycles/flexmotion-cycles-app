package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.nullValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.FleetVehicle;
import pt.ua.tqs.flexmotion_cycles.services.OpenTicketSummary;
import pt.ua.tqs.flexmotion_cycles.services.OperatorDashboard;
import pt.ua.tqs.flexmotion_cycles.services.OperatorDashboardService;
import pt.ua.tqs.flexmotion_cycles.services.StationOccupancy;

@WebMvcTest(OperatorDashboardController.class)
@Import(SecurityConfig.class)
class OperatorDashboardControllerTest {

    private static final String DASHBOARD_URL = "/api/operator/dashboard";
    private static final Instant NOW = Instant.parse("2026-12-07T08:25:00Z");
    private static final Instant OPENED_AT = Instant.parse("2026-12-05T16:25:00Z");
    private static final Duration SLA = Duration.ofHours(48);
    private static final GeoPoint POSITION = new GeoPoint(40.6410, -8.6540);

    private final MockMvc mockMvc;

    @MockitoBean
    private OperatorDashboardService dashboardService;

    @Autowired
    OperatorDashboardControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-23")
    void operatorSeesTheFleetTheStationOccupancyAndTheOpenTickets() throws Exception {
        Station central = station();
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, central);
        ebike.applyTelemetry(new TelemetryReading("EB-01", NOW.minusSeconds(60), 19, POSITION,
                true, null));
        MaintenanceTicket ticket = ticket(ebike);
        dashboardReturns(new OperatorDashboard(NOW, counts(VehicleStatus.AVAILABLE, 1L),
                List.of(new StationOccupancy(central, counts(VehicleStatus.AVAILABLE, 1L))),
                List.of(new FleetVehicle(ebike, 19, true)),
                List.of(new OpenTicketSummary(ticket, true)), List.of()));

        mockMvc.perform(get(DASHBOARD_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedAt").value("2026-12-07T08:25:00Z"))
                .andExpect(jsonPath("$.vehiclesByState.AVAILABLE").value(1))
                .andExpect(jsonPath("$.vehiclesByState.REMOVED").value(0))
                .andExpect(jsonPath("$.stations[0].id").value(2))
                .andExpect(jsonPath("$.stations[0].name").value("Central Station"))
                .andExpect(jsonPath("$.stations[0].type").value("CONVENTIONAL"))
                .andExpect(jsonPath("$.stations[0].dockCapacity").value(10))
                .andExpect(jsonPath("$.stations[0].docked").value(1))
                .andExpect(jsonPath("$.stations[0].dockedByState.AVAILABLE").value(1))
                .andExpect(jsonPath("$.vehicles[0].code").value("EB-01"))
                .andExpect(jsonPath("$.vehicles[0].type").value("E_BIKE"))
                .andExpect(jsonPath("$.vehicles[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.vehicles[0].station").value("Central Station"))
                .andExpect(jsonPath("$.vehicles[0].batteryLevel").value(19))
                .andExpect(jsonPath("$.vehicles[0].lowBattery").value(true))
                .andExpect(jsonPath("$.vehicles[0].latitude").value(40.6410))
                .andExpect(jsonPath("$.vehicles[0].longitude").value(-8.6540))
                .andExpect(jsonPath("$.vehicles[0].lastTelemetryAt")
                        .value("2026-12-07T08:24:00Z"))
                .andExpect(jsonPath("$.openTickets[0].id").value(5))
                .andExpect(jsonPath("$.openTickets[0].vehicleCode").value("EB-01"))
                .andExpect(jsonPath("$.openTickets[0].origin").value("STAFF"))
                .andExpect(jsonPath("$.openTickets[0].openedAt").value("2026-12-05T16:25:00Z"))
                .andExpect(jsonPath("$.openTickets[0].deadline").value("2026-12-07T16:25:00Z"))
                .andExpect(jsonPath("$.openTickets[0].technician").value(nullValue()))
                .andExpect(jsonPath("$.openTickets[0].slaAlert").value(true))
                .andExpect(jsonPath("$.openSwapTasks").isEmpty());
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-23")
    void openBatterySwapTasksShowWhereTheVehicleIs() throws Exception {
        Vehicle docked = new Vehicle("EB-01", VehicleType.E_BIKE, 19, station());
        Vehicle riding = new Vehicle("EB-02", VehicleType.E_BIKE, 18, station());
        riding.startUse();
        dashboardReturns(new OperatorDashboard(NOW, counts(VehicleStatus.IN_USE, 1L),
                List.of(), List.of(), List.of(),
                List.of(swapTask(7L, docked, OPENED_AT), swapTask(8L, riding, NOW))));

        mockMvc.perform(get(DASHBOARD_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openSwapTasks[0].id").value(7))
                .andExpect(jsonPath("$.openSwapTasks[0].vehicleCode").value("EB-01"))
                .andExpect(jsonPath("$.openSwapTasks[0].vehicleStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.openSwapTasks[0].station").value("Central Station"))
                .andExpect(jsonPath("$.openSwapTasks[0].batteryLevel").value(19))
                .andExpect(jsonPath("$.openSwapTasks[0].createdAt")
                        .value("2026-12-05T16:25:00Z"))
                .andExpect(jsonPath("$.openSwapTasks[1].vehicleStatus").value("IN_USE"))
                .andExpect(jsonPath("$.openSwapTasks[1].station").value(nullValue()));
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-23")
    void vehicleWithoutTelemetryHasNoBatteryNorPosition() throws Exception {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, station());
        ebike.startUse();
        dashboardReturns(new OperatorDashboard(NOW, counts(VehicleStatus.IN_USE, 1L),
                List.of(), List.of(new FleetVehicle(ebike, null, false)), List.of(),
                List.of()));

        mockMvc.perform(get(DASHBOARD_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicles[0].status").value("IN_USE"))
                .andExpect(jsonPath("$.vehicles[0].station").value(nullValue()))
                .andExpect(jsonPath("$.vehicles[0].batteryLevel").value(nullValue()))
                .andExpect(jsonPath("$.vehicles[0].lowBattery").value(false))
                .andExpect(jsonPath("$.vehicles[0].latitude").value(nullValue()))
                .andExpect(jsonPath("$.vehicles[0].longitude").value(nullValue()))
                .andExpect(jsonPath("$.vehicles[0].lastTelemetryAt").value(nullValue()));
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-23")
    void ticketWithATechnicianShowsWhoIsOnIt() throws Exception {
        MaintenanceTicket ticket = ticket(new Vehicle("EB-01", VehicleType.E_BIKE, station()));
        ticket.assignTo(new User("Carlos", "carlos@valeclaro.test", "hash",
                LocalDate.of(1990, 1, 1)));
        dashboardReturns(new OperatorDashboard(NOW, counts(VehicleStatus.MAINTENANCE, 1L),
                List.of(), List.of(), List.of(new OpenTicketSummary(ticket, false)),
                List.of()));

        mockMvc.perform(get(DASHBOARD_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openTickets[0].technician").value("carlos@valeclaro.test"))
                .andExpect(jsonPath("$.openTickets[0].slaAlert").value(false));
    }

    @Test
    @Requirement("FM-23")
    void dashboardRequiresAuthentication() throws Exception {
        mockMvc.perform(get(DASHBOARD_URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(dashboardService);
    }

    @ParameterizedTest(name = "{0} is forbidden")
    @ValueSource(strings = {"END_USER", "CLIENT_MANAGER", "ADMIN"})
    @Requirement("FM-23")
    void otherRolesCannotSeeTheOperatorDashboard(String role) throws Exception {
        mockMvc.perform(get(DASHBOARD_URL).with(user("someone").roles(role)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(dashboardService);
    }

    private void dashboardReturns(OperatorDashboard dashboard) {
        when(dashboardService.dashboard()).thenReturn(dashboard);
    }

    /** Counts by state, every state at 0 except the given one. */
    private static Map<VehicleStatus, Long> counts(VehicleStatus status, long count) {
        Map<VehicleStatus, Long> counts = new EnumMap<>(VehicleStatus.class);
        for (VehicleStatus each : VehicleStatus.values()) {
            counts.put(each, 0L);
        }
        counts.put(status, count);
        return counts;
    }

    private static Station station() {
        Station station =
                new Station("Central Station", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
        ReflectionTestUtils.setField(station, "id", 2L);
        return station;
    }

    private static BatterySwapTask swapTask(long id, Vehicle vehicle, Instant createdAt) {
        BatterySwapTask task = new BatterySwapTask(vehicle, createdAt);
        ReflectionTestUtils.setField(task, "id", id);
        return task;
    }

    private static MaintenanceTicket ticket(Vehicle vehicle) {
        MaintenanceTicket ticket = new MaintenanceTicket(vehicle, TicketOrigin.STAFF, OPENED_AT,
                SLA);
        ReflectionTestUtils.setField(ticket, "id", 5L);
        return ticket;
    }
}