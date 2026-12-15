package pt.ua.tqs.flexmotion_cycles.boundary;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class DamageLiabilityApiIT {

    private static final String CODE = "EB-DAMAGE-01";
    private static final String PREVIOUS_RIDER = "rui.damage-api@valeclaro.test";
    private static final String REPORTER = "ines.damage-api@valeclaro.test";
    private static final String TECHNICIAN = "bruno.damage-api@valeclaro.test";
    private static final String OTHER_OPERATOR = "carla.damage-api@valeclaro.test";
    private static final Instant PREVIOUS_START = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant PREVIOUS_END = Instant.parse("2026-12-01T09:20:00Z");
    private static final Instant REPORTING_START = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant REPORTED_AT = Instant.parse("2026-12-01T10:03:00Z");
    private static final int MAX_TRIP_MINUTES = 90;
    private static final TripCost COST = new TripCost(new BigDecimal("1.00"), 20, 0,
            new BigDecimal("3.00"), new BigDecimal("0.00"), new BigDecimal("0.00"),
            new BigDecimal("4.00"));

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final TripRepository tripRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    private Station station;
    private Vehicle vehicle;
    private PaymentMethod card;
    private Trip previousTrip;
    private Trip reportingTrip;
    private MaintenanceTicket ticket;

    @Autowired
    DamageLiabilityApiIT(StationRepository stationRepository,
            VehicleRepository vehicleRepository, TripRepository tripRepository,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            UserRepository userRepository, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.tripRepository = tripRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
    }

    @BeforeEach
    void setUp() {
        station = stationRepository.save(
                new Station("Damage API", 40.6510, -8.6610, 10, StationType.CONVENTIONAL));
        vehicle = vehicleRepository.save(new Vehicle(CODE, VehicleType.E_BIKE, 80, station));
        accounts.endUser(PREVIOUS_RIDER);
        accounts.endUser(REPORTER);
        card = new PaymentMethod(PREVIOUS_RIDER, FakePaymentAdapter.APPROVED_CARD, "4242");
        card.makeDefault();
        card = paymentMethodRepository.save(card);
        previousTrip = new Trip(PREVIOUS_RIDER, vehicle, PREVIOUS_START);
        previousTrip.start(PREVIOUS_START, MAX_TRIP_MINUTES);
        previousTrip.end(PREVIOUS_END, station, COST);
        previousTrip = tripRepository.save(previousTrip);
        paymentRepository.save(new Payment(PaymentType.DEPOSIT, new BigDecimal("10.00"), card,
                previousTrip, PREVIOUS_START));
        reportingTrip = new Trip(REPORTER, vehicle, REPORTING_START);
        reportingTrip.start(REPORTING_START, MAX_TRIP_MINUTES);
        reportingTrip = tripRepository.save(reportingTrip);
        MaintenanceTicket report = MaintenanceTicket.forDamageReport(reportingTrip,
                "Broken mudguard", REPORTED_AT, Duration.ofHours(48));
        report.assignTo(operator(TECHNICIAN));
        ticket = maintenanceTicketRepository.save(report);
    }

    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll(paymentRepository.findByTripUsername(PREVIOUS_RIDER));
        maintenanceTicketRepository.deleteById(ticket.getId());
        tripRepository.deleteAll(List.of(previousTrip, reportingTrip));
        paymentMethodRepository.deleteById(card.getId());
        vehicleRepository.deleteById(vehicle.getId());
        stationRepository.deleteById(station.getId());
        List.of(PREVIOUS_RIDER, REPORTER, TECHNICIAN, OTHER_OPERATOR).forEach(email ->
                userRepository.findByEmail(email).ifPresent(userRepository::delete));
    }

    @Test
    @Requirement("FM-39")
    void assignedTechnicianConfirmsAndThePreviousRiderIsChargedAndBanned() {
        confirm(tokenOf(operator(TECHNICIAN)))
                .statusCode(200)
                .body("liableUser", equalTo(PREVIOUS_RIDER));

        assertThat(userRepository.findByEmail(PREVIOUS_RIDER).orElseThrow().isBanned())
                .isTrue();
        assertThat(paymentRepository.findByTripUsername(PREVIOUS_RIDER))
                .filteredOn(payment -> payment.getType() == PaymentType.DAMAGE)
                .singleElement()
                .satisfies(payment -> {
                    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
                    assertThat(payment.getAmount()).isEqualByComparingTo("50.00");
                });
    }

    @Test
    @Requirement("FM-39")
    void anotherOperatorCannotConfirmTheDamage() {
        confirm(tokenOf(operator(OTHER_OPERATOR))).statusCode(403);

        assertThat(userRepository.findByEmail(PREVIOUS_RIDER).orElseThrow().isBanned())
                .isFalse();
    }

    @Test
    @Requirement("FM-39")
    void bannedRiderCannotStartANewTrip() {
        confirm(tokenOf(operator(TECHNICIAN))).statusCode(200);

        given().port(port)
                .auth().oauth2(accounts.tokenOf(PREVIOUS_RIDER))
                .contentType(ContentType.JSON)
                .body("{\"vehicleCode\": \"" + CODE + "\"}")
                .when().post("/api/trips")
                .then().statusCode(403);
    }

    private ValidatableResponse confirm(String token) {
        return given().port(port)
                .auth().oauth2(token)
                .contentType(ContentType.JSON)
                .body("{\"repairCost\": 40.00}")
                .when().post("/api/maintenance-tickets/{id}/damage-confirmation", ticket.getId())
                .then();
    }

    private User operator(String email) {
        return userRepository.findByEmail(email).orElseGet(() -> {
            User user = new User("Operator", email, "not-a-password-hash",
                    LocalDate.of(1988, 6, 1));
            user.confirmEmail();
            user.changeRole(Role.OPERATOR);
            return userRepository.save(user);
        });
    }

    private String tokenOf(User user) {
        return tokenService.issue(user).value();
    }
}
