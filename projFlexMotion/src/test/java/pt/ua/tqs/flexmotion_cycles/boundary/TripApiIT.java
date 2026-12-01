package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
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
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class TripApiIT {

    private static final String USERNAME = TestAccounts.INES;

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final FakeTelemetryAdapter telemetry;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final FakePaymentAdapter payments;
    private final int port;
    private final TestAccounts accounts;

    private Station central;

    @Autowired
    TripApiIT(StationRepository stationRepository, VehicleRepository vehicleRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            TripRepository tripRepository, ReservationRepository reservationRepository,
            FakeTelemetryAdapter telemetry,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            FakePaymentAdapter payments, UserRepository userRepository, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.telemetry = telemetry;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.payments = payments;
        this.port = port;
        this.accounts = new TestAccounts(userRepository, tokenService);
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
        linkDefaultCard();
    }

    @Test
    @Requirement("FM-27")
    void unlockIsAcceptedAndTheTripIsStored() {
        vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));

        unlock("EB-01")
                .statusCode(202)
                .body("vehicleCode", equalTo("EB-01"))
                .body("status", equalTo("UNLOCK_REQUESTED"))
                .body("startedAt", nullValue());

        assertThat(tripRepository.findByVehicleCodeAndStatus("EB-01", TripStatus.UNLOCK_REQUESTED))
                .hasValueSatisfying(trip -> assertThat(trip.getUsername()).isEqualTo(USERNAME));
        assertThat(telemetry.unlockCommands()).containsExactly("EB-01");
    }

    @Test
    @Requirement("FM-27")
    void userWithATripInProgressCannotUnlockAnother() {
        vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        vehicleRepository.save(new Vehicle("EB-02", VehicleType.E_BIKE, 80, central));

        unlock("EB-01").statusCode(202);
        unlock("EB-02").statusCode(409);

        assertThat(telemetry.unlockCommands()).containsExactly("EB-01");
    }    
    
    @Test
    @Requirement("FM-28")
    void tripLockedAtADockEndsAndShowsItsCost() {
        vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        long tripId = unlock("EB-01").statusCode(202).extract().jsonPath().getLong("id");
        Instant openedAt = Instant.parse("2026-11-22T10:00:00Z");

        telemetry.reportLockOpened("EB-01", openedAt);
        telemetry.reportLockClosed("EB-01", openedAt.plusSeconds(61), central.getLocation());

        getTrip(tripId)
                .statusCode(200)
                .body("status", equalTo("ENDED"))
                .body("endStationName", equalTo("Central"))
                .body("cost.billedMinutes", equalTo(2))
                .body("cost.total", comparesEqualTo(new BigDecimal("1.30")));
        assertThat(vehicleRepository.countByStationId(central.getId())).isEqualTo(1);
    }

    @Test
    @Requirement("FM-28")
    void unknownTripReturnsNotFound() {
        getTrip(999_999L).statusCode(404);
    }

    
    private ValidatableResponse getTrip(long tripId) {
        return given().port(port)
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)))
                .auth().oauth2(accounts.tokenOf(USERNAME))
                .when().get("/api/trips/" + tripId)
                .then();
    }

    private ValidatableResponse unlock(String vehicleCode) {
        return given().port(port)
                .auth().oauth2(accounts.tokenOf(USERNAME))
                .contentType(ContentType.JSON)
                .body("{\"vehicleCode\": \"" + vehicleCode + "\"}")
                .when().post("/api/trips")
                .then();
    }

    /** BR2: unlocking needs a linked card, so the test user has one (FM-32). */
    private void linkDefaultCard() {
        PaymentMethod card = new PaymentMethod(USERNAME, FakePaymentAdapter.APPROVED_CARD, "4242");
        card.makeDefault();
        paymentMethodRepository.save(card);
    }
}
