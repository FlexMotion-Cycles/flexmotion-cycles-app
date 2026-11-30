package pt.ua.tqs.flexmotion_cycles.acceptance;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.Response;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.services.PaymentMethodService;
import pt.ua.tqs.flexmotion_cycles.services.ReservationExpiryScheduler;
import pt.ua.tqs.flexmotion_cycles.services.ReservationService;

/** Steps for reserve_ebike.feature (FM-29): Inês acts through the REST API. */
public class ReservationSteps {

    private static final String USERNAME = TestAccounts.INES;
    private static final String OTHER_USER = "rui@valeclaro.test";

    private final MutableClock clock;
    private final ReservationService reservationService;
    private final PaymentMethodService paymentMethodService;
    private final ReservationExpiryScheduler expiryScheduler;
    private final JdbcTemplate jdbcTemplate;
    private final int port;
    private final TestAccounts accounts;

    private Response response;
    private Long reservationId;

    public ReservationSteps(MutableClock clock, ReservationService reservationService,
            PaymentMethodService paymentMethodService,
            ReservationExpiryScheduler expiryScheduler, JdbcTemplate jdbcTemplate,
            @Value("${local.server.port}") int port,
            TestAccounts accounts) {
        this.clock = clock;
        this.reservationService = reservationService;
        this.paymentMethodService = paymentMethodService;
        this.expiryScheduler = expiryScheduler;
        this.jdbcTemplate = jdbcTemplate;
        this.port = port;
        this.accounts = accounts;
    }

    @Given("the time is {string}")
    public void theTimeIs(String time) {
        clock.setInstant(Instant.parse(time));
    }

    @When("Inês reserves {string}")
    public void inesReserves(String code) {
        response = given().port(port)
                .auth().oauth2(accounts.tokenOf(USERNAME))
                .contentType(ContentType.JSON)
                .body("{\"vehicleCode\": \"" + code + "\"}")
                .when().post("/api/reservations");
        if (response.statusCode() == HttpStatus.CREATED.value()) {
            reservationId = response.jsonPath().getLong("id");
        }
    }

    @Given("Inês reserved {string}")
    public void inesReserved(String code) {
        inesReserves(code);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    }

    /** Through the services: in these scenarios only Inês acts through the API. */
    @Given("another user reserved {string}")
    public void anotherUserReserved(String code) {
        accounts.endUser(OTHER_USER);
        paymentMethodService.link(OTHER_USER, FakePaymentAdapter.APPROVED_CARD);
        reservationService.reserve(OTHER_USER, code);
    }

    @When("the reservation expiry check runs")
    public void theReservationExpiryCheckRuns() {
        expiryScheduler.expireDueReservations();
    }

    @Then("the reservation is refused")
    public void theReservationIsRefused() {
        assertThat(response.statusCode()).isEqualTo(HttpStatus.CONFLICT.value());
    }

    @Then("her reservation is {string}")
    public void herReservationIs(String status) {
        assertThat(herReservation().getString("status")).isEqualTo(status);
    }

    @Then("her reservation is {string} until {string} with a fee of {bigdecimal} €")
    public void herReservationIsUntilWithAFeeOf(String status, String expiresAt, BigDecimal fee) {
        JsonPath reservation = herReservation();
        assertThat(reservation.getString("status")).isEqualTo(status);
        assertThat(Instant.parse(reservation.getString("expiresAt")))
                .isEqualTo(Instant.parse(expiresAt));
        assertThat(reservation.<BigDecimal>get("fee")).isEqualByComparingTo(fee);
    }

    @Then("Inês is charged {bigdecimal} € for her reservation")
    public void inesIsChargedForHerReservation(BigDecimal amount) {
        Map<String, Object> payment = jdbcTemplate.queryForMap(
                "SELECT type, status, amount FROM payments WHERE reservation_id = ?",
                reservationId);
        assertThat(payment.get("type")).isEqualTo("RESERVATION_FEE");
        assertThat(payment.get("status")).isEqualTo("CAPTURED");
        assertThat((BigDecimal) payment.get("amount")).isEqualByComparingTo(amount);
    }

    private JsonPath herReservation() {
        return given().port(port)
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)))
                .auth().oauth2(accounts.tokenOf(USERNAME))
                .when().get("/api/reservations/" + reservationId)
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath();
    }
}
