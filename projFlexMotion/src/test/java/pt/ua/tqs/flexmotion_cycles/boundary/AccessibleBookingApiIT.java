package pt.ua.tqs.flexmotion_cycles.boundary;

import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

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
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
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
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.PaymentMethodService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/** US-16 (FM-34): booking an accessible vehicle through the API, on a real database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class AccessibleBookingApiIT {

    private static final String BOOKINGS_URL = "/api/accessible-bookings";
    private static final String RUI = "rui@valeclaro.test";
    private static final String INES = TestAccounts.INES;
    private static final String CODE = "HB-01";
    private static final BigDecimal PRICE = new BigDecimal("5.00");
    /** Bookings start in the future and the tests run with the real clock. */
    private static final int DAYS_AHEAD = 7;

    private final AccessibleBookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final PaymentMethodService paymentMethodService;
    private final FakePaymentAdapter payments;
    private final Clock clock;
    private final int port;
    private final TestAccounts accounts;

    private Long marginalId;
    private Long needId;
    private LocalDate day;

    @Autowired
    AccessibleBookingApiIT(AccessibleBookingRepository bookingRepository,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            TripRepository tripRepository, ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            SupportNeedRepository supportNeedRepository,
            PaymentMethodService paymentMethodService, FakePaymentAdapter payments, Clock clock,
            UserRepository userRepository, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.paymentMethodService = paymentMethodService;
        this.payments = payments;
        this.clock = clock;
        this.port = port;
        this.accounts = new TestAccounts(userRepository, tokenService);
    }

    /** The database is shared with other ITs: start clean, children first. */
    @BeforeEach
    void setUp() {
        cleanUp();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        maintenanceTicketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        Station marginal = stationRepository.save(hub("Marginal"));
        marginalId = marginal.getId();
        vehicleRepository.save(new Vehicle(CODE, VehicleType.HANDBIKE, 95, marginal));
        needId = TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE).getId();
        accounts.endUser(RUI);
        accounts.endUser(INES);
        paymentMethodService.link(RUI, FakePaymentAdapter.APPROVED_CARD);
        day = LocalDate.now(clock).plusDays(DAYS_AHEAD);
    }

    /** Other ITs delete vehicles and stations but not accessible bookings. */
    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        TestPassengers.deleteSavedNeeds(supportNeedRepository);
        paymentMethodRepository.deleteAll();
        payments.reset();
    }

    /** Scenario C3: Rui books a handbike for Saturday morning and pays the fixed price. */
    @Test
    @Requirement("FM-34")
    void bookingChargesTheFixedPriceAndCanBeReadBack() {
        int id = book(RUI, "10:00", "11:30")
                .statusCode(201)
                .body("status", equalTo("CONFIRMED"))
                .body("vehicleCode", equalTo(CODE))
                .body("price", comparesEqualTo(PRICE))
                .extract().path("id");

        as(RUI).when().get(BOOKINGS_URL + "/" + id).then()
                .statusCode(200)
                .body("id", equalTo(id))
                .body("pickupHub", equalTo("Marginal"));
        assertThat(paymentRepository.findAll()).singleElement().satisfies(payment -> {
            assertThat(payment.getType()).isEqualTo(PaymentType.ACCESSIBLE_BOOKING);
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
            assertThat(payment.getAmount()).isEqualByComparingTo(PRICE);
        });
    }

    /** BR21: after 10:00-11:30, 11:29-12:30 overlaps and 11:30-13:00 does not. */
    @Test
    @Requirement("FM-34")
    void anOverlappingBookingIsAConflictAndAnAdjacentOneIsAccepted() {
        book(RUI, "10:00", "11:30").statusCode(201);

        book(RUI, "11:29", "12:30").statusCode(409);
        book(RUI, "11:30", "13:00").statusCode(201);
    }

    /** BR20: the start must be within the technician hours (9:00-18:00). */
    @Test
    @Requirement("FM-34")
    void aStartBeforeTheTechnicianHoursIsAConflict() {
        book(RUI, "08:59", "10:00")
                .statusCode(409)
                .body("detail", containsString("technician hours"));
    }

    @Test
    @Requirement("FM-34")
    void aDeclinedPaymentLeavesNoBookingAndNoPayment() {
        payments.declineChargesFor(FakePaymentAdapter.APPROVED_CARD);

        book(RUI, "10:00", "11:30").statusCode(402);

        assertThat(bookingRepository.count()).isZero();
        assertThat(paymentRepository.count()).isZero();
    }

    @Test
    @Requirement("FM-34")
    void aBookingOfAnotherUserIsNotFound() {
        int id = book(RUI, "10:00", "11:30").statusCode(201).extract().path("id");

        as(INES).when().get(BOOKINGS_URL + "/" + id).then().statusCode(404);
    }

    private ValidatableResponse book(String username, String start, String end) {
        return as(username)
                .contentType(ContentType.JSON)
                .body(Map.of("vehicleCode", CODE, "returnStationId", marginalId,
                        "day", day.toString(), "start", start, "end", end,
                        "passengerName", TestPassengers.PASSENGER_NAME, "usesWheelchair", true,
                        "supportNeedIds", List.of(needId)))
                .when().post(BOOKINGS_URL).then();
    }

    private RequestSpecification as(String username) {
        return given().port(port)
                .auth().oauth2(accounts.tokenOf(username))
                .config(RestAssured.config().jsonConfig(jsonConfig()
                        .numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)));
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }
}
