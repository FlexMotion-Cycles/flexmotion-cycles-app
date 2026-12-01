package pt.ua.tqs.flexmotion_cycles.boundary;

import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.restassured.RestAssured;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/** US-15 (FM-33): listing and settling pending payments through the API, on a real database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class PaymentApiIT {

    private static final String PENDING_URL = "/api/payments/pending";
    private static final String USERNAME = TestAccounts.INES;
    private static final String OTHER_USER = "rui@valeclaro.test";
    private static final BigDecimal PENDING_AMOUNT = new BigDecimal("0.15");
    private static final Instant ENDED_AT = Instant.parse("2026-11-22T11:00:01Z");

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final FakePaymentAdapter payments;
    private final int port;
    private final TestAccounts accounts;

    private Station central;

    @Autowired
    PaymentApiIT(StationRepository stationRepository, VehicleRepository vehicleRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            TripRepository tripRepository, ReservationRepository reservationRepository,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            FakePaymentAdapter payments, UserRepository userRepository,
            TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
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
        payments.reset();
        central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
    }

    @Test
    @Requirement("FM-33")
    void aPendingPaymentIsListedThenSettledAndGone() {
        Payment pending = pendingTripPaymentOf(USERNAME, "EB-01");

        authenticated().when().get(PENDING_URL).then()
                .statusCode(200)
                .body("$", hasSize(1))
                .body("[0].id", equalTo(pending.getId().intValue()))
                .body("[0].type", equalTo("TRIP"))
                .body("[0].amount", comparesEqualTo(PENDING_AMOUNT))
                .body("[0].status", equalTo("DECLINED"));

        settle(pending.getId())
                .statusCode(200)
                .body("status", equalTo("CAPTURED"));

        authenticated().when().get(PENDING_URL).then()
                .statusCode(200)
                .body("$", empty());
    }

    @Test
    @Requirement("FM-33")
    void aDeclinedSettlementKeepsThePaymentPending() {
        Payment pending = pendingTripPaymentOf(USERNAME, "EB-01");
        payments.declineChargesFor(FakePaymentAdapter.APPROVED_CARD);

        settle(pending.getId()).statusCode(402);

        authenticated().when().get(PENDING_URL).then()
                .statusCode(200)
                .body("$", hasSize(1))
                .body("[0].status", equalTo("DECLINED"));
    }

    @Test
    @Requirement("FM-33")
    void anotherUsersPaymentIsNotFound() {
        defaultCardOf(USERNAME);
        Payment othersPayment = pendingTripPaymentOf(OTHER_USER, "EB-02");

        settle(othersPayment.getId()).statusCode(404);
    }

    /** A trip of the user that ended with 0.15 € left pending (BR8, BR16), on their default card. */
    private Payment pendingTripPaymentOf(String owner, String vehicleCode) {
        PaymentMethod card = defaultCardOf(owner);
        Vehicle vehicle = vehicleRepository.save(
                new Vehicle(vehicleCode, VehicleType.E_BIKE, 80, central));
        Trip trip = tripRepository.save(new Trip(owner, vehicle, ENDED_AT));
        Payment payment = new Payment(PaymentType.TRIP, PENDING_AMOUNT, card, trip, ENDED_AT);
        payment.markDeclined();
        return paymentRepository.save(payment);
    }

    private PaymentMethod defaultCardOf(String owner) {
        return paymentMethodRepository.findByUsernameAndDefaultMethodTrue(owner)
                .orElseGet(() -> {
                    PaymentMethod card =
                            new PaymentMethod(owner, FakePaymentAdapter.APPROVED_CARD, "4242");
                    card.makeDefault();
                    return paymentMethodRepository.save(card);
                });
    }

    private ValidatableResponse settle(Long paymentId) {
        return authenticated().when().post("/api/payments/" + paymentId + "/settle").then();
    }

    private RequestSpecification authenticated() {
        return given().port(port)
                .auth().oauth2(accounts.tokenOf(USERNAME))
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)));
    }
}
