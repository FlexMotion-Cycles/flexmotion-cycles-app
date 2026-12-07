package pt.ua.tqs.flexmotion_cycles.boundary;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.restassured.response.ValidatableResponse;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * Telemetry → battery-swap task → swap recorded through the API (US-22, BR15). Cleans up only
 * its own rows, because other API tests share this context and its database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class BatterySwapApiIT {

    private static final String CODE = "EB-SWAP-01";
    private static final String OPERATOR = "bruno.swap-api@valeclaro.test";
    private static final String END_USER = "ines.swap-api@valeclaro.test";
    private static final Instant READ_AT = Instant.parse("2026-12-05T07:30:00Z");

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final FakeTelemetryAdapter telemetry;
    private final TestAccounts accounts;
    private final int port;

    private Station station;
    private Vehicle vehicle;

    @Autowired
    BatterySwapApiIT(StationRepository stationRepository, VehicleRepository vehicleRepository,
            BatterySwapTaskRepository batterySwapTaskRepository, UserRepository userRepository,
            TokenService tokenService, FakeTelemetryAdapter telemetry,
            @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.telemetry = telemetry;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
    }

    @BeforeEach
    void setUp() {
        station = stationRepository.save(
                new Station("Swap API", 40.6500, -8.6600, 10, StationType.CONVENTIONAL));
        vehicle = vehicleRepository.save(new Vehicle(CODE, VehicleType.E_BIKE, 80, station));
    }

    @AfterEach
    void cleanUp() {
        batterySwapTaskRepository.deleteAll();
        vehicleRepository.deleteById(vehicle.getId());
        stationRepository.deleteById(station.getId());
        userRepository.findByEmail(OPERATOR).ifPresent(userRepository::delete);
        userRepository.findByEmail(END_USER).ifPresent(userRepository::delete);
    }

    @Test
    @Requirement("FM-40")
    void telemetryBelowTheCriticalLevelOpensATaskAndTheVehicleIsInMaintenance() {
        reportBattery(19);

        assertThat(batterySwapTaskRepository.countByVehicleCodeAndStatus(CODE, TaskStatus.OPEN))
                .isEqualTo(1);
        assertThat(stateOfTheVehicle()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void operatorRecordsTheSwapAndTheVehicleIsAvailable() {
        reportBattery(19);

        recordSwap(operatorToken(), CODE)
                .statusCode(200)
                .body("vehicleCode", equalTo(CODE))
                .body("status", equalTo("DONE"))
                .body("completedAt", notNullValue());

        assertThat(batterySwapTaskRepository.countByVehicleCodeAndStatus(CODE, TaskStatus.OPEN))
                .isZero();
        assertThat(stateOfTheVehicle()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    @Requirement("FM-40")
    void recordingASwapWithoutAnOpenTaskIsAConflict() {
        recordSwap(operatorToken(), CODE).statusCode(409);
    }

    @Test
    @Requirement("FM-40")
    void recordingASwapOfAnUnknownVehicleIsNotFound() {
        recordSwap(operatorToken(), "XX-9999").statusCode(404);
    }

    @Test
    @Requirement("FM-40")
    void anEndUserCannotRecordASwap() {
        reportBattery(19);

        recordSwap(accounts.tokenOf(END_USER), CODE).statusCode(403);

        assertThat(stateOfTheVehicle()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void activatingAVehicleWaitingForASwapIsAConflict() {
        reportBattery(19);

        given().port(port)
                .auth().oauth2(operatorToken())
                .when().patch("/api/vehicles/{id}/activate", vehicle.getId())
                .then().statusCode(409);

        assertThat(stateOfTheVehicle()).isEqualTo(VehicleState.MAINTENANCE);
    }

    private void reportBattery(int batteryPercent) {
        telemetry.reportReading(new TelemetryReading(CODE, READ_AT, batteryPercent,
                station.getLocation(), true, null));
    }

    private ValidatableResponse recordSwap(String token, String code) {
        return given().port(port)
                .auth().oauth2(token)
                .when().post("/api/vehicles/{code}/battery-swap", code)
                .then();
    }

    private String operatorToken() {
        User operator = userRepository.findByEmail(OPERATOR).orElseGet(() -> {
            User user = new User("Bruno", OPERATOR, "not-a-password-hash",
                    LocalDate.of(1988, 6, 1));
            user.confirmEmail();
            user.changeRole(Role.OPERATOR);
            return userRepository.save(user);
        });
        return tokenService.issue(operator).value();
    }

    private VehicleState stateOfTheVehicle() {
        return vehicleRepository.findByCode(CODE).orElseThrow().getState();
    }
}
