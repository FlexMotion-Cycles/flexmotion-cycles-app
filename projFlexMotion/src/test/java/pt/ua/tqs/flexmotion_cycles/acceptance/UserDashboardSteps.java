package pt.ua.tqs.flexmotion_cycles.acceptance;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;

/** the end user's dashboard, read only through the REST API. */
public class UserDashboardSteps {

    private static final String INES = TestAccounts.INES;
    private static final String RUI = "rui@valeclaro.test";

    private final int port;
    private final TestAccounts accounts;

    private Response activeTrip;
    private List<Map<String, Object>> pastTrips;
    private List<Map<String, Object>> reservations;

    public UserDashboardSteps(@Value("${local.server.port}") int port, TestAccounts accounts) {
        this.port = port;
        this.accounts = accounts;
    }

    @When("Inês opens her dashboard")
    public void inesOpensHerDashboard() {
        openDashboardOf(INES);
    }

    @When("Rui opens his dashboard")
    public void ruiOpensHisDashboard() {
        openDashboardOf(RUI);
    }

    @Then("Inês has no active trip on her dashboard")
    public void inesHasNoActiveTrip() {
        assertNoActiveTrip();
    }

    @Then("Rui has no active trip on his dashboard")
    public void ruiHasNoActiveTrip() {
        assertNoActiveTrip();
    }

    @Then("her active trip on {string} shows {int} minutes, {int} overtime minutes and a running cost of {bigdecimal} €")
    public void herActiveTripShows(String vehicleCode, int minutes, int overtimeMinutes,
            BigDecimal runningCost) {
        assertThat(activeTrip.statusCode()).isEqualTo(HttpStatus.OK.value());
        Map<String, Object> trip = activeTrip.jsonPath().getMap("$");
        Map<String, Object> cost = mapOf(trip, "runningCost");
        assertThat(trip.get("vehicleCode")).isEqualTo(vehicleCode);
        assertThat(number(cost, "billedMinutes")).isEqualTo(minutes);
        assertThat(number(cost, "overtimeMinutes")).isEqualTo(overtimeMinutes);
        assertThat(money(cost, "total")).isEqualByComparingTo(runningCost);
    }

    @Then("her past trip on {string} shows:")
    public void herPastTripShows(String vehicleCode, DataTable breakdown) {
        Map<String, String> expected = breakdown.asMaps().getFirst();
        Map<String, Object> trip = pastTripOn(vehicleCode);
        Map<String, Object> cost = mapOf(trip, "cost");
        assertThat(money(cost, "unlockFee")).isEqualByComparingTo(expected.get("unlockFee"));
        assertThat(number(cost, "billedMinutes"))
                .isEqualTo(Long.parseLong(expected.get("minutes")));
        assertThat(money(cost, "reservationFee"))
                .isEqualByComparingTo(expected.get("reservationFee"));
        assertThat(number(cost, "overtimeMinutes"))
                .isEqualTo(Long.parseLong(expected.get("overtimeMinutes")));
        assertThat(money(trip, "depositAmount")).isEqualByComparingTo(expected.get("deposit"));
        assertThat(trip.get("depositStatus")).isEqualTo(expected.get("depositStatus"));
        assertThat(money(trip, "fines")).isEqualByComparingTo(expected.get("fines"));
        assertThat(money(cost, "total")).isEqualByComparingTo(expected.get("total"));
    }

    @Then("her past trip on {string} shows a reservation fee of {bigdecimal} € and a total of {bigdecimal} €")
    public void herPastTripShowsReservationFeeAndTotal(String vehicleCode,
            BigDecimal reservationFee, BigDecimal total) {
        Map<String, Object> cost = mapOf(pastTripOn(vehicleCode), "cost");
        assertThat(money(cost, "reservationFee")).isEqualByComparingTo(reservationFee);
        assertThat(money(cost, "total")).isEqualByComparingTo(total);
    }

    @Then("her past trip on {string} shows a deposit of {bigdecimal} € {string}")
    public void herPastTripShowsDeposit(String vehicleCode, BigDecimal amount, String status) {
        Map<String, Object> trip = pastTripOn(vehicleCode);
        assertThat(money(trip, "depositAmount")).isEqualByComparingTo(amount);
        assertThat(trip.get("depositStatus")).isEqualTo(status);
    }

    @Then("her past trip on {string} is highlighted with {bigdecimal} € pending")
    public void herPastTripIsPending(String vehicleCode, BigDecimal amount) {
        assertPending(pastTripOn(vehicleCode), amount);
    }

    @Then("her past trip on {string} is not highlighted as pending")
    public void herPastTripIsNotPending(String vehicleCode) {
        assertPending(pastTripOn(vehicleCode), BigDecimal.ZERO);
    }

    @Then("her past reservation on {string} is {string} with a fee of {bigdecimal} €")
    public void herPastReservationIs(String vehicleCode, String status, BigDecimal fee) {
        Map<String, Object> reservation = reservationOn(vehicleCode);
        assertThat(reservation.get("status")).isEqualTo(status);
        assertThat(money(reservation, "fee")).isEqualByComparingTo(fee);
    }

    @Then("her past reservation on {string} is highlighted with {bigdecimal} € pending")
    public void herPastReservationIsPending(String vehicleCode, BigDecimal amount) {
        assertPending(reservationOn(vehicleCode), amount);
    }

    @Then("Rui has no past trips and no past reservations")
    public void ruiHasNoPastTripsOrReservations() {
        assertThat(pastTrips).isEmpty();
        assertThat(reservations).isEmpty();
    }

    private void openDashboardOf(String email) {
        activeTrip = authenticatedAs(email).when().get("/api/trips/active");
        pastTrips = listOf(email, "/api/trips");
        reservations = listOf(email, "/api/reservations");
    }

    private void assertNoActiveTrip() {
        assertThat(activeTrip.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());
    }


    private static void assertPending(Map<String, Object> item, BigDecimal amount) {
        assertThat(item.get("pending")).isEqualTo(amount.signum() > 0);
        assertThat(money(item, "pendingAmount")).isEqualByComparingTo(amount);
    }

    private Map<String, Object> pastTripOn(String vehicleCode) {
        return onlyOneOn(pastTrips, vehicleCode, "past trip");
    }

    private Map<String, Object> reservationOn(String vehicleCode) {
        return onlyOneOn(reservations, vehicleCode, "reservation");
    }

    private static Map<String, Object> onlyOneOn(List<Map<String, Object>> items,
            String vehicleCode, String what) {
        List<Map<String, Object>> matching = items.stream()
                .filter(item -> vehicleCode.equals(item.get("vehicleCode")))
                .toList();
        assertThat(matching).as(what + " on " + vehicleCode).hasSize(1);
        return matching.getFirst();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Map<String, Object> json, String field) {
        assertThat(json.get(field)).as(field).isNotNull();
        return (Map<String, Object>) json.get(field);
    }

    private static long number(Map<String, Object> json, String field) {
        return ((Number) json.get(field)).longValue();
    }

    private static BigDecimal money(Map<String, Object> json, String field) {
        assertThat(json.get(field)).as(field).isNotNull();
        return new BigDecimal(json.get(field).toString());
    }

    private List<Map<String, Object>> listOf(String email, String path) {
        return authenticatedAs(email).when().get(path)
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath().getList("$");
    }

    /** Amounts are read as BigDecimal, never as floating point. */
    private RequestSpecification authenticatedAs(String email) {
        return given().port(port).auth().oauth2(accounts.tokenOf(email))
                .config(RestAssured.config().jsonConfig(
                        jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)));
    }
}