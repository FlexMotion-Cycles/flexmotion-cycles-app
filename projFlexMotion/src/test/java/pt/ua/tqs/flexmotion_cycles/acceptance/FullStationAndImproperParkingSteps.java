package pt.ua.tqs.flexmotion_cycles.acceptance;

import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.path.json.JsonPath;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/**
 * Steps for full_station_and_improper_parking.feature (FM-30). The lock closes through
 * telemetry readings, as the fleet sends them; results are read through the REST API and the
 * repositories.
 */
public class FullStationAndImproperParkingSteps {

    private static final String USERNAME = TestAccounts.INES;
    /** About 1 km from the stations of the other steps, so only this one is in range. */
    private static final GeoPoint STATION_LOCATION = new GeoPoint(40.6500, -8.6500);
    /** BR11: every conventional station has an overflow zone of this radius. */
    private static final double OVERFLOW_RADIUS_METERS = 10.0;
    private static final int BATTERY = 80;
    /** Same Earth radius as GeoPoint, so a point placed n metres north is n metres away. */
    private static final double METRES_PER_DEGREE_OF_LATITUDE = Math.toRadians(1) * 6_371_000;

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final PaymentRepository paymentRepository;
    private final FakeTelemetryAdapter telemetry;
    private final int port;
    private final TestAccounts accounts;

    private final Map<String, Station> stations = new HashMap<>();

    public FullStationAndImproperParkingSteps(StationRepository stationRepository,
            VehicleRepository vehicleRepository, PaymentRepository paymentRepository,
            FakeTelemetryAdapter telemetry, @Value("${local.server.port}") int port,
            TestAccounts accounts) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.paymentRepository = paymentRepository;
        this.telemetry = telemetry;
        this.port = port;
        this.accounts = accounts;
    }

    @Given("a conventional station {string} with capacity {int} and {int} docked e-bikes")
    public void aStationWithDockedEbikes(String name, int capacity, int docked) {
        Station station = stationRepository.save(Station.conventional(name, STATION_LOCATION,
                capacity, OVERFLOW_RADIUS_METERS));
        stations.put(name, station);
        for (int number = 1; number <= docked; number++) {
            vehicleRepository.save(new Vehicle("CT-%02d".formatted(number), VehicleType.E_BIKE,
                    BATTERY, station));
        }
    }

    @When("the telemetry reports {string} locked {double} m from {string} at {string}")
    public void telemetryReportsLockedMetresFrom(String code, double metres, String station,
            String lockedAt) {
        GeoPoint location = stations.get(station).getLocation();
        GeoPoint position = new GeoPoint(
                location.latitude() + metres / METRES_PER_DEGREE_OF_LATITUDE,
                location.longitude());
        telemetry.reportReading(new TelemetryReading(code, Instant.parse(lockedAt), BATTERY,
                position, true, null));
    }

    @Then("Inês's trip on {string} ended in the overflow zone of {string}")
    public void tripEndedInTheOverflowZone(String code, String station) {
        JsonPath pastTrips = asInes().when().get("/api/trips")
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath();
        String trip = "find { it.vehicleCode == '%s' }".formatted(code);

        assertThat(pastTrips.<Object>get(trip)).as("ended trip on %s", code).isNotNull();
        assertThat(pastTrips.getBoolean(trip + ".endedInOverflow")).isTrue();
        assertThat(pastTrips.getString(trip + ".endStationName")).isEqualTo(station);
    }

    @Then("Inês's active trip on {string} shows a parking fine of {bigdecimal} €")
    public void activeTripShowsAParkingFine(String code, BigDecimal fine) {
        JsonPath activeTrip = asInes().when().get("/api/trips/active")
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath();

        assertThat(activeTrip.getString("vehicleCode")).isEqualTo(code);
        assertThat(activeTrip.<BigDecimal>get("fines")).isEqualByComparingTo(fine);
    }

    @Then("Inês is charged a fine of {bigdecimal} € and a recovery cost of {bigdecimal} € for her trip on {string}")
    public void inesIsChargedTheFineAndRecovery(BigDecimal fine, BigDecimal recovery,
            String code) {
        // A second fine on the same trip makes this lookup fail: BR10 charges it once per trip.
        Payment charged = paymentRepository
                .findByTypeAndTripUsernameAndTripVehicleCode(PaymentType.FINE, USERNAME, code)
                .orElseThrow();

        assertThat(charged.getAmount()).isEqualByComparingTo(fine.add(recovery));
        assertThat(charged.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
    }

    @Then("Inês is not fined for her trip on {string}")
    public void inesIsNotFined(String code) {
        assertThat(paymentRepository.findByTypeAndTripUsernameAndTripVehicleCode(
                PaymentType.FINE, USERNAME, code)).isEmpty();
    }

    /** Inês's requests, with amounts read as BigDecimal so 30.00 compares exactly. */
    private RequestSpecification asInes() {
        return given().port(port)
                .config(RestAssured.config().jsonConfig(jsonConfig()
                        .numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)))
                .auth().oauth2(accounts.tokenOf(USERNAME));
    }
}
