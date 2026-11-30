package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import static io.restassured.RestAssured.given;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.notification.FakeNotificationAdapter;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.User;

/** Sign-up and email confirmation through the real API and database (US-01, BR1, BR2). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class SignUpApiIT {

    private static final String SIGN_UP_URL = "/api/auth/signup";
    private static final String CONFIRM_EMAIL_URL = "/api/auth/confirm-email";
    private static final String LOGIN_URL = "/api/auth/login";
    private static final String NAME = "Sign-up IT";
    private static final String EMAIL = "signup-it@valeclaro.test";
    private static final String PASSWORD = "correct-horse";
    private static final String ADULT_BIRTH_DATE = "1995-03-14";
    private static final String TOKEN_PARAMETER = "token=";
    private static final String UNVERIFIED_EMAIL_DETAIL =
            "Confirm your email before you reserve or start a trip";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final FakeNotificationAdapter notifications;
    private final Clock clock;
    private final int port;

    @Autowired
    SignUpApiIT(UserRepository userRepository, PasswordEncoder passwordEncoder,
            FakeNotificationAdapter notifications, Clock clock,
            @Value("${local.server.port}") int port) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.notifications = notifications;
        this.clock = clock;
        this.port = port;
    }

    /** The database is shared with other ITs: only this test's account is removed. */
    @BeforeEach
    void setUp() {
        userRepository.findByEmail(EMAIL).ifPresent(userRepository::delete);
    }

    @Test
    @Requirement("FM-19")
    void signUpStoresAnUnverifiedAccountWithAHashedPassword() {
        signUp(EMAIL, ADULT_BIRTH_DATE)
                .statusCode(201)
                .body("email", equalTo(EMAIL))
                .body("emailVerified", equalTo(false));

        User stored = userRepository.findByEmail(EMAIL).orElseThrow();
        assertThat(stored.isEmailVerified()).isFalse();
        assertThat(stored.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, stored.getPasswordHash())).isTrue();
    }

    @Test
    @Requirement("FM-19")
    void sameEmailInOtherCaseIsRefused() {
        signUp(EMAIL, ADULT_BIRTH_DATE).statusCode(201);

        signUp(EMAIL.toUpperCase(), ADULT_BIRTH_DATE).statusCode(409);
    }

    @Test
    @Requirement("FM-19")
    void userTurningEighteenTomorrowIsRefusedAndNotStored() {
        String turns18Tomorrow = LocalDate.now(clock).minusYears(18).plusDays(1).toString();

        signUp(EMAIL, turns18Tomorrow).statusCode(400);

        assertThat(userRepository.findByEmail(EMAIL)).isEmpty();
    }

    @Test
    @Requirement("FM-19")
    void confirmationLinkFromTheEmailWorksOnlyOnce() {
        signUp(EMAIL, ADULT_BIRTH_DATE).statusCode(201);
        String token = confirmationToken();

        confirmEmail(token).statusCode(200).body("emailVerified", equalTo(true));
        confirmEmail(token).statusCode(400);

        assertThat(userRepository.findByEmail(EMAIL).orElseThrow().isEmailVerified()).isTrue();
    }

    @Test
    @Requirement("FM-19")
    void unverifiedEmailCannotReserveOrStartATrip() {
        signUp(EMAIL, ADULT_BIRTH_DATE).statusCode(201);
        String accessToken = given().port(port)
                .contentType(ContentType.JSON)
                .body(Map.of("email", EMAIL, "password", PASSWORD))
                .when().post(LOGIN_URL)
                .then().statusCode(200)
                .extract().path("token");

        rideRequest("/api/reservations", accessToken)
                .statusCode(409).body("detail", equalTo(UNVERIFIED_EMAIL_DETAIL));
        rideRequest("/api/trips", accessToken)
                .statusCode(409).body("detail", equalTo(UNVERIFIED_EMAIL_DETAIL));
    }

    private ValidatableResponse signUp(String email, String birthDate) {
        return given().port(port)
                .contentType(ContentType.JSON)
                .body(Map.of("name", NAME, "email", email, "birthDate", birthDate,
                        "password", PASSWORD))
                .when().post(SIGN_UP_URL)
                .then();
    }

    /** BR2 is checked first, so the vehicle does not need to exist. */
    private ValidatableResponse rideRequest(String url, String accessToken) {
        return given().port(port).auth().oauth2(accessToken)
                .contentType(ContentType.JSON)
                .body(Map.of("vehicleCode", "EB-01"))
                .when().post(url)
                .then();
    }

    private ValidatableResponse confirmEmail(String token) {
        return given().port(port)
                .contentType(ContentType.JSON)
                .body(Map.of("token", token))
                .when().post(CONFIRM_EMAIL_URL)
                .then();
    }

    /** The token of the link in the last email the fake mail server got for this account. */
    private String confirmationToken() {
        String link = notifications.lastConfirmationLinkFor(EMAIL).orElseThrow();
        return link.substring(link.indexOf(TOKEN_PARAMETER) + TOKEN_PARAMETER.length());
    }
}