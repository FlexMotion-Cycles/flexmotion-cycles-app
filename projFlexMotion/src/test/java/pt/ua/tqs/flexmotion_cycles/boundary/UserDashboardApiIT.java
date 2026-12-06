package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.equalTo;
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
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class UserDashboardApiIT {

    private static final String INES = TestAccounts.INES;
    private static final String RUI = "rui@valeclaro.test";
    private static final Instant OPENED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final Duration ALMOST_TEN_MINUTES = Duration.ofMinutes(10).minusSeconds(30);

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final FakeTelemetryAdapter telemetry;
    private final FakePaymentAdapter payments;
    private final TestAccounts accounts;
    private final int port;

    private Station central;

    @Autowired
    UserDashboardApiIT(StationRepository stationRepository, VehicleRepository vehicleRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            TripRepository tripRepository, ReservationRepository reservationRepository,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            FakeTelemetryAdapter telemetry, FakePaymentAdapter payments,
            UserRepository userRepository, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.telemetry = telemetry;
        this.payments = payments;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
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
        payments.reset();
        central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        vehicleRepository.save(new Vehicle("EB-02", VehicleType.E_BIKE, 80, central));
        linkDefaultCard(INES);
    }

    @Test
    @Requirement("FM-31")
    void activeTripShowsItsRunningCost() {
        unlock("EB-01").statusCode(202);
        telemetry.reportLockOpened("EB-01", Instant.now().minus(ALMOST_TEN_MINUTES));

        dashboard(INES, "/api/trips/active")
                .statusCode(200)
                .body("vehicleCode", equalTo("EB-01"))
                .body("status", equalTo("ACTIVE"))
                .body("runningCost.billedMinutes", equalTo(10))
                .body("runningCost.total", comparesEqualTo(new BigDecimal("2.50")));
    }

    @Test
    @Requirement("FM-31")
    void endedTripIsListedWithItsBreakdownAndReleasedDeposit() {
        rideAndDock("EB-01");

        dashboard(INES, "/api/trips/active").statusCode(204);
        dashboard(INES, "/api/trips")
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].vehicleCode", equalTo("EB-01"))
                .body("[0].endStationName", equalTo("Central"))
                .body("[0].cost.unlockFee", comparesEqualTo(new BigDecimal("1.00")))
                .body("[0].cost.billedMinutes", equalTo(2))
                .body("[0].cost.total", comparesEqualTo(new BigDecimal("1.30")))
                .body("[0].depositAmount", comparesEqualTo(new BigDecimal("10.00")))
                .body("[0].depositStatus", equalTo("RELEASED"))
                .body("[0].fines", comparesEqualTo(new BigDecimal("0.00")))
                .body("[0].pending", equalTo(false));
    }

    @Test
    @Requirement("FM-31")
    void reservationsAreListedWithTheirFee() {
        reserve("EB-01").statusCode(201);

        dashboard(INES, "/api/reservations")
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].vehicleCode", equalTo("EB-01"))
                .body("[0].status", equalTo("ACTIVE"))
                .body("[0].fee", comparesEqualTo(new BigDecimal("0.50")))
                .body("[0].pending", equalTo(false));
    }

    @Test
    @Requirement("FM-31")
    void anotherUserSeesNoneOfTheTripsOrReservations() {
        rideAndDock("EB-01");
        reserve("EB-02").statusCode(201);

        dashboard(RUI, "/api/trips/active").statusCode(204);
        dashboard(RUI, "/api/trips").statusCode(200).body("size()", equalTo(0));
        dashboard(RUI, "/api/reservations").statusCode(200).body("size()", equalTo(0));
        dashboard(INES, "/api/trips").statusCode(200).body("size()", equalTo(1));
    }


    private void rideAndDock(String vehicleCode) {
        unlock(vehicleCode).statusCode(202);
        telemetry.reportLockOpened(vehicleCode, OPENED_AT);
        telemetry.reportLockClosed(vehicleCode, OPENED_AT.plusSeconds(61), central.getLocation());
    }

    private ValidatableResponse dashboard(String email, String path) {
        return given().port(port)
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)))
                .auth().oauth2(accounts.tokenOf(email))
                .when().get(path)
                .then();
    }

    private ValidatableResponse unlock(String vehicleCode) {
        return post("/api/trips", vehicleCode);
    }

    private ValidatableResponse reserve(String vehicleCode) {
        return post("/api/reservations", vehicleCode);
    }

    private ValidatableResponse post(String path, String vehicleCode) {
        return given().port(port)
                .auth().oauth2(accounts.tokenOf(INES))
                .contentType(ContentType.JSON)
                .body("{\"vehicleCode\": \"" + vehicleCode + "\"}")
                .when().post(path)
                .then();
    }

    private void linkDefaultCard(String email) {
        PaymentMethod card = new PaymentMethod(email, FakePaymentAdapter.APPROVED_CARD, "4242");
        card.makeDefault();
        paymentMethodRepository.save(card);
    }
}
