package pt.ua.tqs.flexmotion_cycles.acceptance;

import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;

/** Steps of US-15 (FM-33): the trip total charged at the end and settling what is pending. */
public class ChargeAtTripEndSteps {

    private static final String PENDING_URL = "/api/payments/pending";

    private final FakePaymentAdapter payments;
    private final PaymentRepository paymentRepository;
    private final int port;
    private final String username;
    private final String password;

    private Response settleResponse;

    public ChargeAtTripEndSteps(FakePaymentAdapter payments, PaymentRepository paymentRepository,
            @Value("${local.server.port}") int port,
            @Value("${spring.security.user.name}") String username,
            @Value("${spring.security.user.password}") String password) {
        this.payments = payments;
        this.paymentRepository = paymentRepository;
        this.port = port;
        this.username = username;
        this.password = password;
    }

    /** The deposit hold still passes; only charges fail (the 4242 card of the scenarios). */
    @Given("the payment sandbox declines the charges on Inês's card")
    public void theSandboxDeclinesTheCharges() {
        payments.declineChargesFor(FakePaymentAdapter.APPROVED_CARD);
    }

    @Given("the payment sandbox accepts the charges on Inês's card again")
    public void theSandboxAcceptsTheChargesAgain() {
        payments.acceptChargesFor(FakePaymentAdapter.APPROVED_CARD);
    }

    @Then("Inês's trip on {string} is paid with a charge of {bigdecimal} €")
    public void theTripIsPaid(String vehicleCode, BigDecimal amount) {
        Payment charge = paymentOfTrip(PaymentType.TRIP, vehicleCode);
        assertThat(charge.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(charge.getAmount()).isEqualByComparingTo(amount);
    }

    @Then("the deposit of Inês's trip on {string} is released")
    public void theDepositIsReleased(String vehicleCode) {
        assertThat(paymentOfTrip(PaymentType.DEPOSIT, vehicleCode).getStatus())
                .isEqualTo(PaymentStatus.RELEASED);
        assertThat(payments.openAuthorizations()).isEmpty();
    }

    @Then("the deposit of Inês's trip on {string} is captured for {bigdecimal} €")
    public void theDepositIsCaptured(String vehicleCode, BigDecimal amount) {
        Payment deposit = paymentOfTrip(PaymentType.DEPOSIT, vehicleCode);
        assertThat(deposit.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(deposit.getAmount()).isEqualByComparingTo(amount);
    }

    @Then("Inês has {bigdecimal} € in pending payments")
    public void inesHasInPendingPayments(BigDecimal total) {
        BigDecimal owed = pendingPayments().stream()
                .map(payment -> (BigDecimal) payment.get("amount"))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(owed).isEqualByComparingTo(total);
    }

    @When("Inês settles her pending payment")
    public void inesSettlesHerPendingPayment() {
        List<Map<String, Object>> pending = pendingPayments();
        assertThat(pending).as("pending payments").hasSize(1);
        settleResponse = authenticated()
                .when().post("/api/payments/" + pending.get(0).get("id") + "/settle");
    }

    @Then("the settlement is accepted")
    public void theSettlementIsAccepted() {
        assertThat(settleResponse.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(settleResponse.jsonPath().getString("status")).isEqualTo("CAPTURED");
    }

    @Then("the settlement is refused")
    public void theSettlementIsRefused() {
        assertThat(settleResponse.statusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED.value());
    }

    /** The payment of this type for Inês's trip on the vehicle (one trip per scenario). */
    private Payment paymentOfTrip(PaymentType type, String vehicleCode) {
        return paymentRepository
                .findByTypeAndTripUsernameAndTripVehicleCode(type, username, vehicleCode)
                .orElseThrow();
    }

    private List<Map<String, Object>> pendingPayments() {
        return authenticated().when().get(PENDING_URL)
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath().getList("$");
    }

    /** Amounts are read as BigDecimal, never as floating point. */
    private RequestSpecification authenticated() {
        return given().port(port).auth().preemptive().basic(username, password)
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)));
    }
}
