package pt.ua.tqs.flexmotion_cycles.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.PaymentMethodService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/** Steps of support_needs.feature (US-17): everything goes through the REST API. */
public class SupportNeedSteps {

    private static final String HELENA = "Helena";
    private static final String PAULO = "Paulo";
    private static final String SOFIA = "Sofia";
    private static final String ADMIN = "Admin";
    private static final String EMAIL_DOMAIN = "@valeclaro.test";
    private static final LocalDate BIRTH_DATE = LocalDate.of(1990, 1, 1);
    private static final String BOOKINGS_URL = "/api/accessible-bookings";
    private static final String TECHNICIAN_BOOKINGS_URL = "/api/operator/accessible-bookings";
    private static final String SUPPORT_NEEDS_URL = "/api/client/support-needs";
    private static final String TECHNICIANS_URL =
            "/api/admin/stations/{stationId}/technicians/{userId}";
    private static final String LIST_SEPARATOR = ",";

    private final StationRepository stationRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final UserRepository userRepository;
    private final PaymentMethodService paymentMethodService;
    private final TokenService tokenService;
    private final int port;

    private String vehicleCode;
    private String day;
    private String start;
    private String end;
    private String returnHub;
    private Response booking;
    private Long firstBookingId;
    private Response supportNeedChange;
    private Response technicianChange;
    private Response passengerData;
    private String bookedPassenger;
    private List<String> bookedNeeds;
    private String bookedNote;

    public SupportNeedSteps(StationRepository stationRepository,
            SupportNeedRepository supportNeedRepository, UserRepository userRepository,
            PaymentMethodService paymentMethodService, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.stationRepository = stationRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.userRepository = userRepository;
        this.paymentMethodService = paymentMethodService;
        this.tokenService = tokenService;
        this.port = port;
    }

    /* ---------- Given ---------- */

    @Given("the support need {string} gives access to {string}")
    public void theSupportNeedGivesAccessTo(String name, String types) {
        supportNeedRepository.save(new SupportNeed(name, Set.copyOf(types(types))));
    }

    /** Booking needs a verified email and a linked card (BR2). */
    @Given("Helena is logged in with a linked card that the payment sandbox accepts")
    public void helenaIsLoggedInWithALinkedCard() {
        account(HELENA, Role.END_USER);
        paymentMethodService.link(emailOf(HELENA), FakePaymentAdapter.APPROVED_CARD);
    }

    @Given("Helena chooses {string} on {string} from {string} to {string} returning at {string}")
    public void helenaChooses(String code, String day, String start, String end,
            String returnHub) {
        this.vehicleCode = code;
        this.day = day;
        this.start = start;
        this.end = end;
        this.returnHub = returnHub;
    }

    @Given("Helena booked it for {string} with the support needs {string}")
    public void helenaBookedIt(String passenger, String needs) {
        helenaBooksIt(passenger, needs);
        firstBookingIsTheLastOne();
    }

    @Given("Helena booked it for {string}, who uses a wheelchair, with the support needs "
            + "{string} and the note {string}")
    public void helenaBookedItWithANote(String passenger, String needs, String note) {
        helenaBooksItWithANote(passenger, needs, note);
        firstBookingIsTheLastOne();
    }

    @Given("the client manager lets {string} give access only to {string}")
    public void theClientManagerLetsGiveAccessOnlyTo(String need, String types) {
        as(PAULO, Role.CLIENT_MANAGER)
                .contentType(ContentType.JSON)
                .body(Map.of("eligibleTypes", types(types)))
                .when().put(SUPPORT_NEEDS_URL + "/" + needId(need))
                .then().statusCode(HttpStatus.OK.value());
    }

    @Given("the admin made {string} a technician at {string}")
    public void theAdminMadeATechnician(String name, String hub) {
        account(name, Role.OPERATOR);
        theAdminMakesATechnician(name, hub);
        assertThat(technicianChange.statusCode()).isEqualTo(HttpStatus.OK.value());
    }

