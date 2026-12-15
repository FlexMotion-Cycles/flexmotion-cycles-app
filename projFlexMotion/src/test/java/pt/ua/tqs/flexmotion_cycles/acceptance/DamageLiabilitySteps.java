package pt.ua.tqs.flexmotion_cycles.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

public class DamageLiabilitySteps {

    private static final String RUI = "rui@valeclaro.test";
    private static final String INES = "ines@valeclaro.test";
    private static final String SOFIA = "sofia@valeclaro.test";
    private static final String RUI_PASSWORD = "correct-horse";
    private static final String DESCRIPTION = "Broken mudguard";
    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 1, 1);
    private static final BigDecimal DEPOSIT = new BigDecimal("10.00");
    private static final int MAX_TRIP_MINUTES = 90;
    private static final TripCost COST = new TripCost(new BigDecimal("1.00"), 20, 0,
            new BigDecimal("3.00"), new BigDecimal("0.00"), new BigDecimal("0.00"),
            new BigDecimal("4.00"));

    private final MockMvc mockMvc;
    private final UserRepository userRepository;
    private final VehicleRepository vehicleRepository;
    private final TripRepository tripRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    private Long inesTripId;
    private Long ticketId;
    private ResultActions response;

    public DamageLiabilitySteps(MockMvc mockMvc, UserRepository userRepository,
            VehicleRepository vehicleRepository, TripRepository tripRepository,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.mockMvc = mockMvc;
        this.userRepository = userRepository;
        this.vehicleRepository = vehicleRepository;
        this.tripRepository = tripRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @Given("Rui rode {string} from {string} to {string}")
    public void ruiRode(String code, String from, String to) {
        User rui = new User("Rui", RUI, passwordEncoder.encode(RUI_PASSWORD), ADULT_BIRTH_DATE);
        rui.confirmEmail();
        userRepository.save(rui);
        PaymentMethod card = new PaymentMethod(RUI, FakePaymentAdapter.APPROVED_CARD, "4242");
        card.makeDefault();
        card = paymentMethodRepository.save(card);
        Trip trip = endedTrip(RUI, code, from, to);
        paymentRepository.save(new Payment(PaymentType.DEPOSIT, DEPOSIT, card, trip,
                Instant.parse(from)));
    }

    @Given("Inês started a trip on {string} at {string}")
    public void inesStartedATrip(String code, String at) {
        Instant start = Instant.parse(at);
        Trip trip = new Trip(INES, vehicle(code), start);
        trip.start(start, MAX_TRIP_MINUTES);
        inesTripId = tripRepository.save(trip).getId();
    }

    @Given("Inês rode {string} from {string} to {string}")
    public void inesRode(String code, String from, String to) {
        inesTripId = endedTrip(INES, code, from, to).getId();
    }

    @Given("Inês reports damage on her trip")
    public void inesReportsDamageOnHerTrip() throws Exception {
        mockMvc.perform(post("/api/trips/{tripId}/damage-reports", inesTripId)
                        .with(user(INES).roles(Role.END_USER.name()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\": \"" + DESCRIPTION + "\"}"))
                .andExpect(status().isCreated());
        ticketId = jdbcTemplate.queryForObject(
                "SELECT id FROM maintenance_tickets WHERE trip_id = ?", Long.class, inesTripId);
    }

    @Given("the ticket is assigned to {string}")
    public void theTicketIsAssignedTo(String technician) throws Exception {
        Long technicianId = userRepository.findByEmail(technician).orElseThrow().getId();
        mockMvc.perform(put("/api/maintenance-tickets/{id}/technician", ticketId)
                        .with(user(SOFIA).roles(Role.OPERATOR.name()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"technicianId\": " + technicianId + "}"))
                .andExpect(status().isOk());
    }

    @Given("Rui was banned")
    public void ruiWasBanned() {
        User rui = userRepository.findByEmail(RUI).orElseThrow();
        rui.ban();
        userRepository.save(rui);
    }

    @When("{string} confirms the damage with a repair cost of {bigdecimal} €")
    public void confirmsTheDamage(String technician, BigDecimal repairCost) throws Exception {
        response = mockMvc.perform(
                post("/api/maintenance-tickets/{id}/damage-confirmation", ticketId)
                        .with(user(technician).roles(Role.OPERATOR.name()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"repairCost\": " + repairCost.toPlainString() + "}"));
    }

    @When("Rui logs in with his password")
    public void ruiLogsInWithHisPassword() throws Exception {
        response = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"" + RUI + "\", \"password\": \"" + RUI_PASSWORD + "\"}"));
    }

    @When("Rui unlocks {string}")
    public void ruiUnlocks(String code) throws Exception {
        response = mockMvc.perform(post("/api/trips")
                .with(user(RUI).roles(Role.END_USER.name()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vehicleCode\": \"" + code + "\"}"));
    }

    @Then("the damage is assigned to Rui")
    public void theDamageIsAssignedToRui() throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.liableUser").value(RUI));
    }

    @Then("Rui is charged {bigdecimal} € for the damage")
    public void ruiIsChargedForTheDamage(BigDecimal amount) {
        assertThat(paymentRepository.findByTripUsername(RUI))
                .filteredOn(payment -> payment.getType() == PaymentType.DAMAGE)
                .singleElement()
                .satisfies(payment -> {
                    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
                    assertThat(payment.getAmount()).isEqualByComparingTo(amount);
                });
    }

    @Then("Rui's account is banned")
    public void ruisAccountIsBanned() {
        assertThat(userRepository.findByEmail(RUI).orElseThrow().isBanned()).isTrue();
    }

    @Then("Rui's account is not banned")
    public void ruisAccountIsNotBanned() {
        assertThat(userRepository.findByEmail(RUI).orElseThrow().isBanned()).isFalse();
    }

    @Then("the damage confirmation is refused")
    public void theDamageConfirmationIsRefused() throws Exception {
        response.andExpect(status().isConflict());
    }

    @Then("the login is refused because the account is banned")
    public void theLoginIsRefusedBecauseTheAccountIsBanned() throws Exception {
        response.andExpect(status().isForbidden());
    }

    @Then("the unlock is refused because the account is banned")
    public void theUnlockIsRefusedBecauseTheAccountIsBanned() throws Exception {
        response.andExpect(status().isForbidden());
    }

    private Trip endedTrip(String username, String code, String from, String to) {
        Vehicle vehicle = vehicle(code);
        Trip trip = new Trip(username, vehicle, Instant.parse(from));
        trip.start(Instant.parse(from), MAX_TRIP_MINUTES);
        trip.end(Instant.parse(to), vehicle.getStation(), COST);
        return tripRepository.save(trip);
    }

    private Vehicle vehicle(String code) {
        return vehicleRepository.findByCode(code).orElseThrow();
    }
}
