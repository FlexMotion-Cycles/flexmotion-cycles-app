package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import static io.restassured.RestAssured.given;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-18 (FM-36) and US-19 (FM-37): the hub operations API on a real database, with the real
 * clock.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class HubOperationsApiIT {

    private static final String HUB_URL = "/api/operator/hub";
    private static final String BRUNO = "bruno@valeclaro.test";
    private static final String MARTA = "marta@valeclaro.test";
    private static final String CODE = "HB-01";
    private static final int BATTERY = 80;
    private static final Duration TICKET_SLA = Duration.ofHours(48);
    private static final String UNUSED_PASSWORD_HASH = "not-a-password-hash";
    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 6, 1);
    private static final Duration BOOKING_DURATION = Duration.ofHours(1);
    /** The agenda shows the returns due before the next day starts: end just before it. */
    private static final Duration BEFORE_MIDNIGHT = Duration.ofSeconds(1);

    private final AccessibleBookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final UserRepository userRepository;
    private final AccessibleBookingProperties bookingProperties;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final int port;

    private Station riverside;
    private Vehicle handbike;
    private Long bookingId;

    @Autowired
    HubOperationsApiIT(AccessibleBookingRepository bookingRepository,
            PaymentRepository paymentRepository, TripRepository tripRepository,
            ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            SupportNeedRepository supportNeedRepository, UserRepository userRepository,
            AccessibleBookingProperties bookingProperties, TokenService tokenService,
            TransactionTemplate transaction, Clock clock,
            @Value("${local.server.port}") int port) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.userRepository = userRepository;
        this.bookingProperties = bookingProperties;
        this.tokenService = tokenService;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.transaction = transaction;
        this.clock = clock;
        this.port = port;
    }

    /**
     * Bruno staffs Riverside Hub and Marta staffs Harbour Hub. Rui's handbike booking starts
     * now, so it is always today's, and HB-01 is picked up and returned at Riverside.
     */
    @BeforeEach
    void setUp() {
        cleanUp();
        riverside = hubStaffedBy("Riverside Hub", BRUNO);
        hubStaffedBy("Harbour Hub", MARTA);
        handbike = vehicleRepository.save(
                new Vehicle(CODE, VehicleType.HANDBIKE, BATTERY, riverside));
        bookingId = saveBookingStartingAt(clock.instant().truncatedTo(ChronoUnit.MINUTES));
    }

    /**
     * Rui's handbike booking from Riverside, saved directly (synthetic data). It lasts an hour
     * but ends on the day it starts, so late in the evening its return is still on that day's
     * agenda instead of the next day's.
     */
    private Long saveBookingStartingAt(Instant startsAt) {
        AccessibleBooking booking = new AccessibleBooking("rui", handbike, riverside, riverside,
                startsAt, endOnTheSameDay(startsAt), new BigDecimal("5.00"),
                startsAt.minus(Duration.ofDays(1)), TestPassengers.passengerWith(
                        TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE)));
        return bookingRepository.save(booking).getId();
    }

    /** One hour after the start, or just before midnight in the bookings' time zone. */
    private Instant endOnTheSameDay(Instant startsAt) {
        ZoneId zone = bookingProperties.timeZone();
        Instant lastMomentOfTheDay = LocalDate.ofInstant(startsAt, zone).plusDays(1)
                .atStartOfDay(zone).toInstant().minus(BEFORE_MIDNIGHT);
        Instant oneHourLater = startsAt.plus(BOOKING_DURATION);
        return oneHourLater.isBefore(lastMomentOfTheDay) ? oneHourLater : lastMomentOfTheDay;
    }

    /**
     * Other ITs share the database and may leave trips or reservations of their vehicles:
     * remove them too, children first.
     */
    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        TestPassengers.deleteSavedNeeds(supportNeedRepository);
        maintenanceTicketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
    }

    @Test
    @Requirement("FM-36")
    void aTechnicianSeesTodaysPickUpsWithTheBatteryAndTheSupportNeeds() {
        as(BRUNO).when().get(HUB_URL + "/agenda").then()
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].kind", equalTo("PICK_UP"))
                .body("[0].booking.id", equalTo(bookingId.intValue()))
                .body("[0].booking.vehicleCode", equalTo(CODE))
                .body("[0].booking.batteryLevel", equalTo(BATTERY))
                .body("[0].booking.passengerName", equalTo(TestPassengers.PASSENGER_NAME))
                .body("[0].booking.supportNeeds", contains("Test support need for HANDBIKE"));
        as(MARTA).when().get(HUB_URL + "/agenda").then()
                .statusCode(200)
                .body("size()", equalTo(0));
    }

    @Test
    @Requirement("FM-36")
    void theStartAndTheReturnChangeTheBookingAndTheVehicle() {
        start(BRUNO).statusCode(200)
                .body("status", equalTo("IN_PROGRESS"))
                .body("startedAt", notNullValue());
        assertThat(vehicle().getState()).isEqualTo(VehicleState.IN_USE);
        as(BRUNO).when().get(HUB_URL + "/agenda").then()
                .statusCode(200)
                .body("kind", contains("RETURN"));

        recordReturn(BRUNO, "{\"condition\": \"OK\"}").statusCode(200)
                .body("status", equalTo("COMPLETED"))
                .body("returnedAt", notNullValue())
                .body("returnCondition", equalTo("OK"))
                .body("late", equalTo(false));
        assertThat(vehicle().getState()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(stationOfTheVehicle()).isEqualTo("Riverside Hub");
        assertThat(maintenanceTicketRepository.count()).isZero();
    }

    @Test
    @Requirement("FM-36")
    void aFaultyReturnSendsTheVehicleToMaintenanceWithAStaffTicket() {
        start(BRUNO).statusCode(200);

        recordReturn(BRUNO, "{\"condition\": \"FAULTY\", \"note\": \"Brake cable loose\"}")
                .statusCode(200)
                .body("returnCondition", equalTo("FAULTY"));

        assertThat(vehicle().getState()).isEqualTo(VehicleState.MAINTENANCE);
        assertThat(maintenanceTicketRepository.findAll()).singleElement().satisfies(ticket -> {
            assertThat(ticket.getOrigin()).isEqualTo(TicketOrigin.STAFF);
            assertThat(ticket.getDescription()).isEqualTo(
                    "Faulty at the return of booking " + bookingId + ": Brake cable loose");
            assertThat(ticket.getDeadline()).isEqualTo(ticket.getOpenedAt().plus(TICKET_SLA));
        });
    }

    @Test
    @Requirement("FM-36")
    void onlyATechnicianOfTheHubCanStartTheBooking() {
        start(MARTA).statusCode(403);
        given().port(port).auth().oauth2(accounts.tokenOf(TestAccounts.INES))
                .when().post(HUB_URL + "/bookings/{id}/start", bookingId)
                .then().statusCode(403);
        given().port(port)
                .when().post(HUB_URL + "/bookings/{id}/start", bookingId)
                .then().statusCode(401);
        assertThat(vehicle().getState()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    @Requirement("FM-36")
    void aBookingStartsOnceAndIsReturnedOnce() {
        start(BRUNO).statusCode(200);
        start(BRUNO).statusCode(409);

        recordReturn(BRUNO, "{\"condition\": \"OK\"}").statusCode(200);
        recordReturn(BRUNO, "{\"condition\": \"OK\"}").statusCode(409);
    }

    @Test
    @Requirement("FM-36")
    void aReturnNoteLongerThanTheTicketAllowsIsABadRequest() {
        start(BRUNO).statusCode(200);

        recordReturn(BRUNO, "{\"condition\": \"FAULTY\", \"note\": \""
                + "x".repeat(HubReturnRequest.MAX_NOTE_LENGTH + 1) + "\"}")
                .statusCode(400);
        assertThat(vehicle().getState()).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    @Requirement("FM-36")
    void anUnknownBookingIsNotFound() {
        as(BRUNO).when().post(HUB_URL + "/bookings/{id}/start", bookingId + 1)
                .then().statusCode(404);
    }
    
    /** BR22: a passenger who has not arrived 30 minutes after the start releases the vehicle. */
    @Test
    @Requirement("FM-37")
    void aNoShowAfterTheWaitReleasesTheVehicle() {
        Long missed = saveBookingStartingAt(
                clock.instant().truncatedTo(ChronoUnit.MINUTES).minus(Duration.ofHours(2)));

        noShow(BRUNO, missed).statusCode(200)
                .body("id", equalTo(missed.intValue()))
                .body("status", equalTo("NO_SHOW"));

        assertThat(bookingRepository.findById(missed).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.NO_SHOW);
        assertThat(vehicle().getState()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(stationOfTheVehicle()).isEqualTo("Riverside Hub");
        noShow(BRUNO, missed).statusCode(409);
    }

    /** The booking of setUp started at most a minute ago: too early for a no-show. */
    @Test
    @Requirement("FM-37")
    void aNoShowBeforeTheWaitIsRefused() {
        noShow(BRUNO, bookingId).statusCode(409)
                .body("detail", containsString("can be marked as no-show from"));

        assertThat(bookingRepository.findById(bookingId).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    @Requirement("FM-37")
    void onlyATechnicianOfThePickUpHubCanMarkANoShow() {
        Long missed = saveBookingStartingAt(
                clock.instant().truncatedTo(ChronoUnit.MINUTES).minus(Duration.ofHours(2)));

        noShow(MARTA, missed).statusCode(403);
        given().port(port).auth().oauth2(accounts.tokenOf(TestAccounts.INES))
                .when().post(HUB_URL + "/bookings/{id}/no-show", missed)
                .then().statusCode(403);

        assertThat(bookingRepository.findById(missed).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.CONFIRMED);
    }

    private ValidatableResponse noShow(String email, Long id) {
        return as(email).when().post(HUB_URL + "/bookings/{id}/no-show", id).then();
    }

    private Station hubStaffedBy(String name, String technicianEmail) {
        Station hub = Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        hub.addTechnician(operator(technicianEmail));
        return stationRepository.save(hub);
    }

    /** The OPERATOR account with this email, created the first time (synthetic data). */
    private User operator(String email) {
        User user = userRepository.findByEmail(email).orElseGet(() ->
                new User("Technician", email, UNUSED_PASSWORD_HASH, ADULT_BIRTH_DATE));
        user.changeRole(Role.OPERATOR);
        return userRepository.save(user);
    }

    private RequestSpecification as(String email) {
        return given().port(port).auth().oauth2(tokenService.issue(operator(email)).value());
    }

    private ValidatableResponse start(String email) {
        return as(email).when().post(HUB_URL + "/bookings/{id}/start", bookingId).then();
    }

    private ValidatableResponse recordReturn(String email, String body) {
        return as(email).contentType(ContentType.JSON).body(body)
                .when().post(HUB_URL + "/bookings/{id}/return", bookingId).then();
    }

    private Vehicle vehicle() {
        return vehicleRepository.findByCode(CODE).orElseThrow();
    }

    /** The vehicle's station is loaded lazily: read it in a transaction. */
    private String stationOfTheVehicle() {
        return transaction.execute(status -> vehicle().getStation().getName());
    }
}