    @Given("the admin removed {string} from the technicians at {string}")
    public void theAdminRemovedATechnician(String name, String hub) {
        as(ADMIN, Role.ADMIN)
                .when().delete(TECHNICIANS_URL, station(hub).getId(), account(name).getId())
                .then().statusCode(HttpStatus.OK.value());
    }

    /* ---------- When ---------- */

    @When("Helena books it for {string} with the support needs {string}")
    public void helenaBooksIt(String passenger, String needs) {
        book(vehicleCode, start, end, passenger, false, needs, null);
    }

    @When("Helena books it for {string}, who uses a wheelchair, with the support needs {string} "
            + "and the note {string}")
    public void helenaBooksItWithANote(String passenger, String needs, String note) {
        book(vehicleCode, start, end, passenger, true, needs, note);
    }

    @When("Helena books {string} again on {string} from {string} to {string} for {string} "
            + "with the support needs {string}")
    public void helenaBooksAgain(String code, String day, String start, String end,
            String passenger, String needs) {
        this.day = day;
        book(code, start, end, passenger, false, needs, null);
    }

    @When("the client manager defines the support need {string} for the types {string}")
    public void theClientManagerDefinesASupportNeed(String name, String types) {
        supportNeedChange = defineSupportNeed(PAULO, Role.CLIENT_MANAGER, name, types);
    }

    @When("an operator defines the support need {string} for the types {string}")
    public void anOperatorDefinesASupportNeed(String name, String types) {
        supportNeedChange = defineSupportNeed(SOFIA, Role.OPERATOR, name, types);
    }

    @When("the admin makes {string} a technician at {string}")
    public void theAdminMakesATechnician(String name, String hub) {
        technicianChange = as(ADMIN, Role.ADMIN)
                .when().put(TECHNICIANS_URL, station(hub).getId(), account(name).getId());
    }

    /** "operator" or "client manager": the role of the account that asks. */
    @When("{word} opens Helena's booking as {}")
    public void opensHelenasBooking(String reader, String role) {
        Role readerRole = Role.valueOf(role.toUpperCase(Locale.ROOT).replace(' ', '_'));
        passengerData = as(reader, readerRole)
                .when().get(TECHNICIAN_BOOKINGS_URL + "/" + firstBookingId);
    }

    @When("Helena opens her booking")
    public void helenaOpensHerBooking() {
        passengerData = as(HELENA, Role.END_USER)
                .when().get(BOOKINGS_URL + "/" + firstBookingId);
    }

    /* ---------- Then ---------- */

