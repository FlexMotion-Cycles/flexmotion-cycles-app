package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.restassured.RestAssured;
import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class OperatorDashboardApiIT {

    private static final String DASHBOARD_URL = "/api/operator/dashboard";
    private static final String SOFIA = "sofia@valeclaro.test";
    private static final String UNUSED_PASSWORD_HASH = "not-a-password-hash";
    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 6, 1);
    private static final double COORDINATE_TOLERANCE = 1e-9;

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final FakeTelemetryAdapter telemetry;
    private final TestAccounts accounts;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final int port;

    private Station townHall;

    @Autowired
    OperatorDashboardApiIT(StationRepository stationRepository,
            VehicleRepository vehicleRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            TripRepository tripRepository, ReservationRepository reservationRepository,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            UserRepository userRepository, TokenService tokenService,
            FakeTelemetryAdapter telemetry, BatterySwapTaskRepository batterySwapTaskRepository, @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.telemetry = telemetry;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
    }

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        paymentMethodRepository.deleteAll();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        maintenanceTicketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        telemetry.reset();
        townHall = stationRepository.save(
                new Station("Town Hall Square", 40.6443, -8.6455, 3, StationType.CONVENTIONAL));
        Station central = stationRepository.save(
                new Station("Central Station", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80, townHall));
        vehicleRepository.save(new Vehicle("EB-02", VehicleType.E_BIKE, 80, townHall));
        vehicleRepository.save(new Vehicle("EB-03", VehicleType.E_BIKE, 80, central));
    }

    @AfterEach
    void removeBatterySwapTasks() {
        batterySwapTaskRepository.deleteAll();
    }

    @Test
    @Requirement("FM-23")
    void operatorSeesTheFleetTheStationsAndTheOpenTickets() {
        String token = operatorToken();
        openTicket(token, "EB-02");
        telemetry.reportReading(new TelemetryReading("EB-01", Instant.now(), 15,
                townHall.getLocation(), true, null));

        dashboard(token)
                .statusCode(200)
                .body("vehiclesByState.AVAILABLE", equalTo(1))
                .body("vehiclesByState.MAINTENANCE", equalTo(2))
                .body("vehiclesByState.IN_USE", equalTo(0))
                .body("stations.name", equalTo(List.of("Central Station", "Town Hall Square")))
                .body("stations[1].dockCapacity", equalTo(3))
                .body("stations[1].docked", equalTo(2))
                .body("stations[1].dockedByState.AVAILABLE", equalTo(0))
                .body("stations[1].dockedByState.MAINTENANCE", equalTo(2))
                .body("vehicles.code", equalTo(List.of("EB-01", "EB-02", "EB-03")))
                .body("vehicles[0].id", notNullValue())
                .body("vehicles[0].station", equalTo("Town Hall Square"))
                .body("vehicles[0].batteryLevel", equalTo(15))
                .body("vehicles[0].lowBattery", equalTo(true))
                .body("vehicles[0].latitude", closeTo(40.6443, COORDINATE_TOLERANCE))
                .body("vehicles[0].longitude", closeTo(-8.6455, COORDINATE_TOLERANCE))
                .body("vehicles[2].batteryLevel", nullValue())
                .body("openTickets.size()", equalTo(1))
                .body("openTickets[0].vehicleCode", equalTo("EB-02"))
                .body("openTickets[0].origin", equalTo("STAFF"))
                .body("openTickets[0].technician", nullValue())
                .body("openTickets[0].slaAlert", equalTo(false))
                .body("openSwapTasks.size()", equalTo(1))
                .body("openSwapTasks[0].vehicleCode", equalTo("EB-01"))
                .body("openSwapTasks[0].vehicleStatus", equalTo("MAINTENANCE"))
                .body("openSwapTasks[0].station", equalTo("Town Hall Square"))
                .body("openSwapTasks[0].batteryLevel", equalTo(15));
    }

    @Test
    @Requirement("FM-23")
    void endUserIsForbidden() {
        dashboard(accounts.tokenOf(TestAccounts.INES)).statusCode(403);
    }

    @Test
    @Requirement("FM-23")
    void requestWithoutATokenIsUnauthorized() {
        dashboard(null).statusCode(401);
    }

    /** A valid access token of Sofia's OPERATOR account, as the login returns. */
    private String operatorToken() {
        User sofia = userRepository.findByEmail(SOFIA).orElseGet(() ->
                new User("Sofia", SOFIA, UNUSED_PASSWORD_HASH, ADULT_BIRTH_DATE));
        sofia.changeRole(Role.OPERATOR);
        return tokenService.issue(userRepository.save(sofia)).value();
    }

    private void openTicket(String token, String vehicleCode) {
        given().port(port)
                .auth().oauth2(token)
                .contentType(ContentType.JSON)
                .body("{\"vehicleCode\": \"" + vehicleCode + "\", \"description\": \"Flat tyre\"}")
                .when().post("/api/maintenance-tickets")
                .then().statusCode(201);
    }

    private ValidatableResponse dashboard(String token) {
        RequestSpecification request = given().port(port)
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.DOUBLE)));
        if (token != null) {
            request = request.auth().oauth2(token);
        }
        return request.when().get(DASHBOARD_URL).then();
    }
}