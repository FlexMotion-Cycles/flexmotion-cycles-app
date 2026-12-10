package pt.ua.tqs.flexmotion_cycles.acceptance;

import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.PaymentMethodService;

/** Steps for book_accessible_vehicle.feature (FM-34): Rui acts through the REST API. */
public class AccessibleBookingSteps {

    private static final String USERNAME = "rui@valeclaro.test";
    private static final String BOOKINGS_URL = "/api/accessible-bookings";
    private static final GeoPoint HUB_LOCATION = new GeoPoint(40.6405, -8.6538);
    private static final int HUB_DOCKS = 4;
    private static final int BATTERY = 95;

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final PaymentMethodService paymentMethodService;
    private final FakePaymentAdapter payments;
    private final JdbcTemplate jdbcTemplate;
    private final int port;
    private final TestAccounts accounts;

    private Response response;
    private Long bookingId;

    public AccessibleBookingSteps(StationRepository stationRepository,
            VehicleRepository vehicleRepository, SupportNeedRepository supportNeedRepository,
            PaymentMethodService paymentMethodService,
            FakePaymentAdapter payments, JdbcTemplate jdbcTemplate,
            @Value("${local.server.port}") int port, TestAccounts accounts) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.paymentMethodService = paymentMethodService;
        this.payments = payments;
        this.jdbcTemplate = jdbcTemplate;
        this.port = port;
        this.accounts = accounts;
    }

    @Given("an accessible hub {string} with step-free access and a technician "
            + "from {string} to {string}")
    public void anAccessibleHub(String name, String from, String to) {
        stationRepository.save(Station.accessible(name, HUB_LOCATION, HUB_DOCKS, true,
                LocalTime.parse(from), LocalTime.parse(to)));
    }

    @Given("an available {string} {string} at {string}")
    public void anAvailableVehicle(String type, String code, String station) {
        vehicleRepository.save(
                new Vehicle(code, VehicleType.valueOf(type), BATTERY, station(station)));
    }

    /** Booking needs a verified email and a linked card (BR2). */
    @Given("Rui is logged in with a linked card that the payment sandbox accepts")
    public void ruiIsLoggedInWithALinkedCard() {
        accounts.endUser(USERNAME);
        paymentMethodService.link(USERNAME, FakePaymentAdapter.APPROVED_CARD);
    }

    @Given("the payment sandbox declines the charges on Rui's card")
    public void theSandboxDeclinesRuisCharges() {
        payments.declineChargesFor(FakePaymentAdapter.APPROVED_CARD);
    }

    @When("Rui looks at the accessible vehicle types")
    public void ruiLooksAtTheAccessibleVehicleTypes() {
        response = asRui().when().get("/api/accessible-vehicle-types");
    }

    @When("Rui looks for a {string}")
    public void ruiLooksFor(String type) {
        response = asRui().queryParam("type", type).when().get("/api/stations/accessible");
    }

    /** Rui rides himself; his support need gives access to the vehicle's type (US-17). */
    @When("Rui books {string} on {string} from {string} to {string} returning at {string}")
    public void ruiBooks(String code, String day, String start, String end, String returnHub) {
        VehicleType type = vehicleRepository.findByCode(code).orElseThrow().getType();
        Long needId = TestPassengers.savedNeedFor(supportNeedRepository, type).getId();
        response = asRui()
                .contentType(ContentType.JSON)
                .body(Map.of("vehicleCode", code, "returnStationId", station(returnHub).getId(),
                        "day", day, "start", start, "end", end,
                        "passengerName", "Rui Tavares", "usesWheelchair", true,
                        "supportNeedIds", List.of(needId)))
                .when().post(BOOKINGS_URL);
        if (response.statusCode() == HttpStatus.CREATED.value()) {
            bookingId = response.jsonPath().getLong("id");
        }
    }

    @Given("Rui booked {string} on {string} from {string} to {string} returning at {string}")
    public void ruiBooked(String code, String day, String start, String end, String returnHub) {
        ruiBooks(code, day, start, end, returnHub);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    }

    @Then("Rui sees these types, each with a description:")
    public void ruiSeesTheseTypes(List<String> types) {
        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.value());
        JsonPath listed = response.jsonPath();
        assertThat(listed.getList("type", String.class))
                .containsExactlyInAnyOrderElementsOf(types);
        assertThat(listed.getList("description", String.class)).allSatisfy(
                description -> assertThat(description).isNotBlank());
    }

    @Then("Rui sees {string} with step-free access and a technician from {string} to {string}")
    public void ruiSeesTheHub(String name, String from, String to) {
        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.value());
        Map<String, Object> hub = response.jsonPath().getMap(hubPath(name));
        assertThat(hub.get("stepFreeAccess")).isEqualTo(true);
        assertThat(LocalTime.parse((String) hub.get("technicianFrom")))
                .isEqualTo(LocalTime.parse(from));
        assertThat(LocalTime.parse((String) hub.get("technicianTo")))
                .isEqualTo(LocalTime.parse(to));
    }

    @Then("{string} is offered at {string}")
    public void isOfferedAt(String code, String hub) {
        assertThat(response.jsonPath()
                .getList(hubPath(hub) + ".availableVehicles.code", String.class))
                .contains(code);
    }

    @Then("{string} is not offered")
    public void isNotOffered(String code) {
        assertThat(response.jsonPath().getList("availableVehicles.flatten().code", String.class))
                .doesNotContain(code);
    }

    @Then("the booking is accepted")
    public void theBookingIsAccepted() {
        assertThat(response.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    }

    @Then("the booking is refused")
    public void theBookingIsRefused() {
        assertThat(response.statusCode()).isEqualTo(HttpStatus.CONFLICT.value());
    }

    @Then("the payment is declined")
    public void thePaymentIsDeclined() {
        assertThat(response.statusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED.value());
    }

    @Then("his booking is {string} with a price of {bigdecimal} €")
    public void hisBookingIs(String status, BigDecimal price) {
        JsonPath booking = asRui()
                .config(RestAssured.config().jsonConfig(jsonConfig()
                        .numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)))
                .when().get(BOOKINGS_URL + "/" + bookingId)
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath();
        assertThat(booking.getString("status")).isEqualTo(status);
        assertThat(booking.<BigDecimal>get("price")).isEqualByComparingTo(price);
    }

    @Then("Rui is charged {bigdecimal} € for his booking")
    public void ruiIsChargedForHisBooking(BigDecimal amount) {
        Map<String, Object> payment = jdbcTemplate.queryForMap(
                "SELECT type, status, amount FROM payments WHERE accessible_booking_id = ?",
                bookingId);
        assertThat(payment.get("type")).isEqualTo("ACCESSIBLE_BOOKING");
        assertThat(payment.get("status")).isEqualTo("CAPTURED");
        assertThat((BigDecimal) payment.get("amount")).isEqualByComparingTo(amount);
    }

    @Then("Rui has no accessible bookings")
    public void ruiHasNoAccessibleBookings() {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM accessible_bookings WHERE username = ?", Long.class,
                USERNAME)).isZero();
    }

    private RequestSpecification asRui() {
        return given().port(port).auth().oauth2(accounts.tokenOf(USERNAME));
    }

    /** Stations of the scenario, looked up by name (created by this or other step classes). */
    private Station station(String name) {
        return stationRepository.findAll().stream()
                .filter(station -> station.getName().equals(name))
                .findFirst().orElseThrow();
    }

    private static String hubPath(String name) {
        return "find { it.name == '" + name + "' }";
    }
}
