package pt.ua.tqs.flexmotion_cycles.acceptance;

import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.path.json.JsonPath;
import io.restassured.path.json.config.JsonPathConfig;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * Steps for reallocate_bookings.feature (FM-24): Sofia removes vehicles through the REST API,
 * and the users see the change on their dashboard (BR23). The hubs, vehicles, accounts,
 * bookings and telemetry come from the steps of FM-26, FM-29, FM-34 and FM-35.
 */
public class BookingReallocationSteps {

    private static final String HELENA = "helena@valeclaro.test";
    private static final String RUI = "rui@valeclaro.test";
    private static final String INES = TestAccounts.INES;
    private static final String SOFIA = "sofia@valeclaro.test";
    private static final String OPERATOR_NAME = "Operator";
    private static final String UNUSED_PASSWORD_HASH = "not-a-password-hash";
    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 6, 1);
    private static final String OPEN_TICKET = "an";
    private static final String NO_TICKET = "no";

    private final MutableClock clock;
    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final MaintenanceProperties maintenanceProperties;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final FakePaymentAdapter payments;
    private final JdbcTemplate jdbcTemplate;
    private final int port;

    public BookingReallocationSteps(MutableClock clock, StationRepository stationRepository,
            VehicleRepository vehicleRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            MaintenanceProperties maintenanceProperties, UserRepository userRepository,
            TokenService tokenService, TestAccounts accounts, FakePaymentAdapter payments,
            JdbcTemplate jdbcTemplate, @Value("${local.server.port}") int port) {
        this.clock = clock;
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.maintenanceProperties = maintenanceProperties;
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.accounts = accounts;
        this.payments = payments;
        this.jdbcTemplate = jdbcTemplate;
        this.port = port;
    }

    /** Test fixture: a vehicle in any state, with or without an open ticket (BR4). */
    @Given("a {string} {string} at {string} in state {string} with battery {int}% and {word} "
            + "open ticket")
    public void aVehicleInState(String type, String code, String stationName, String state,
            int battery, String ticket) {
        Vehicle vehicle = new Vehicle(code, VehicleType.valueOf(type), battery,
                station(stationName));
        vehicle.setState(VehicleState.valueOf(state));
        vehicle = vehicleRepository.save(vehicle);
        if (hasOpenTicket(ticket)) {
            maintenanceTicketRepository.save(new MaintenanceTicket(vehicle, TicketOrigin.STAFF,
                    clock.instant(), maintenanceProperties.ticketSla()));
        }
    }

    @When("Sofia removes {string}")
    public void sofiaRemoves(String code) {
        Long id = vehicleRepository.findByCode(code).orElseThrow().getId();
        given().port(port).auth().oauth2(operatorToken())
                .when().patch("/api/vehicles/{id}/remove", id)
                .then().statusCode(HttpStatus.OK.value());
    }

    @Then("Helena's booking is {string} on {string}")
    public void helenasBookingIsOn(String status, String code) {
        assertBookingIsOn(HELENA, status, code);
    }

    @Then("Rui's booking is {string} on {string}")
    public void ruisBookingIsOn(String status, String code) {
        assertBookingIsOn(RUI, status, code);
    }

    @Then("Helena's booking is cancelled and refunded")
    public void helenasBookingIsCancelledAndRefunded() {
        assertThat(bookingOf(HELENA)).containsEntry("status", "CANCELLED");
        assertThat(paymentOfTheBookingOf(HELENA)).containsEntry("status", "REFUNDED");
    }

    @Then("the payment sandbox refunded the {bigdecimal} € Helena paid")
    public void thePaymentSandboxRefunded(BigDecimal amount) {
        Map<String, Object> payment = paymentOfTheBookingOf(HELENA);
        assertThat((BigDecimal) payment.get("amount")).isEqualByComparingTo(amount);
        assertThat(payments.refundedCharges()).contains((String) payment.get("gateway_ref"));
    }

    /** Until notifications exist, the change is shown on the user dashboard (US-06). */
    @Then("Helena's dashboard shows her booking moved from {string} to {string}")
    public void helenasDashboardShowsTheMove(String from, String to) {
        JsonPath dashboard = dashboard(HELENA, "/api/accessible-bookings");
        assertThat(dashboard.getList("$")).hasSize(1);
        assertThat(dashboard.getString("[0].booking.status")).isEqualTo("CONFIRMED");
        assertThat(dashboard.getString("[0].booking.vehicleCode")).isEqualTo(to);
        assertThat(dashboard.getString("[0].booking.reallocatedFrom")).isEqualTo(from);
    }

    @Then("Helena's dashboard shows her booking cancelled and refunded")
    public void helenasDashboardShowsTheCancellation() {
        JsonPath dashboard = dashboard(HELENA, "/api/accessible-bookings");
        assertThat(dashboard.getList("$")).hasSize(1);
        assertThat(dashboard.getString("[0].booking.status")).isEqualTo("CANCELLED");
        assertThat(dashboard.getString("[0].booking.reallocatedAt")).isNotNull();
        assertThat(dashboard.getString("[0].paymentStatus")).isEqualTo("REFUNDED");
        assertThat(dashboard.getBoolean("[0].refundPending")).isFalse();
    }

    @Then("her reservation is {string} on {string} until {string}")
    public void herReservationIsOnUntil(String status, String code, String expiresAt) {
        JsonPath reservations = dashboard(INES, "/api/reservations");
        assertThat(reservations.getList("$")).hasSize(1);
        assertThat(reservations.getString("[0].status")).isEqualTo(status);
        assertThat(reservations.getString("[0].vehicleCode")).isEqualTo(code);
        assertThat(Instant.parse(reservations.getString("[0].expiresAt")))
                .isEqualTo(Instant.parse(expiresAt));
    }

    @Then("Inês's dashboard shows her reservation moved from {string} to {string}")
    public void inesDashboardShowsTheMove(String from, String to) {
        JsonPath reservations = dashboard(INES, "/api/reservations");
        assertThat(reservations.getString("[0].vehicleCode")).isEqualTo(to);
        assertThat(reservations.getString("[0].reallocatedFrom")).isEqualTo(from);
    }

    /** BR6 is for expired reservations only: a cancelled one is never charged (BR23). */
    @Then("Inês is charged no reservation fee")
    public void inesIsChargedNoReservationFee() {
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM payments p JOIN reservations r ON r.id = p.reservation_id
                WHERE r.username = ?""", Long.class, INES)).isZero();
    }

    private void assertBookingIsOn(String username, String status, String code) {
        assertThat(bookingOf(username))
                .containsEntry("status", status)
                .containsEntry("code", code);
    }

    /** The user's only booking (each scenario gives each user one), with its vehicle's code. */
    private Map<String, Object> bookingOf(String username) {
        return jdbcTemplate.queryForMap("""
                SELECT b.status, v.code FROM accessible_bookings b
                JOIN vehicles v ON v.id = b.vehicle_id WHERE b.username = ?""", username);
    }

    private Map<String, Object> paymentOfTheBookingOf(String username) {
        return jdbcTemplate.queryForMap("""
                SELECT p.status, p.amount, p.gateway_ref FROM payments p
                JOIN accessible_bookings b ON b.id = p.accessible_booking_id
                WHERE b.username = ?""", username);
    }

    private JsonPath dashboard(String email, String path) {
        return given().port(port)
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)))
                .auth().oauth2(accounts.tokenOf(email))
                .when().get(path)
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath();
    }

    /** Stations may be created by this or other step classes: found by name. */
    private Station station(String name) {
        return stationRepository.findAll().stream()
                .filter(station -> station.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static boolean hasOpenTicket(String ticket) {
        return switch (ticket) {
            case OPEN_TICKET -> true;
            case NO_TICKET -> false;
            default -> throw new IllegalArgumentException("Expected 'an' or 'no': " + ticket);
        };
    }

    /** Sofia's operator account, created the first time (synthetic data). */
    private String operatorToken() {
        User sofia = userRepository.findByEmail(SOFIA).orElseGet(() ->
                new User(OPERATOR_NAME, SOFIA, UNUSED_PASSWORD_HASH, ADULT_BIRTH_DATE));
        sofia.changeRole(Role.OPERATOR);
        return tokenService.issue(userRepository.save(sofia)).value();
    }
}
