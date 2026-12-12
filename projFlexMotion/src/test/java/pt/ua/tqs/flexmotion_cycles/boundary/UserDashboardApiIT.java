package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;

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
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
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
    private final AccessibleBookingRepository accessibleBookingRepository;
    private final SupportNeedRepository supportNeedRepository;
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
            AccessibleBookingRepository accessibleBookingRepository,
            SupportNeedRepository supportNeedRepository, FakeTelemetryAdapter telemetry, FakePaymentAdapter payments,
            UserRepository userRepository, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.accessibleBookingRepository = accessibleBookingRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.telemetry = telemetry;
        this.payments = payments;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
    }

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        accessibleBookingRepository.deleteAll();
        TestPassengers.deleteSavedNeeds(supportNeedRepository);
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


    /** Until notifications exist, the dashboard shows a moved or cancelled booking (BR23). */
    @Test
    @Requirement("FM-24")
    void theOwnerSeesHerBookingMovedAndCancelledWithItsRefundPending() {
        bookingMovedFromHb04ToHb02AndCancelled(INES);

        dashboard(INES, "/api/accessible-bookings").statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].booking.vehicleCode", equalTo("HB-02"))
                .body("[0].booking.reallocatedFrom", equalTo("HB-04"))
                .body("[0].booking.status", equalTo("CANCELLED"))
                .body("[0].paymentStatus", equalTo("CAPTURED"))
                .body("[0].refundPending", equalTo(true));
        dashboard(RUI, "/api/accessible-bookings").statusCode(200)
                .body("size()", equalTo(0));
    }

    private void bookingMovedFromHb04ToHb02AndCancelled(String email) {
        Station hub = stationRepository.save(Station.accessible("Marginal",
                new GeoPoint(40.64, -8.65), 4, true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        Vehicle removed = vehicleRepository.save(new Vehicle("HB-04", VehicleType.HANDBIKE, 90,
                hub));
        Vehicle replacement = vehicleRepository.save(
                new Vehicle("HB-02", VehicleType.HANDBIKE, 90, hub));
        AccessibleBooking booking = new AccessibleBooking(email, removed, hub, hub,
                OPENED_AT.plus(Duration.ofDays(2)), OPENED_AT.plus(Duration.ofDays(2).plusHours(1)),
                new BigDecimal("5.00"), OPENED_AT, TestPassengers.passengerWith(
                        TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE)));
        booking.moveTo(replacement, OPENED_AT.plus(Duration.ofDays(1)));
        booking.cancel(OPENED_AT.plus(Duration.ofDays(1).plusHours(1)));
        booking = accessibleBookingRepository.save(booking);
        Payment payment = new Payment(PaymentType.ACCESSIBLE_BOOKING, booking.getPrice(),
                paymentMethodRepository.findAll().getFirst(), booking, OPENED_AT);
        payment.markCaptured("pi_booking");
        paymentRepository.save(payment);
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
