package pt.ua.tqs.flexmotion_cycles.acceptance;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import static io.restassured.RestAssured.given;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * Steps for hub_operations.feature (FM-36): the hub technicians use the REST API. The hubs,
 * vehicles, technicians and Rui's bookings come from the steps of FM-34 and FM-35. A booking is
 * named by its vehicle (the first one, if it was moved) and, when it has several, its start.
 */
public class HubOperationsSteps {

    private static final String HUB_URL = "/api/operator/hub";
    private static final String EMAIL_DOMAIN = "@valeclaro.test";
    private static final String FAULTY = "FAULTY";
    private static final Map<String, HttpStatus> RESULTS = Map.of(
            "accepted", HttpStatus.OK,
            "refused", HttpStatus.CONFLICT,
            "forbidden", HttpStatus.FORBIDDEN);

    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final AccessibleBookingProperties bookingProperties;
    private final FakePaymentAdapter payments;
    private final JdbcTemplate jdbcTemplate;
    private final int port;

    private Response response;

    public HubOperationsSteps(UserRepository userRepository, TokenService tokenService,
            AccessibleBookingProperties bookingProperties, FakePaymentAdapter payments,
            JdbcTemplate jdbcTemplate, @Value("${local.server.port}") int port) {
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.bookingProperties = bookingProperties;
        this.payments = payments;
        this.jdbcTemplate = jdbcTemplate;
        this.port = port;
    }

    /* ---------- Given ---------- */

    @Given("{word} recorded the start of the booking of {string}")
    public void recordedTheStart(String technician, String code) {
        recordsTheStart(technician, code);
        assertStatus(HttpStatus.OK);
    }

    @Given("{word} recorded the start of the booking of {string} at {string}")
    public void recordedTheStartAt(String technician, String code, String start) {
        response = start(technician, bookingId(code, start));
        assertStatus(HttpStatus.OK);
    }

    @Given("{word} marked the booking of {string} as no-show")
    public void markedANoShow(String technician, String code) {
        marksANoShow(technician, code);
        assertStatus(HttpStatus.OK);
    }


    /* ---------- When ---------- */

    @When("{word} opens the hub agenda")
    public void opensTheHubAgenda(String technician) {
        response = as(technician).when().get(HUB_URL + "/agenda");
    }

    @When("{word} records the start of the booking of {string}")
    public void recordsTheStart(String technician, String code) {
        response = start(technician, bookingId(code, null));
    }

    @When("{word} records the return of the booking of {string} in condition {string}")
    public void recordsTheReturn(String technician, String code, String condition) {
        response = recordReturn(technician, bookingId(code, null), condition, null);
    }

    @When("{word} records the return of the booking of {string} at {string} in condition "
            + "{string}")
    public void recordsTheReturnAt(String technician, String code, String start,
            String condition) {
        response = recordReturn(technician, bookingId(code, start), condition, null);
    }

    @When("{word} records the return of the booking of {string} as faulty with the note "
            + "{string}")
    public void recordsAFaultyReturn(String technician, String code, String note) {
        response = recordReturn(technician, bookingId(code, null), FAULTY, note);
    }

    @When("{word} marks the booking of {string} as no-show")
    public void marksANoShow(String technician, String code) {
        response = as(technician).when()
                .post(HUB_URL + "/bookings/{id}/no-show", bookingId(code, null));
    }


    /* ---------- Then ---------- */

    /** Times are local to Vale Claro, as the technicians read them. */
    @Then("the agenda lists, in this order:")
    public void theAgendaLists(List<Map<String, String>> expected) {
        assertStatus(HttpStatus.OK);
        JsonPath agenda = response.jsonPath();
        List<String> times = agenda.getList("time", String.class).stream()
                .map(time -> localTime(Instant.parse(time)).toString())
                .toList();
        assertThat(agenda.getList("kind", String.class))
                .containsExactlyElementsOf(column(expected, "kind"));
        assertThat(times).containsExactlyElementsOf(column(expected, "time"));
        assertThat(agenda.getList("booking.vehicleCode", String.class))
                .containsExactlyElementsOf(column(expected, "vehicle"));
    }

    @Then("every entry shows the vehicle's battery and the passenger's support needs")
    public void everyEntryShowsTheBatteryAndTheSupportNeeds() {
        List<Map<String, Object>> bookings = response.jsonPath().getList("booking");
        assertThat(bookings).isNotEmpty().allSatisfy(booking -> {
            assertThat(booking.get("batteryLevel")).isEqualTo(jdbcTemplate.queryForObject(
                    "SELECT battery_level FROM vehicles WHERE code = ?", Integer.class,
                    booking.get("vehicleCode")));
            assertThat((List<?>) booking.get("supportNeeds")).isNotEmpty();
            assertThat((String) booking.get("passengerName")).isNotBlank();
        });
    }

    @Then("the start is {word}")
    public void theStartIs(String result) {
        assertStatus(expectedStatus(result));
    }

    @Then("the return is {word}")
    public void theReturnIs(String result) {
        assertStatus(expectedStatus(result));
    }

