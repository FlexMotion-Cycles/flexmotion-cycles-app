package pt.ua.tqs.flexmotion_cycles.acceptance;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import static io.restassured.RestAssured.given;
import static io.restassured.RestAssured.withArgs;
import static io.restassured.config.JsonConfig.jsonConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.Response;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/** Steps for operator_dashboard.feature (FM-23): Sofia acts through the REST API. */
public class OperatorDashboardSteps {

    private static final String DASHBOARD_URL = "/api/operator/dashboard";
    private static final String TICKETS_URL = "/api/maintenance-tickets";
    private static final String SOFIA = "sofia@valeclaro.test";
    private static final String TECHNICIAN = "bruno@valeclaro.test";
    private static final String DESCRIPTION = "Flat tyre";
    private static final String OPERATOR_NAME = "Operator";
    private static final String UNUSED_PASSWORD_HASH = "not-a-password-hash";
    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 6, 1);
    private static final double COORDINATE_TOLERANCE = 1e-9;
    private static final GeoPoint DOCK = new GeoPoint(40.6405, -8.6538);

    /** JSON paths of the dashboard entry named by the step (station name or vehicle code). */
    private static final String STATION = "stations.find { it.name == '%s' }";
    private static final String VEHICLE = "vehicles.find { it.code == '%s' }";
    private static final String TICKET = "openTickets.find { it.vehicleCode == '%s' }";

    private final MutableClock clock;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final FakeTelemetryAdapter telemetry;
    private final TestAccounts accounts;
    private final int port;

    private final Map<String, Long> ticketIds = new HashMap<>();
    private String sofiaToken;
    private Response response;

    public OperatorDashboardSteps(MutableClock clock, VehicleRepository vehicleRepository,
            UserRepository userRepository, TokenService tokenService,
            FakeTelemetryAdapter telemetry, TestAccounts accounts,
            @Value("${local.server.port}") int port) {
        this.clock = clock;
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.telemetry = telemetry;
        this.accounts = accounts;
        this.port = port;
    }

    @Given("Sofia is logged in as an operator")
    public void sofiaIsLoggedInAsAnOperator() {
        sofiaToken = operatorTokenOf(SOFIA);
    }

    @Given("{string} is taken out of service")
    public void isTakenOutOfService(String code) {
        Long id = vehicleRepository.findByCode(code).orElseThrow().getId();
        as(sofiaToken).when().patch("/api/vehicles/{id}/deactivate", id)
                .then().statusCode(HttpStatus.OK.value());
    }

    @Given("{string} reports battery {int}% at {double}, {double} at {string}")
    public void reportsBattery(String code, int battery, double latitude, double longitude,
            String reportedAt) {
        telemetry.reportReading(new TelemetryReading(code, Instant.parse(reportedAt), battery,
                new GeoPoint(latitude, longitude), true, null));
    }

    /** The vehicle reports from its dock at this time, which is when the task opens (BR15). */
    @Given("the battery of {string} drops to {int}% at {string}")
    public void theBatteryDropsTo(String code, int battery, String at) {
        clock.setInstant(Instant.parse(at));
        telemetry.reportReading(new TelemetryReading(code, Instant.parse(at), battery,
                DOCK, true, null));
    }

    @Given("Sofia recorded the battery swap of {string}")
    public void sofiaRecordedTheBatterySwap(String code) {
        as(sofiaToken).when().post("/api/vehicles/{code}/battery-swap", code)
                .then().statusCode(HttpStatus.OK.value());
    }

    @Given("Sofia opened a ticket for {string} at {string}")
    public void sofiaOpenedATicket(String code, String openedAt) {
        clock.setInstant(Instant.parse(openedAt));
        openTicketFor(code);
    }

    @Given("a closed ticket for {string}")
    public void aClosedTicket(String code) {
        openTicketFor(code);
        theTicketIsAssignedTo(code, TECHNICIAN);
        as(operatorTokenOf(TECHNICIAN))
                .when().post(TICKETS_URL + "/{id}/close", ticketIds.get(code))
                .then().statusCode(HttpStatus.OK.value());
    }

    @Given("the ticket for {string} is assigned to {string}")
    public void theTicketIsAssignedTo(String code, String technician) {
        as(sofiaToken)
                .contentType(ContentType.JSON)
                .body("{\"technicianId\": " + operatorAccount(technician).getId() + "}")
                .when().put(TICKETS_URL + "/{id}/technician", ticketIds.get(code))
                .then().statusCode(HttpStatus.OK.value());
    }

    @When("Sofia opens the operator dashboard")
    public void sofiaOpensTheOperatorDashboard() {
        response = as(sofiaToken).when().get(DASHBOARD_URL);
    }

    @When("an end user opens the operator dashboard")
    public void anEndUserOpensTheOperatorDashboard() {
        response = as(accounts.tokenOf(TestAccounts.INES)).when().get(DASHBOARD_URL);
    }

    @Then("the fleet has {int} {string} and {int} {string} vehicles")
    public void theFleetHas(int count, String status, int otherCount, String otherStatus) {
        dashboard()
                .body("vehiclesByState.%s", withArgs(status), equalTo(count))
                .body("vehiclesByState.%s", withArgs(otherStatus), equalTo(otherCount));
    }

    @Then("{string} has {int} of {int} docks taken")
    public void hasDocksTaken(String station, int docked, int capacity) {
        dashboard()
                .body(STATION + ".docked", withArgs(station), equalTo(docked))
                .body(STATION + ".dockCapacity", withArgs(station), equalTo(capacity));
    }

    @Then("{string} shows battery {int}% at {double}, {double}")
    public void showsBattery(String code, int battery, double latitude, double longitude) {
        dashboard()
                .body(VEHICLE + ".batteryLevel", withArgs(code), equalTo(battery))
                .body(VEHICLE + ".latitude", withArgs(code),
                        closeTo(latitude, COORDINATE_TOLERANCE))
                .body(VEHICLE + ".longitude", withArgs(code),
                        closeTo(longitude, COORDINATE_TOLERANCE));
    }

    @Then("{string} is flagged as low battery")
    public void isFlaggedAsLowBattery(String code) {
        dashboard().body(VEHICLE + ".lowBattery", withArgs(code), equalTo(true));
    }

    @Then("the open tickets are {string}, {string} in this order")
    public void theOpenTicketsAre(String first, String second) {
        dashboard().body("openTickets.vehicleCode", contains(first, second));
    }

    @Then("the open battery-swap tasks are {string}, {string} in this order")
    public void theOpenBatterySwapTasksAre(String first, String second) {
        dashboard().body("openSwapTasks.vehicleCode", contains(first, second));
    }

    @Then("the ticket for {string} has an SLA alert")
    public void theTicketHasAnSlaAlert(String code) {
        dashboard().body(TICKET + ".slaAlert", withArgs(code), equalTo(true));
    }

    @Then("the ticket for {string} has no SLA alert")
    public void theTicketHasNoSlaAlert(String code) {
        dashboard().body(TICKET + ".slaAlert", withArgs(code), equalTo(false));
    }

    @Then("the request is refused with status {int}")
    public void theRequestIsRefusedWithStatus(int status) {
        response.then().statusCode(status);
    }

    /** Sofia opens a staff ticket at the scenario's current time; the API sets the deadline. */
    private void openTicketFor(String code) {
        long id = as(sofiaToken)
                .contentType(ContentType.JSON)
                .body("{\"vehicleCode\": \"" + code + "\", \"description\": \"" + DESCRIPTION
                        + "\"}")
                .when().post(TICKETS_URL)
                .then().statusCode(HttpStatus.CREATED.value())
                .extract().jsonPath().getLong("id");
        ticketIds.put(code, id);
    }

    /** Operators (and technicians) are OPERATOR accounts, created the first time they act. */
    private User operatorAccount(String email) {
        User account = userRepository.findByEmail(email).orElseGet(() ->
                new User(OPERATOR_NAME, email, UNUSED_PASSWORD_HASH, ADULT_BIRTH_DATE));
        account.changeRole(Role.OPERATOR);
        return userRepository.save(account);
    }

    /** A valid access token of the operator account with this email, as the login returns. */
    private String operatorTokenOf(String email) {
        return tokenService.issue(operatorAccount(email)).value();
    }

    /** Coordinates are read as doubles, not floats, so they compare exactly. */
    private RequestSpecification as(String token) {
        return given().port(port).auth().oauth2(token)
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.DOUBLE)));
    }

    private ValidatableResponse dashboard() {
        return response.then().statusCode(HttpStatus.OK.value());
    }
}