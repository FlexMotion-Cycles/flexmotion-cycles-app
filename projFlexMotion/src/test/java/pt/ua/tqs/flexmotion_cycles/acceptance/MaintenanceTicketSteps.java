package pt.ua.tqs.flexmotion_cycles.acceptance;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;

public class MaintenanceTicketSteps {

    private static final String INES = "ines";
    private static final String SOFIA = "sofia@valeclaro.test";
    private static final String DESCRIPTION = "Broken brake lever";
    private static final Duration TRIP_DURATION = Duration.ofMinutes(10);
    private static final int MAX_TRIP_MINUTES = 90;
    private static final int AFTER_DATABASE_CLEANUP = 10001;

    private final MockMvc mockMvc;
    private final TripRepository tripRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;

    private Long tripId;
    private Long ticketId;
    private ResultActions response;

    public MaintenanceTicketSteps(MockMvc mockMvc, TripRepository tripRepository,
            VehicleRepository vehicleRepository, UserRepository userRepository,
            JdbcTemplate jdbcTemplate) {
        this.mockMvc = mockMvc;
        this.tripRepository = tripRepository;
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Before(value = "@FM-38", order = AFTER_DATABASE_CLEANUP)
    public void clearAccounts() {
        userRepository.deleteAll();
    }

    @Given("Inês ended a trip on {string} at {string}")
    public void inesEndedATrip(String code, String endedAt) {
        Instant end = Instant.parse(endedAt);
        Trip trip = new Trip(INES, vehicleRepository.findByCode(code).orElseThrow(),
                end.minus(TRIP_DURATION));
        trip.start(end.minus(TRIP_DURATION), MAX_TRIP_MINUTES);
        ReflectionTestUtils.setField(trip, "endedAt", end);
        ReflectionTestUtils.setField(trip, "status", TripStatus.ENDED);
        tripId = tripRepository.save(trip).getId();
    }

    @When("Inês reports damage on her current trip on {string}")
    public void inesReportsDamageOnHerCurrentTrip(String code) throws Exception {
        Trip trip = tripRepository.findByVehicleCodeAndStatus(code, TripStatus.ACTIVE)
                .orElseThrow();
        tripId = trip.getId();
        reportDamageAs(trip.getUsername());
    }

    @When("Inês reports damage on that trip")
    public void inesReportsDamage() throws Exception {
        reportDamageAs(INES);
    }

    private void reportDamageAs(String username) throws Exception {
        response = mockMvc.perform(post("/api/trips/{tripId}/damage-reports", tripId)
                .with(user(username).roles(Role.END_USER.name()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\": \"" + DESCRIPTION + "\"}"));
    }

    @Given("Sofia opens a ticket for {string} assigned to {string}")
    public void sofiaOpensAndAssignsATicket(String code, String technician) throws Exception {
        mockMvc.perform(post("/api/maintenance-tickets")
                        .with(user(SOFIA).roles(Role.OPERATOR.name()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleCode\": \"" + code + "\", \"description\": \""
                                + DESCRIPTION + "\"}"))
                .andExpect(status().isCreated());
        ticketId = jdbcTemplate.queryForObject("""
                SELECT t.id FROM maintenance_tickets t JOIN vehicles v ON v.id = t.vehicle_id
                WHERE v.code = ?""", Long.class, code);
        Long technicianId = userRepository.findByEmail(technician).orElseThrow().getId();
        mockMvc.perform(put("/api/maintenance-tickets/{id}/technician", ticketId)
                        .with(user(SOFIA).roles(Role.OPERATOR.name()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"technicianId\": " + technicianId + "}"))
                .andExpect(status().isOk());
    }

    @When("{string} closes the ticket")
    public void closesTheTicket(String operator) throws Exception {
        response = mockMvc.perform(post("/api/maintenance-tickets/{id}/close", ticketId)
                .with(user(operator).roles(Role.OPERATOR.name())));
    }

    @Then("a ticket for {string} is open with deadline {string}")
    public void aTicketIsOpenWithDeadline(String code, String deadline) throws Exception {
        response.andExpect(status().isCreated());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT t.deadline FROM maintenance_tickets t JOIN vehicles v ON v.id = t.vehicle_id
                WHERE v.code = ? AND t.status = ?""", Timestamp.class,
                code, TicketStatus.OPEN.name()).toInstant())
                .isEqualTo(Instant.parse(deadline));
    }

    @Then("the damage report is refused")
    public void theDamageReportIsRefused() throws Exception {
        response.andExpect(status().isConflict());
    }

    @Then("the ticket is closed")
    public void theTicketIsClosed() throws Exception {
        response.andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM maintenance_tickets WHERE id = ?", String.class, ticketId))
                .isEqualTo(TicketStatus.CLOSED.name());
    }

    @Then("the close is refused")
    public void theCloseIsRefused() throws Exception {
        response.andExpect(status().isForbidden());
    }
}