    @Then("the booking of {string} is {string}")
    public void theBookingIs(String code, String status) {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM accessible_bookings WHERE id = ?", String.class,
                bookingId(code, null))).isEqualTo(status);
    }

    @Then("the booking is completed, returned at {string} and late")
    public void theBookingIsCompletedAndLate(String returnedAt) {
        assertStatus(HttpStatus.OK);
        JsonPath booking = response.jsonPath();
        assertThat(booking.getString("status")).isEqualTo("COMPLETED");
        assertThat(Instant.parse(booking.getString("returnedAt")))
                .isEqualTo(Instant.parse(returnedAt));
        assertThat(booking.getBoolean("late")).isTrue();
    }

    @Then("{string} is docked at {string}")
    public void isDockedAt(String code, String station) {
        assertThat(jdbcTemplate.queryForObject("""
                SELECT s.name FROM vehicles v JOIN stations s ON s.id = v.station_id
                WHERE v.code = ?""", String.class, code)).isEqualTo(station);
    }

    @Then("a staff ticket for {string} is open with the deadline {string} and the note {string}")
    public void aStaffTicketIsOpen(String code, String deadline, String note) {
        Map<String, Object> ticket = jdbcTemplate.queryForMap("""
                SELECT t.origin, t.deadline, t.description FROM maintenance_tickets t
                JOIN vehicles v ON v.id = t.vehicle_id WHERE v.code = ? AND t.status = 'OPEN'""",
                code);
        assertThat(ticket.get("origin")).isEqualTo("STAFF");
        assertThat(((Timestamp) ticket.get("deadline")).toInstant())
                .isEqualTo(Instant.parse(deadline));
        assertThat((String) ticket.get("description")).endsWith(": " + note);
    }

    @Then("the booking of {string} at {string} is {string} on {string}")
    public void theBookingIsOn(String code, String start, String status, String vehicle) {
        assertThat(jdbcTemplate.queryForMap("""
                SELECT b.status, v.code FROM accessible_bookings b
                JOIN vehicles v ON v.id = b.vehicle_id WHERE b.id = ?""",
                bookingId(code, start)))
                .containsEntry("status", status)
                .containsEntry("code", vehicle);
    }

    @Then("the booking of {string} at {string} is cancelled and its price is refunded")
    public void theBookingIsCancelledAndRefunded(String code, String start) {
        Long id = bookingId(code, start);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM accessible_bookings WHERE id = ?", String.class, id))
                .isEqualTo("CANCELLED");
        Map<String, Object> payment = jdbcTemplate.queryForMap(
                "SELECT status, gateway_ref FROM payments WHERE accessible_booking_id = ?", id);
        assertThat(payment.get("status")).isEqualTo("REFUNDED");
        assertThat(payments.refundedCharges()).contains((String) payment.get("gateway_ref"));
    }

    @Then("the no-show is {word}")
    public void theNoShowIs(String result) {
        assertStatus(expectedStatus(result));
    }

    /** BR22: the payment of a no-show stays captured and the sandbox refunded nothing. */
    @Then("the fixed price of the booking of {string} is not refunded")
    public void theFixedPriceIsNotRefunded(String code) {
        Map<String, Object> payment = jdbcTemplate.queryForMap(
                "SELECT status, gateway_ref FROM payments WHERE accessible_booking_id = ?",
                bookingId(code, null));
        assertThat(payment.get("status")).isEqualTo("CAPTURED");
        assertThat(payments.refundedCharges())
                .doesNotContain((String) payment.get("gateway_ref"));
    }


    /* ---------- Helpers ---------- */

    private Response start(String technician, Long bookingId) {
        return as(technician).when().post(HUB_URL + "/bookings/{id}/start", bookingId);
    }

    private Response recordReturn(String technician, Long bookingId, String condition,
            String note) {
        Map<String, String> body = note == null
                ? Map.of("condition", condition)
                : Map.of("condition", condition, "note", note);
        return as(technician).contentType(ContentType.JSON).body(body)
                .when().post(HUB_URL + "/bookings/{id}/return", bookingId);
    }

    /**
     * The booking of the vehicle, or of the vehicle it was moved from, that starts at the given
     * local time; any start when the vehicle has one booking only.
     */
    private Long bookingId(String code, String start) {
        List<Map<String, Object>> bookings = jdbcTemplate.queryForList("""
                SELECT b.id, b.starts_at FROM accessible_bookings b
                JOIN vehicles v ON v.id = b.vehicle_id
                WHERE v.code = ? OR b.reallocated_from = ?""", code, code);
        List<Long> found = bookings.stream()
                .filter(booking -> start == null || localTime(
                        ((Timestamp) booking.get("starts_at")).toInstant())
                        .equals(LocalTime.parse(start)))
                .map(booking -> ((Number) booking.get("id")).longValue())
                .toList();
        assertThat(found).as("bookings of %s at %s", code, start).hasSize(1);
        return found.get(0);
    }

    private LocalTime localTime(Instant instant) {
        return LocalTime.ofInstant(instant, bookingProperties.timeZone());
    }

    /** The technicians' accounts are created by the admin steps (FM-35). */
    private RequestSpecification as(String name) {
        String email = name.toLowerCase(Locale.ROOT) + EMAIL_DOMAIN;
        return given().port(port).auth().oauth2(
                tokenService.issue(userRepository.findByEmail(email).orElseThrow()).value());
    }

    private void assertStatus(HttpStatus expected) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(expected.value());
    }

    private static HttpStatus expectedStatus(String result) {
        HttpStatus status = RESULTS.get(result);
        if (status == null) {
            throw new IllegalArgumentException("Expected one of " + RESULTS.keySet() + ": "
                    + result);
        }
        return status;
    }

    private static List<String> column(List<Map<String, String>> rows, String name) {
        return rows.stream().map(row -> row.get(name)).toList();
    }
}