    @Then("Helena's booking is {string} for {string}")
    public void helenasBookingIsFor(String status, String passenger) {
        assertThat(booking.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        assertThat(booking.jsonPath().getString("status")).isEqualTo(status);
        assertThat(booking.jsonPath().getString("passengerName")).isEqualTo(passenger);
    }

    @Then("Helena's booking is accepted")
    public void helenasBookingIsAccepted() {
        assertThat(booking.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    }

    /** BR19: no support need, or none that gives access to the vehicle type. */
    @Then("Helena's booking is refused")
    public void helenasBookingIsRefused() {
        assertThat(booking.statusCode()).isEqualTo(HttpStatus.CONFLICT.value());
    }

    @Then("Helena's booking is invalid")
    public void helenasBookingIsInvalid() {
        assertThat(booking.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Then("her first booking is still {string}")
    public void herFirstBookingIsStill(String status) {
        assertThat(as(HELENA, Role.END_USER)
                .when().get(BOOKINGS_URL + "/" + firstBookingId)
                .then().statusCode(HttpStatus.OK.value())
                .extract().jsonPath().getString("status")).isEqualTo(status);
    }

    @Then("the support need change is accepted")
    public void theSupportNeedChangeIsAccepted() {
        assertThat(supportNeedChange.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    }

    @Then("the support need change is refused")
    public void theSupportNeedChangeIsRefused() {
        assertThat(supportNeedChange.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Then("the support need change is forbidden")
    public void theSupportNeedChangeIsForbidden() {
        assertThat(supportNeedChange.statusCode()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Then("the technician change is refused")
    public void theTechnicianChangeIsRefused() {
        assertThat(technicianChange.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Then("the passenger data is shown")
    public void thePassengerDataIsShown() {
        assertThat(passengerData.statusCode()).isEqualTo(HttpStatus.OK.value());
        JsonPath data = passengerData.jsonPath();
        assertThat(data.getString("booking.passengerName")).isEqualTo(bookedPassenger);
        assertThat(data.getBoolean("usesWheelchair")).isTrue();
        assertThat(data.getList("supportNeeds", String.class))
                .containsExactlyInAnyOrderElementsOf(bookedNeeds);
        assertThat(data.getString("notes")).isEqualTo(bookedNote);
    }

    @Then("the passenger data is forbidden")
    public void thePassengerDataIsForbidden() {
        assertThat(passengerData.statusCode()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Then("she sees the passenger {string}")
    public void sheSeesThePassenger(String passenger) {
        assertThat(passengerData.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(passengerData.jsonPath().getString("passengerName")).isEqualTo(passenger);
    }

    @Then("she does not see the wheelchair use, the support needs or the note")
    public void sheDoesNotSeeTheHealthData() {
        Map<String, Object> shown = passengerData.jsonPath().getMap("$");
        assertThat(shown).doesNotContainKeys("usesWheelchair", "supportNeeds",
                "supportNeedIds", "notes");
    }

    /* ---------- Helpers ---------- */

    private void book(String code, String from, String to, String passenger,
            boolean usesWheelchair, String needs, String note) {
        Map<String, Object> body = new HashMap<>();
        body.put("vehicleCode", code);
        body.put("returnStationId", station(returnHub).getId());
        body.put("day", day);
        body.put("start", from);
        body.put("end", to);
        body.put("passengerName", passenger);
        body.put("usesWheelchair", usesWheelchair);
        body.put("supportNeedIds", names(needs).stream().map(this::needId).toList());
        body.put("notes", note);
        booking = as(HELENA, Role.END_USER)
                .contentType(ContentType.JSON)
                .body(body)
                .when().post(BOOKINGS_URL);
        bookedPassenger = passenger;
        bookedNeeds = names(needs);
        bookedNote = note;
    }

    private void firstBookingIsTheLastOne() {
        assertThat(booking.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        firstBookingId = booking.jsonPath().getLong("id");
    }

    private Response defineSupportNeed(String name, Role role, String needName, String types) {
        return as(name, role)
                .contentType(ContentType.JSON)
                .body(Map.of("name", needName, "eligibleTypes", types(types)))
                .when().post(SUPPORT_NEEDS_URL);
    }

    /** "a, b" as a list; an empty cell is an empty list. */
    private static List<String> names(String list) {
        return Arrays.stream(list.split(LIST_SEPARATOR))
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .toList();
    }

    private static List<VehicleType> types(String list) {
        return names(list).stream().map(VehicleType::valueOf).toList();
    }

    private Long needId(String name) {
        return supportNeedRepository.findAll().stream()
                .filter(need -> need.getName().equals(name))
                .findFirst().orElseThrow().getId();
    }

    private Station station(String name) {
        return stationRepository.findAll().stream()
                .filter(station -> station.getName().equals(name))
                .findFirst().orElseThrow();
    }

    private static String emailOf(String name) {
        return name.toLowerCase(Locale.ROOT) + EMAIL_DOMAIN;
    }

    private User account(String name) {
        return userRepository.findByEmail(emailOf(name)).orElseThrow();
    }

    /** A verified account with the given role, created the first time (synthetic data). */
    private User account(String name, Role role) {
        User user = userRepository.findByEmail(emailOf(name)).orElseGet(() -> {
            User created = new User(name, emailOf(name), "synthetic-hash", BIRTH_DATE);
            created.confirmEmail();
            return created;
        });
        user.changeRole(role);
        return userRepository.save(user);
    }

    private RequestSpecification as(String name, Role role) {
        return given().port(port)
                .auth().oauth2(tokenService.issue(account(name, role)).value());
    }
}
