package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.ActiveTripSummary;
import pt.ua.tqs.flexmotion_cycles.services.PastTripSummary;
import pt.ua.tqs.flexmotion_cycles.services.ReservationSummary;
import pt.ua.tqs.flexmotion_cycles.services.UserDashboardService;

@WebMvcTest(UserDashboardController.class)
@Import(SecurityConfig.class)
class UserDashboardControllerTest {

    private static final String[] DASHBOARD_PATHS =
            {"/api/trips/active", "/api/trips", "/api/reservations"};
    private static final Instant OPENED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final int MAX_TRIP_MINUTES = 90;
    private static final BigDecimal NO_FINES = new BigDecimal("0.00");
    private static final TripCost ENDED_COST = new TripCost(new BigDecimal("1.00"), 61, 0,
            new BigDecimal("9.15"), new BigDecimal("0.00"), new BigDecimal("0.00"),
            new BigDecimal("10.15"));

    private final MockMvc mockMvc;

    @MockitoBean
    private UserDashboardService dashboardService;

    @Autowired
    UserDashboardControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-31")
    void activeTripShowsItsRunningCost() throws Exception {
        Trip trip = new Trip("ines", centralEbike(), OPENED_AT);
        trip.start(OPENED_AT, MAX_TRIP_MINUTES);
        TripCost runningCost = new TripCost(new BigDecimal("1.00"), 10, 0,
                new BigDecimal("1.50"), new BigDecimal("0.00"), new BigDecimal("0.00"),
                new BigDecimal("2.50"));
        when(dashboardService.activeTrip("ines"))
                .thenReturn(Optional.of(new ActiveTripSummary(trip, runningCost, NO_FINES)));

        mockMvc.perform(get("/api/trips/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleCode").value("EB-01"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.startedAt").value("2026-11-22T10:00:00Z"))
                .andExpect(jsonPath("$.runningCost.billedMinutes").value(10))
                .andExpect(content().string(containsString("\"total\":2.50")));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-31")
    void tripWaitingForTheLockHasNoRunningCost() throws Exception {
        Trip trip = new Trip("ines", centralEbike(), OPENED_AT);
        when(dashboardService.activeTrip("ines"))
                .thenReturn(Optional.of(new ActiveTripSummary(trip, null, NO_FINES)));

        mockMvc.perform(get("/api/trips/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNLOCK_REQUESTED"))
                .andExpect(jsonPath("$.runningCost").value(nullValue()));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-31")
    void noTripInProgressReturnsNoContent() throws Exception {
        when(dashboardService.activeTrip("ines")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/trips/active"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-31")
    void pastTripsShowTheBreakdownDepositFinesAndAmountOwed() throws Exception {
        Trip trip = endedTrip(7L);
        Payment deposit = new Payment(PaymentType.DEPOSIT, new BigDecimal("10.00"), card(), trip,
                OPENED_AT);
        deposit.markAuthorized("pi_deposit");
        deposit.markCaptured("pi_deposit", new BigDecimal("10.00"));
        when(dashboardService.pastTrips("ines")).thenReturn(List.of(new PastTripSummary(
                trip, deposit, new BigDecimal("0.00"), new BigDecimal("0.15"))));

        mockMvc.perform(get("/api/trips"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].vehicleCode").value("EB-01"))
                .andExpect(jsonPath("$[0].endStationName").value("Central"))
                .andExpect(jsonPath("$[0].cost.billedMinutes").value(61))
                .andExpect(jsonPath("$[0].cost.overtimeMinutes").value(0))
                .andExpect(jsonPath("$[0].depositStatus").value("CAPTURED"))
                .andExpect(jsonPath("$[0].pending").value(true))
                .andExpect(content().string(containsString("\"unlockFee\":1.00")))
                .andExpect(content().string(containsString("\"reservationFee\":0.00")))
                .andExpect(content().string(containsString("\"total\":10.15")))
                .andExpect(content().string(containsString("\"depositAmount\":10.00")))
                .andExpect(content().string(containsString("\"fines\":0.00")))
                .andExpect(content().string(containsString("\"pendingAmount\":0.15")))
                .andExpect(content().string(not(containsString("pi_deposit"))));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-31")
    void pastTripWithoutDepositHasNoDepositFields() throws Exception {
        when(dashboardService.pastTrips("ines")).thenReturn(List.of(new PastTripSummary(
                endedTrip(7L), null, new BigDecimal("0.00"), new BigDecimal("0.00"))));

        mockMvc.perform(get("/api/trips"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].depositAmount").value(nullValue()))
                .andExpect(jsonPath("$[0].depositStatus").value(nullValue()))
                .andExpect(jsonPath("$[0].pending").value(false));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-31")
    void reservationsShowTheirStatusFeeAndAmountOwed() throws Exception {
        Reservation expired = new Reservation("ines", centralEbike(), OPENED_AT,
                Duration.ofMinutes(15), new BigDecimal("0.50"));
        ReflectionTestUtils.setField(expired, "id", 3L);
        expired.expire(expired.getExpiresAt());
        when(dashboardService.reservations("ines")).thenReturn(
                List.of(new ReservationSummary(expired, new BigDecimal("0.50"))));

        mockMvc.perform(get("/api/reservations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].vehicleCode").value("EB-01"))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                .andExpect(jsonPath("$[0].expiresAt").value("2026-11-22T10:15:00Z"))
                .andExpect(jsonPath("$[0].pending").value(true))
                .andExpect(content().string(containsString("\"fee\":0.50")))
                .andExpect(content().string(containsString("\"pendingAmount\":0.50")));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-30")
    void activeTripShowsTheImproperParkingFine() throws Exception {
        Trip trip = new Trip("ines", centralEbike(), OPENED_AT);
        trip.start(OPENED_AT, MAX_TRIP_MINUTES);
        when(dashboardService.activeTrip("ines")).thenReturn(Optional.of(
                new ActiveTripSummary(trip, null, new BigDecimal("30.00"))));

        mockMvc.perform(get("/api/trips/active"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"fines\":30.00")));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-30")
    void pastTripSaysWhetherItEndedInTheOverflowZone() throws Exception {
        Trip trip = new Trip("ines", centralEbike(), OPENED_AT);
        trip.start(OPENED_AT, MAX_TRIP_MINUTES);
        trip.endInOverflow(OPENED_AT.plus(Duration.ofMinutes(61)), trip.getStartStation(),
                ENDED_COST);
        ReflectionTestUtils.setField(trip, "id", 8L);
        when(dashboardService.pastTrips("ines")).thenReturn(List.of(new PastTripSummary(
                trip, null, new BigDecimal("0.00"), new BigDecimal("0.00"))));

        mockMvc.perform(get("/api/trips"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].endStationName").value("Central"))
                .andExpect(jsonPath("$[0].endedInOverflow").value(true));
    }

    @Test
    @Requirement("FM-31")
    void dashboardRequiresAuthentication() throws Exception {
        for (String path : DASHBOARD_PATHS) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(dashboardService);
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-31")
    void otherRolesCannotSeeAnEndUserDashboard() throws Exception {
        for (String path : DASHBOARD_PATHS) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(dashboardService);
    }

    private static Vehicle centralEbike() {
        Station central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
        return new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
    }

    private static Trip endedTrip(Long id) {
        Vehicle ebike = centralEbike();
        Trip trip = new Trip("ines", ebike, OPENED_AT);
        trip.start(OPENED_AT, MAX_TRIP_MINUTES);
        trip.end(OPENED_AT.plus(Duration.ofMinutes(61)), ebike.getStation(), ENDED_COST);
        ReflectionTestUtils.setField(trip, "id", id);
        return trip;
    }

    private static PaymentMethod card() {
        return new PaymentMethod("ines", "pm_card_visa", "4242");
    }
}
